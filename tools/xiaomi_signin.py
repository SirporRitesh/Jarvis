"""Signs in to Xiaomi with a QR code and saves the S10's key, encrypted by Windows. Python's own library only.

    python -I -S -B tools/xiaomi_signin.py --sign-in     get the key (contacts Xiaomi, then the robot)
        add --prove-logout to change the password afterwards and see Xiaomi reject the session
    python -I -S -B tools/xiaomi_signin.py --status      is a key saved? (never shows it)
    python -I -S -B tools/xiaomi_signin.py --forget      delete the saved key

Offline tests: python -E -P tools/test_xiaomi_signin.py    Design and recovery: docs/vacuum-security.md
"""
import os
for _name in ("SSL_CERT_FILE", "SSL_CERT_DIR", "SSLKEYLOGFILE", "OPENSSL_CONF"):
    os.environ.pop(_name, None)  # nothing outside may change which certificates are trusted, or record the traffic

import argparse
import base64
import contextlib
import hashlib
import http.cookiejar
import json
import pathlib
import random
import re
import ssl
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

TOOLS = pathlib.Path(__file__).resolve().parent
sys.path.append(str(TOOLS))
import aura_miio
import aura_vault
from aura_vault import Secret, Stop

ROOT = TOOLS.parent
PYTHON = (3, 11, 2)
S10 = "ijai.vacuum.v17"
OURS = {TOOLS / name for name in ("aura_miio.py", "aura_vault.py", "xiaomi_signin.py")}

REGIONS = ["in", "i2", "sg", "de", "us", "ru", "tw", "cn"]
HOSTS = {"account.xiaomi.com", "sts.api.io.mi.com", "api.io.mi.com"} | {r + ".api.io.mi.com" for r in REGIONS if r != "cn"}
WAITING_HOST = re.compile(r"(?:[a-z0-9-]+\.)?lp\.account\.xiaomi\.com")  # numbered servers that wait for the scan
MAX_REQUESTS, MAX_SECONDS, MAX_BYTES = 300, 600, 8_000_000


class NoKey(Stop):
    """Xiaomi listed the S10 without its key."""


def say(text):
    """The only way anything is printed."""
    sys.__stdout__.write(text + "\n")
    sys.__stdout__.flush()


# --- Only Python's own code, only Xiaomi, only HTTPS ----------------------------------------------

def check_python():
    if sys.version_info[:3] != PYTHON:
        raise Stop("This is not the Python version that was reviewed.")
    if not (sys.flags.isolated and sys.flags.no_site):
        raise Stop("Start it with: python -I -S -B")
    home = pathlib.Path(sys.base_prefix).resolve()
    for module in list(sys.modules.values()):
        file = getattr(module, "__file__", None)
        if file and pathlib.Path(file).resolve() not in OURS and (
                home not in pathlib.Path(file).resolve().parents or "site-packages" in file):
            raise Stop("Code from outside Python was loaded, so it stopped.")


def allowed_host(host):
    return host in HOSTS or WAITING_HOST.fullmatch(host or "") is not None


def check_url(url):
    parts = urllib.parse.urlsplit(url)
    # The whole of what stands between // and /, so a port, a user name or odd characters never match.
    if parts.scheme != "https" or not allowed_host(parts.netloc) or not re.fullmatch(r"[\x21-\x7e]+", url) or "\\" in url:
        shown = re.sub(r"[^A-Za-z0-9.-]", "?", parts.hostname or "none")[:80]
        raise Stop(f"Refused an address that is not on the Xiaomi list: {parts.scheme[:8]} {shown}")


def guard_sockets(event, args):
    """A second lock, below everything else: no other name can even be looked up, and no server opened."""
    if event == "socket.getaddrinfo":
        host = args[0].decode("ascii", "replace") if isinstance(args[0], bytes) else args[0]
        if not allowed_host(host):
            raise Stop("Refused to look up an address that is not on the Xiaomi list.")
    elif event == "socket.sendto":  # the robot, and only at home
        if not aura_miio.at_home(args[1][0]) or args[1][1] != aura_miio.PORT:
            raise Stop("Refused to contact a robot outside the home network.")
    elif event == "socket.bind":
        raise Stop("Refused to open a local server.")


class XiaomiOnly(urllib.request.HTTPSHandler):
    """Every request passes through here, each redirect included."""

    def __init__(self):
        super().__init__(context=ssl.create_default_context())  # Windows' own list of trusted certificates
        self.count, self.start = 0, time.monotonic()

    def https_open(self, request):
        check_url(request.full_url)
        self.count += 1
        if self.count > MAX_REQUESTS or time.monotonic() - self.start > MAX_SECONDS:
            raise Stop("Stopped: this took too long.")
        return super().https_open(request)


class CheckedRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, reply, code, message, headers, url):
        check_url(url)
        return super().redirect_request(request, reply, code, message, headers, url)


# --- Signing in and asking for the devices --------------------------------------------------------

def rc4(key, data):
    """Xiaomi wraps its API in this, inside HTTPS. The first 1024 bytes are thrown away."""
    s, j = list(range(256)), 0
    for i in range(256):
        j = (j + s[i] + key[i % len(key)]) % 256
        s[i], s[j] = s[j], s[i]
    i = j = 0
    out = bytearray()
    for n in range(1024 + len(data)):
        i = (i + 1) % 256
        j = (j + s[i]) % 256
        s[i], s[j] = s[j], s[i]
        if n >= 1024:
            out.append(data[n - 1024] ^ s[(s[i] + s[j]) % 256])
    return bytes(out)


class Xiaomi:
    """One sign-in. Everything secret lives in this object and is dropped by [close]."""

    def __init__(self):
        self.jar = http.cookiejar.CookieJar()
        self.web = XiaomiOnly()
        self.opener = urllib.request.OpenerDirector()  # built by hand: no proxies, and nothing able to send http://
        for handler in (self.web, urllib.request.HTTPCookieProcessor(self.jar), CheckedRedirects(),
                        urllib.request.HTTPErrorProcessor(), urllib.request.HTTPDefaultErrorHandler()):
            self.opener.add_handler(handler)
        self.opener.addheaders = []
        self.user = self.security = self.service = None
        self.scanned = False
        letters = "".join(chr(random.randint(65, 69)) for _ in range(13))
        self.agent = "".join(chr(random.randint(97, 122)) for _ in range(18)) + f"-{letters} APP/com.xiaomi.mihome APPV/10.5.201"

    def fetch(self, url, headers=None, post=False, timeout=20):
        check_url(url)
        request = urllib.request.Request(url, data=b"" if post else None, headers={"User-Agent": "python-requests/2.32.4", **(headers or {})})
        with self.opener.open(request, timeout=timeout) as reply:
            body = reply.read(MAX_BYTES + 1)
        if len(body) > MAX_BYTES:
            raise Stop("Stopped: an answer was far too long.")
        return body

    @staticmethod
    def page(body):
        return json.loads(body.replace(b"&&&START&&&", b""))

    def sign_in(self, show):
        query = {"_qrsize": "480", "qs": "%3Fsid%3Dxiaomiio%26_json%3Dtrue", "callback": "https://sts.api.io.mi.com/sts", "_hasLogo": "false",
                 "sid": "xiaomiio", "serviceParam": "", "_locale": "en_GB", "_dc": str(int(time.time() * 1000))}
        start = self.page(self.fetch("https://account.xiaomi.com/longPolling/loginUrl?" + urllib.parse.urlencode(query)))
        show(self.fetch(start["qr"]))
        end, answer = time.monotonic() + min(int(start["timeout"]), MAX_SECONDS), None
        while answer is None:
            if time.monotonic() > end:
                raise Stop("Not signed in: the code ran out.")
            try:
                answer = self.page(self.fetch(start["lp"], timeout=10))
            except (TimeoutError, urllib.error.URLError) as e:
                if isinstance(e, urllib.error.HTTPError):
                    raise Stop("Not signed in: Xiaomi refused it.") from None
                if isinstance(getattr(e, "reason", None), ssl.SSLError):
                    raise Stop("Refused: the server could not prove that it is Xiaomi.") from None
                time.sleep(1)  # nobody has scanned it yet, or the Wi-Fi blinked
        self.scanned = True  # from here on Xiaomi has an open session for us
        self.user, self.security = str(answer["userId"]), base64.b64decode(answer["ssecurity"])
        self.fetch(answer["location"], {"Content-Type": "application/x-www-form-urlencoded"})
        self.service = next((c.value for c in self.jar if c.name == "serviceToken"), None)
        if not self.service:
            raise Stop("Not signed in: Xiaomi did not open a session.")

    def call(self, region, path, data):
        url = "https://" + ("" if region == "cn" else region + ".") + "api.io.mi.com/app" + path
        nonce = os.urandom(8) + int(round(time.time() * 1000) / 60000).to_bytes(4, "big")
        key = hashlib.sha256(self.security + nonce).digest()
        b64 = lambda raw: base64.b64encode(raw).decode()

        def sign(fields):
            return b64(hashlib.sha1("&".join(["POST", path, *(f"{k}={v}" for k, v in fields.items()), b64(key)]).encode()).digest())
        fields = {"data": data}
        fields["rc4_hash__"] = sign(fields)
        fields = {k: b64(rc4(key, v.encode())) for k, v in fields.items()}
        fields |= {"signature": sign(fields), "ssecurity": b64(self.security), "_nonce": b64(nonce)}
        cookies = {"userId": self.user, "yetAnotherServiceToken": self.service, "serviceToken": self.service, "locale": "en_GB",
                   "timezone": "GMT+02:00", "is_daylight": "1", "dst_offset": "3600000", "channel": "MI_APP_STORE"}
        headers = {
            "Accept-Encoding": "identity", "User-Agent": self.agent, "Content-Type": "application/x-www-form-urlencoded",
            "x-xiaomi-protocal-flag-cli": "PROTOCAL-HTTP2", "MIOT-ENCRYPT-ALGORITHM": "ENCRYPT-RC4",
            "Cookie": "; ".join(f"{k}={v}" for k, v in cookies.items())}
        body = self.fetch(url + "?" + urllib.parse.urlencode(fields), headers, post=True)
        return json.loads(rc4(key, base64.b64decode(body))).get("result") or {}

    def ask(self, region, path, data):
        try:
            return self.call(region, path, data)
        except urllib.error.HTTPError:
            return {}  # this account has nothing in this region

    def works(self, region):
        """Does Xiaomi still accept this session? None if that is not clear, such as when the Wi-Fi blinks."""
        try:
            return bool(self.call(region, "/v2/user/get_device_cnt", '{ "fetch_own": true, "fetch_share": true}')) or None
        except urllib.error.HTTPError as error:
            return False if error.code == 401 else None
        except (OSError, ValueError):
            return None

    def devices(self, region):
        """Those in this account's homes, or in homes shared with it."""
        homes = [(h["id"], self.user) for h in self.ask(region, "/v2/homeroom/gethome",
                 '{"fg": true, "fetch_share": true, "fetch_share_dev": true, "limit": 300, "app_ver": 7}').get("homelist") or []]
        shared = (self.ask(region, "/v2/user/get_device_cnt", '{ "fetch_own": true, "fetch_share": true}').get("share") or {}).get("share_family")
        homes += [(h["home_id"], h["home_owner"]) for h in shared or []]
        return [d for home, owner in homes for d in self.ask(region, "/v2/home/home_device_list",
                f'{{"home_owner": {owner},"home_id": {home},  "limit": 200,  "get_split_device": true, "support_smart_home": true}}').get("device_info") or []]

    def single_shared_devices(self, region):
        """Those shared one by one, which belong to no home of this account."""
        return self.ask(region, "/home/device_list",
                        '{"getVirtualModel":true,"getHuamiDevices":1,"get_split_device":false,"support_smart_home":true}').get("list") or []

    def close(self):
        self.jar.clear()
        self.user = self.security = self.service = None


# --- Only the right vacuum ------------------------------------------------------------------------

def pick(devices):
    """The one S10 in the list, or None if there is no vacuum here."""
    vacuums = {str(d.get("did")): d for d in devices if re.fullmatch(r"[a-z0-9]+\.vacuum\.[a-z0-9_]+", str(d.get("model")))}
    if not vacuums:
        return None
    found = [d for d in vacuums.values() if d["model"] == S10]
    if not found:
        raise Stop("No S10 here, but another vacuum model: " + ", ".join(sorted({d["model"] for d in vacuums.values()}))[:120])
    if len(found) > 1:
        raise Stop("More than one S10 was found, so nothing was saved.")
    vacuum = found[0]
    if not vacuum.get("token"):
        raise NoKey("Xiaomi listed the S10 but gave this account no key for it. Nothing was saved.")
    forms = {"token": r"[0-9a-f]{32}", "did": r"\d{1,20}", "mac": r"(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}"}
    wrong = [name for name, form in forms.items() if not re.fullmatch(form, str(vacuum.get(name)))]
    if wrong:
        raise Stop("Not in the expected form, so nothing was saved: " + ", ".join(wrong))
    hint = str(vacuum.get("localip") or "")
    return {"model": S10, "did": str(vacuum["did"]), "mac": vacuum["mac"].upper(), "token": Secret(vacuum["token"]),
            "last_ip": hint if re.fullmatch(r"\d{1,3}(\.\d{1,3}){3}", hint) else ""}


def search(cloud):
    """Looks in every list this account can already see. It only reads: it never asks for, or changes, any sharing."""
    without_key = None
    for source in (cloud.devices, cloud.single_shared_devices):
        for region in REGIONS:
            try:
                vacuum = pick(source(region))
            except NoKey as e:
                without_key = e  # another list may have it
                continue
            if vacuum:
                return vacuum, region
    raise without_key or Stop("Signed in, but no vacuum was found on this account.")


def confirm(vacuum):
    """The robot itself must answer with this ID, open a message with this key, and name the same model and hardware address."""
    robot = aura_miio.describe(vacuum["did"], vacuum["last_ip"], bytes.fromhex(vacuum["token"].reveal()))
    if robot["model"] != vacuum["model"] or str(robot["mac"]).upper() != vacuum["mac"]:
        raise Stop("The robot at home is not the one Xiaomi listed, so nothing was saved.")
    return {**vacuum, "last_ip": robot["ip"]}


# --- The run --------------------------------------------------------------------------------------

def delete(path):
    for _ in range(20):
        try:
            path.unlink(missing_ok=True)
            return
        except PermissionError:  # the picture viewer still has it open
            time.sleep(0.25)
    say("Could not delete the QR picture. Close it and delete signing/xiaomi-qr.png.")


def prove_logout(cloud, region):
    """Changing the password is the only way Xiaomi documents to end a session. This sees whether it does."""
    if cloud.works(region) is not True:
        return say("Could not check the session. Change this account's password anyway, to end it.")
    say("Now change this Xiaomi account's password. Checking for up to 10 minutes.")
    cloud.web.count, cloud.web.start = 0, time.monotonic()
    refused = 0
    for _ in range(28):
        time.sleep(20)
        refused = refused + 1 if cloud.works(region) is False else 0
        if refused == 2:
            return say("Xiaomi now rejects this session: it is really ended.")
    say("Xiaomi still accepted this session, or did not answer clearly. Treat it as open.")


def run(root, prove=False):
    qr = root / "signing" / "xiaomi-qr.png"
    aura_vault.check_ignored(root, aura_vault.key_file(root))
    aura_vault.check_ignored(root, qr)
    delete(qr)  # one left by a run that was killed

    def show(image):
        if not image.startswith((b"\x89PNG\r\n\x1a\n", b"\xff\xd8\xff")):
            raise Stop("Xiaomi did not send a picture.")
        qr.write_bytes(image)
        os.startfile(qr)
        say("Scan the QR code with your phone.")

    cloud = Xiaomi()
    try:
        try:
            cloud.sign_in(show)
        finally:
            delete(qr)
        say("Signed in.")
        vacuum, region = search(cloud)
        if not prove:
            cloud.close()
        vacuum = confirm(vacuum)
        say("The robot proved that it is this S10.")
        aura_vault.save(root, vacuum)
        say("Its key is saved, encrypted by Windows.")
        if prove:
            prove_logout(cloud, region)
    except BaseException:
        if cloud.scanned:
            say("A Xiaomi session was opened. Change this account's password now to end it.")
        raise
    finally:
        cloud.close()


def main(argv, root=ROOT):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    action = parser.add_mutually_exclusive_group()
    for name in ("--sign-in", "--status", "--forget"):
        action.add_argument(name, action="store_true")
    parser.add_argument("--prove-logout", action="store_true")
    args = parser.parse_args(argv)
    try:
        # Nothing but say() reaches the screen, and an unexpected error shows only its kind.
        with open(os.devnull, "w") as nowhere, contextlib.redirect_stdout(nowhere), contextlib.redirect_stderr(nowhere):
            check_python()
            if args.sign_in:
                sys.addaudithook(guard_sockets)
                run(root, args.prove_logout)
            elif args.status:
                say("A key is saved for: " + aura_vault.load(root)["model"])
            elif args.forget:
                aura_vault.forget(root)
                say("The key saved on this PC is deleted. The robot still accepts it until it is paired again.")
            else:
                say("Nothing was done. Add --sign-in to start.")
        return 0
    except Stop as stop:
        say(str(stop))
    except BaseException as error:  # Ctrl+C too
        say("Stopped by an error: " + type(error).__name__)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
