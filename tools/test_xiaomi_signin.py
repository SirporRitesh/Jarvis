"""Offline tests. Xiaomi and the robot are played by fakes; any real network use fails the test.

    python -E -P tools/test_xiaomi_signin.py
"""
import base64, concurrent.futures, contextlib, email.message, hashlib, io, json, os, pathlib, random, shutil, socket, ssl, subprocess, sys, tempfile, threading, types, unittest
from unittest import mock
from urllib.parse import parse_qs, parse_qsl, urlsplit

HERE = pathlib.Path(__file__).resolve().parent
sys.path.append(str(HERE))
import aura_miio as miio
import aura_vault as vault
import xiaomi_signin as signin

SSECURITY = base64.b64encode(b"SECRETssecurity!").decode()
KEY, OTHER_KEY = "a1" * 16, "b2" * 16
SECRETS = [SSECURITY, "SECRETssecurity", KEY, OTHER_KEY, "SECRETpass", "SECRETservice", "SECRETticket", "SECRETlogin", "SECRETuser", "SECRETbody", "SECRETcookie"]
VACUUM = {"name": "S10", "model": signin.S10, "did": "111", "localip": "192.168.1.14", "token": KEY, "mac": "AA:BB:CC:00:00:01"}
LAMP = {"name": "Lamp", "model": "yeelink.light.x", "did": "222", "localip": "192.168.1.20", "token": OTHER_KEY, "mac": "CC:DD:EE:00:00:02"}
SECOND = {**VACUUM, "did": "333", "token": OTHER_KEY}
EVIL = "https://evil.example.com"


class Reply(io.BytesIO):
    def __init__(self, status, body, headers):
        super().__init__(body)
        self.code = self.status = status
        self.msg, self.headers = "", email.message.Message()
        for name, value in headers:
            self.headers[name] = value

    def info(self):
        return self.headers


class FakeXiaomi:
    """[case] names what goes wrong."""

    def __init__(self, case="ok", devices=(LAMP, VACUUM)):
        self.case, self.devices, self.sent, self.waits, self.checks = case, list(devices), [], 0, 0

    def open(self, request):
        self.sent.append(request)
        print("chatty library: SECRETticket")
        sys.stderr.write("SECRETcookie\n")
        return Reply(*self.answer(urlsplit(request.full_url), request))

    def answer(self, url, request):
        case, page = self.case, lambda value: b"&&&START&&&" + json.dumps(value).encode()
        step = {"/longPolling/loginUrl": "start", "/pass/qr": "picture", "/lp/s": "wait", "/sts": "finish"}.get(url.path, "list")
        kind = case[:-len(step) - 1] if case.endswith(" " + step) else ""
        if kind == "crash":
            raise RuntimeError(f"failed at {request.full_url} SECRETticket SECRETcookie {SSECURITY} {KEY}")
        if kind == "network":
            raise signin.urllib.error.URLError(f"{request.full_url} SECRETticket")
        if kind == "bad certificate":
            raise signin.urllib.error.URLError(ssl.SSLCertVerificationError("SECRETticket"))
        if kind == "Ctrl+C":
            raise KeyboardInterrupt("SECRETticket")
        if kind == "garbage":
            return 200, b"SECRETbody not json", []
        if kind == "refused":
            return 401, b"SECRETbody", []
        if kind == "redirect":
            return 302, b"", [("Location", EVIL + "/?t=SECRETticket")]
        if kind == "http redirect":
            return 302, b"", [("Location", "http://account.xiaomi.com/?t=SECRETticket")]
        if step == "start":
            return 200, page({"qr": (EVIL if case == "evil picture link" else "https://account.xiaomi.com") + "/pass/qr?ticket=SECRETticket",
                "loginUrl": "https://account.xiaomi.com/login?SECRETlogin", "timeout": 300,
                "lp": (EVIL if case == "evil waiting link" else "https://c3.lp.account.xiaomi.com") + "/lp/s?k=SECRETticket"}), []
        if step == "picture":
            return 200, b"MZ a program" if case == "not a picture" else b"\x89PNG\r\n\x1a\nfake", []
        if step == "wait":
            self.waits += 1
            if case == "slow scan" and self.waits < 4:
                raise TimeoutError("SECRETticket")
            host = EVIL if case == "evil finish link" else "https://sts.api.io.mi.com"
            return 200, page({"userId": "SECRETuser", "ssecurity": SSECURITY, "cUserId": "SECRETuser", "passToken": "SECRETpass",
                "location": host + "/sts?auth=SECRETticket"}), []
        if step == "finish":
            if case == "good redirect" and "again" not in url.query:
                return 302, b"", [("Location", "https://sts.api.io.mi.com/sts?again=1")]
            return 200, b"ok", [] if case == "no session" else [("Set-Cookie", "serviceToken=SECRETservice; Path=/")]
        if case == "one region refuses" and url.netloc == "in.api.io.mi.com":
            return 401, b"SECRETbody", []
        region = "sg.api.io.mi.com" if case == "one region refuses" else "in.api.io.mi.com"
        here = url.netloc == region
        single, shared_home = case in ("shared one by one", "shared one by one, no key"), case == "shared home"
        if url.path.endswith("gethome"):
            result = {"homelist": [{"id": 1}] if here and not single and not shared_home else []}
        elif url.path.endswith("get_device_cnt"):
            if case.startswith("logout"):
                self.checks += 1  # the first was the search for devices, the second is the check before the password change
                if self.checks > 4 and case == "logout works" or self.checks in (4, 6) and case == "logout unclear":
                    return 401, b"SECRETbody", []
                if self.checks > 4 and case == "logout server trouble":
                    return 503, b"SECRETbody", []
                if self.checks > 1 and case == "logout not checkable":
                    raise signin.urllib.error.URLError("SECRETticket")
            result = {"share": {"share_family": [{"home_id": 9, "home_owner": 8}] if here and shared_home else None}}
        elif url.path.endswith("home_device_list"):
            result = {"device_info": [{**d, "token": ""} for d in self.devices] if case == "key only in the shared list" else self.devices}
        else:
            result = {"list": self.devices if here and (single or case == "key only in the shared list") else []}
        nonce = base64.b64decode(parse_qs(url.query)["_nonce"][0])
        key = hashlib.sha256(base64.b64decode(SSECURITY) + nonce).digest()
        return 200, base64.b64encode(signin.rc4(key, json.dumps({"result": result}).encode())), []


class FakeRobot:
    """Stands in for the home network."""

    def __init__(self, case="ok"):
        self.case, self.sent = case, []
        self.key = bytes.fromhex(OTHER_KEY if case == "robot has another key" else KEY)
        self.device = (999 if case == "robot has another ID" else 111).to_bytes(4, "big")
        self.ip = "192.168.1.77" if case == "address changed" else "192.168.1.14"

    def exchange(self, packet, addresses, seconds):
        self.sent.append((packet, list(addresses)))
        assert all(map(miio.at_home, addresses))
        if self.case == "robot silent" or (self.ip not in addresses and "255.255.255.255" not in addresses):
            return []
        if packet == miio.HELLO:
            return [(b"\x21\x31\x00\x20" + bytes(4) + self.device + (5000).to_bytes(4, "big") + b"\xff" * 16, self.ip)]
        ours = bytes.fromhex(KEY)
        asked = miio.unpack(ours, packet)
        assert asked["method"] == "miIO.info", "the robot was asked to do something"
        info = {"model": "ijai.vacuum.v10" if self.case == "robot is another model" else signin.S10, "token": KEY,
                "mac": "00:00:00:00:00:00" if self.case == "robot has another hardware address" else VACUUM["mac"].lower()}
        reply = miio.pack(self.key, self.device, 5001, {"id": 77 if self.case == "robot repeats an old answer" else asked["id"], "result": info})
        return [(reply[:-1] + b"?" if self.case == "robot answer damaged" else reply, self.ip)]


def no_network(event, args):
    if event in ("socket.connect", "socket.sendto", "socket.getaddrinfo"):
        raise AssertionError("REAL NETWORK USED")


def child(case, root):
    """One whole run in its own process, so that everything it prints can be caught."""
    root, opened = pathlib.Path(root), []
    signin.OURS.add(pathlib.Path(__file__).resolve())
    devices = {"two S10s": [VACUUM, SECOND], "no vacuum": [LAMP], "another vacuum model": [{**VACUUM, "model": "roborock.vacuum.s5"}],
               "bad key": [{**VACUUM, "token": "SECRETbody"}], "no key given": [{**VACUUM, "token": ""}], "shared one by one, no key": [{**VACUUM, "token": None}], "no hardware address": [{**VACUUM, "mac": None}], "same twice": [VACUUM, VACUUM],
               "internet address": [{**VACUUM, "localip": "8.8.8.8"}]}.get(case, [LAMP, VACUUM])
    cloud, robot, real = FakeXiaomi(case, devices), FakeRobot(case), vault.windows

    def windows(tool, *args, **env):
        if tool == "icacls.exe" and case == "lock fails quietly":
            return ""
        if tool == "icacls.exe" and case == "lock fails":
            raise vault.Stop("Windows could not run icacls.exe.")
        return real(tool, *args, **env)

    def protect(raw, real=vault.protect):
        if case == "encryption fails":
            raise vault.Stop("Windows could not encrypt or decrypt the key.")
        return raw if case == "encryption does nothing" else real(raw)
    clock = [0.0]

    def sleep(seconds):
        clock[0] += seconds
    sys.addaudithook(no_network)
    with mock.patch.object(signin.urllib.request.HTTPSHandler, "https_open", lambda self, request: cloud.open(request)), \
         mock.patch.object(miio, "exchange", robot.exchange), mock.patch.object(vault, "windows", windows), \
         mock.patch.object(vault, "protect", protect), \
         mock.patch.object(vault, "unprotect", (lambda raw: raw) if case == "encryption does nothing" else vault.unprotect), \
         mock.patch.object(signin.time, "sleep", sleep), mock.patch.object(signin.time, "monotonic", lambda: clock[0]), \
         mock.patch.object(os, "startfile", lambda p: opened.append(pathlib.Path(p).exists()), create=True):
        code = signin.main(["--sign-in"] + ["--prove-logout"] * case.startswith("logout"), root)
    (root / "report.json").write_text(json.dumps({"code": code, "opened": opened, "count": len(cloud.sent), "robot": len(robot.sent), "paths": sorted({urlsplit(r.full_url).path for r in cloud.sent}),
        "hosts": sorted({"://".join(urlsplit(r.full_url)[:2]) for r in cloud.sent})}))


STEPS = ["start", "picture", "wait", "finish", "list"]
KINDS = ["crash", "network", "garbage", "Ctrl+C", "refused", "redirect", "http redirect", "bad certificate"]


class Runs(unittest.TestCase):
    BAD = [f"{kind} {step}" for kind in KINDS for step in STEPS]
    CLOUD = ["evil picture link", "evil waiting link", "evil finish link", "not a picture", "no session", "two S10s", "no vacuum",
             "another vacuum model", "bad key", "no key given", "shared one by one, no key", "no hardware address"]
    ROBOT = ["robot silent", "robot has another key", "robot has another ID", "robot is another model", "robot has another hardware address",
             "robot repeats an old answer", "robot answer damaged"]
    STORE = ["lock fails", "lock fails quietly", "encryption fails", "encryption does nothing", "not ignored"]
    GOOD = ["ok", "good redirect", "same twice", "stale picture", "slow scan", "address changed", "internet address", "one region refuses",
            "shared home", "shared one by one", "key only in the shared list"]

    LOGOUT = {"logout works": "really ended", "logout unclear": "Treat it as open", "logout server trouble": "Treat it as open",
              "logout ignored": "Treat it as open", "logout not checkable": "password anyway"}

    @classmethod
    def setUpClass(cls):
        cls.base = pathlib.Path(tempfile.mkdtemp(prefix="xiaomi-test-"))
        cases = cls.GOOD + cls.BAD + cls.CLOUD + cls.ROBOT + cls.STORE + list(cls.LOGOUT)
        with concurrent.futures.ThreadPoolExecutor(int(os.environ.get("WORKERS", 6))) as pool:
            cls.results = dict(zip(cases, pool.map(cls.go, cases)))

    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.base)

    @classmethod
    def go(cls, case):
        root = cls.base / case.replace(" ", "-").replace("+", "")
        (root / "signing").mkdir(parents=True)
        subprocess.run(["git", "init", "-q", str(root)], check=True)
        (root / ".gitignore").write_text("" if case == "not ignored" else "signing/\n")
        if case == "stale picture":
            (root / "signing" / "xiaomi-qr.png").write_text("old")
        environment = {**os.environ, "HTTPS_PROXY": "http://evil.example.com:1", "SSL_CERT_FILE": "C:/evil.pem", "SSLKEYLOGFILE": str(root / "keys.log")}
        done = subprocess.run([sys.executable, "-I", "-S", "-B", __file__, "--child", case, str(root)], capture_output=True, text=True, env=environment, cwd=root, timeout=60)
        report = json.loads((root / "report.json").read_text()) if (root / "report.json").exists() else {}
        return root, done.stdout + done.stderr, report

    def test_good_runs_save_only_the_vacuum(self):
        for case in self.GOOD:
            with self.subTest(case):
                root, printed, report = self.results[case]
                self.assertEqual(0, report.get("code"), printed)
                saved = vault.load(root)
                self.assertEqual({"model": signin.S10, "did": "111", "mac": VACUUM["mac"], "token": KEY,
                                  "last_ip": "192.168.1.77" if case == "address changed" else "192.168.1.14"}, {**saved, "token": saved["token"].reveal()})
                self.assertEqual("Scan the QR code with your phone.\nSigned in.\nThe robot proved that it is this S10.\n"
                                 "Its key is saved, encrypted by Windows.\n", printed)
                self.assertEqual([True], report["opened"])

    def test_the_file_is_open_to_this_user_only(self):
        self.assertEqual((True, [f"(A;;FA;;;{vault.my_sid()})"]), vault.access(vault.key_file(self.results["ok"][0])))

    def test_bad_runs_save_nothing(self):
        for case in self.BAD + self.CLOUD + self.ROBOT + self.STORE:
            with self.subTest(case):
                root, printed, report = self.results[case]
                self.assertEqual(1, report.get("code"), printed)
                self.assertEqual([], list((root / "signing").iterdir()))

    def test_the_robot_is_only_contacted_after_a_good_sign_in(self):
        for case in self.BAD + self.CLOUD:
            with self.subTest(case):
                self.assertEqual(0, self.results[case][2]["robot"])

    def test_the_picture_is_always_deleted(self):
        for case, (root, _, _) in self.results.items():
            with self.subTest(case):
                self.assertFalse((root / "signing" / "xiaomi-qr.png").exists())

    def test_nothing_secret_is_printed_or_written_anywhere(self):
        for case, (root, printed, _) in self.results.items():
            with self.subTest(case):
                self.assertNotIn("Traceback", printed)
                self.assertNotIn("https://", printed)
                for secret in SECRETS:
                    self.assertNotIn(secret, printed)
                for file in root.rglob("*"):  # the key file too: it is encrypted
                    if file.is_file():
                        self.assertFalse([s for s in SECRETS if s.encode() in file.read_bytes()], file)
                self.assertFalse((root / "keys.log").exists())

    def test_only_xiaomi_is_ever_contacted(self):
        for case, (_, printed, report) in self.results.items():
            with self.subTest(case):
                self.assertNotIn("NETWORK", printed)
                for host in report["hosts"]:
                    self.assertTrue(host.startswith("https://") and signin.allowed_host(host[8:]), host)
        for case in ["evil picture link", "evil waiting link", "evil finish link"] + [k + s for k in ("redirect ", "http redirect ") for s in STEPS]:
            with self.subTest(case):
                self.assertIn("Refused an address", self.results[case][1])

    def test_the_session_is_called_ended_only_when_xiaomi_rejects_it(self):
        for case, words in self.LOGOUT.items():
            with self.subTest(case):
                root, printed, report = self.results[case]
                self.assertEqual((0, True), (report["code"], vault.key_file(root).exists()), printed)
                self.assertIn(words, printed)
                self.assertEqual(case == "logout works", "really ended" in printed)

    def test_it_only_reads_and_never_touches_sharing(self):
        known = {"/longPolling/loginUrl", "/pass/qr", "/lp/s", "/sts"} | {"/app" + p for p in (
            "/v2/homeroom/gethome", "/v2/user/get_device_cnt", "/v2/home/home_device_list", "/home/device_list")}
        for case, (_, _, report) in self.results.items():
            with self.subTest(case):
                self.assertLessEqual(set(report["paths"]), known)
        for case in ("no key given", "shared one by one, no key"):
            root, printed, report = self.results[case]
            self.assertIn("gave this account no key", printed)
            self.assertIn("/app/home/device_list", report["paths"], "the shared list was tried too")
            self.assertEqual([], list((root / "signing").iterdir()))

    def test_a_failure_after_the_scan_says_to_change_the_password(self):
        before = [f"{k} {s}" for k in KINDS for s in ("start", "picture", "wait")] + ["evil picture link", "evil waiting link", "not a picture", "not ignored"]
        for case in self.BAD + self.CLOUD + self.ROBOT + self.STORE:
            with self.subTest(case):
                self.assertEqual(case not in before, "Change this account's password now" in self.results[case][1])

    def test_a_false_certificate_ends_the_wait(self):
        self.assertIn("could not prove", self.results["bad certificate wait"][1])

    def test_it_does_not_ask_for_ever(self):
        self.assertLessEqual(self.results["network wait"][2]["count"], signin.MAX_REQUESTS + 1)


class Pieces(unittest.TestCase):
    def test_addresses(self):
        for url in ["https://account.xiaomi.com/a", "https://in.api.io.mi.com/app/v2", "https://sts.api.io.mi.com/sts", "https://c3.lp.account.xiaomi.com/lp/s"]:
            signin.check_url(url)
        for url in ["http://account.xiaomi.com/", "https://example.com/", "https://account.xiaomi.com.example.com/", "https://evilaccount.xiaomi.com/",
                    "https://mi.com/", "https://other.xiaomi.com/", "https://account.xiaomi.com:8443/", "https://user@account.xiaomi.com/",
                    "https://account.xiaomi.com@example.com/", "https://example.com\\@account.xiaomi.com/", "https://example.com#@account.xiaomi.com/",
                    "https://a.b.lp.account.xiaomi.com/", "ftp://account.xiaomi.com/", "https:///x", "https://account.xiaomi.com/a b", "https://account.xiaomi.com/\r\nX: y"]:
            with self.subTest(url), self.assertRaises(signin.Stop):
                signin.check_url(url)

    def test_the_last_step_before_sending_checks_too(self):
        with self.assertRaises(signin.Stop):
            signin.XiaomiOnly().https_open(signin.urllib.request.Request(EVIL))

    def test_the_second_lock(self):
        for event, args in [("socket.getaddrinfo", ("example.com", 443)), ("socket.getaddrinfo", (b"example.com", 443)), ("socket.bind", (None, ("", 31415))),
                            ("socket.sendto", (None, ("8.8.8.8", 54321))), ("socket.sendto", (None, ("192.168.1.14", 53)))]:
            with self.subTest(event), self.assertRaises(signin.Stop):
                signin.guard_sockets(event, args)
        signin.guard_sockets("socket.getaddrinfo", ("account.xiaomi.com", 443))
        signin.guard_sockets("socket.sendto", (None, ("192.168.1.14", 54321)))

    def test_the_robot_is_only_looked_for_at_home(self):
        for address in ["8.8.8.8", "192.169.0.1", "evil.example.com", "::1", "127.0.0.1", ""]:
            with self.subTest(address), self.assertRaises(vault.Stop):
                miio.exchange(miio.HELLO, [address], 0)

    def test_real_messages_on_this_pc(self):
        """The real socket code, with this PC standing in for the network: one address refuses, another answers late."""
        class Local(socket.socket):
            def sendto(self, data, address):
                return super().sendto(data, {"192.168.1.14": ("127.0.0.1", closed), "192.168.1.255": robot.getsockname()}[address[0]])
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as spare:
            spare.bind(("127.0.0.1", 0))
            closed = spare.getsockname()[1]
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as robot:
            robot.bind(("127.0.0.1", 0))
            robot.settimeout(5)

            def answer():
                data, sender = robot.recvfrom(100)
                threading.Event().wait(0.3)
                robot.sendto(b"heard " + data, sender)
            thread = threading.Thread(target=answer, daemon=True)
            thread.start()
            with mock.patch.object(miio.socket, "socket", Local):
                self.assertEqual([(b"heard hi", "127.0.0.1")], miio.exchange(b"hi", ["192.168.1.14", "192.168.1.255"], 1))
            thread.join(5)

    def test_an_impostor_with_a_false_certificate_gets_nothing(self):
        openssl = shutil.which("openssl")
        self.assertTrue(openssl)
        folder = pathlib.Path(tempfile.mkdtemp(prefix="xiaomi-test-"))
        self.addCleanup(shutil.rmtree, folder)
        subprocess.run([openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2", "-subj", "/CN=account.xiaomi.com", "-addext",
                        "subjectAltName=DNS:account.xiaomi.com", "-keyout", folder / "k.pem", "-out", folder / "c.pem"],
                       check=True, capture_output=True, env={**os.environ, "MSYS_NO_PATHCONV": "1"})
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.load_cert_chain(folder / "c.pem", folder / "k.pem")
        got, server = [], socket.create_server(("127.0.0.1", 0))

        def serve():
            for _ in range(2):
                raw, _ = server.accept()
                try:
                    with context.wrap_socket(raw, server_side=True) as tls:
                        got.append(tls.recv(4096))
                        tls.sendall(b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nhi")
                except OSError:
                    pass
        thread = threading.Thread(target=serve, daemon=True)
        thread.start()
        connect = lambda address, *a, real=socket.create_connection, **k: real(("127.0.0.1", server.getsockname()[1]), 10)
        with mock.patch.object(socket, "create_connection", connect):
            with self.assertRaises(signin.urllib.error.URLError) as refused:
                signin.Xiaomi().fetch("https://account.xiaomi.com/?SECRET")
            self.assertIsInstance(refused.exception.reason, ssl.SSLCertVerificationError)
            self.assertEqual([], got)
            trusting = signin.Xiaomi()  # the control: with that certificate trusted, the same server is reached
            next(h for h in trusting.opener.handlers if isinstance(h, signin.XiaomiOnly))._context.load_verify_locations(folder / "c.pem")
            self.assertEqual(b"hi", trusting.fetch("https://account.xiaomi.com/"))
        thread.join(5)
        server.close()

    def test_same_requests_as_the_pinned_extractor(self):
        """The reviewed extractor is run here, against the fake, as the reference for our own code."""
        import requests
        from requests.adapters import HTTPAdapter
        path = HERE / "vendor" / "token_extractor.py"
        code = path.read_bytes()
        self.assertEqual("e4eb8220df0f68c945c21cde5dbc5a0a276e7a035857b568d9423788ef192a30", hashlib.sha256(code).hexdigest())

        class ARC4:
            def __init__(self, key): self.key, self.past = key, 0
            new = classmethod(lambda cls, key: cls(key))
            def encrypt(self, data):
                if data == bytes(1024) and not self.past:
                    self.past = 1
                    return b""
                return signin.rc4(self.key, data)
        crypto, cipher, colors = types.ModuleType("Crypto"), types.ModuleType("Crypto.Cipher"), types.ModuleType("colorama")
        cipher.ARC4, crypto.Cipher = ARC4, cipher
        colors.Fore = colors.Style = type("Any", (), {"__getattr__": lambda s, n: ""})()
        colors.init = lambda *a, **k: None
        module = types.ModuleType("extractor")
        with mock.patch.dict(sys.modules, {"Crypto": crypto, "Crypto.Cipher": cipher, "colorama": colors}), mock.patch.object(sys, "argv", ["x"]):
            exec(compile(code, "extractor", "exec"), module.__dict__)
        module.print_if_interactive = lambda *a: None
        module.present_image_image = lambda *a, **k: None

        def wire(url, headers):
            skip = {"host", "connection", "accept", "accept-encoding", "content-length", "cookie", "user-agent"}
            cookies = headers.get("Cookie") or ""
            return url, {k.lower(): v for k, v in headers.items() if k.lower() not in skip}, sorted(c for c in cookies.split("; ") if c), headers.get("User-Agent") or headers.get("User-agent")

        def session(run):
            fake, sent = FakeXiaomi("shared home"), []

            def via_requests(adapter, request, **k):
                sent.append(wire(request.url, dict(request.headers)))
                status, body, headers = fake.answer(urlsplit(request.url), None)
                reply = requests.Response()
                reply.status_code, reply._content, reply.url, reply.request = status, body, request.url, request
                for name, value in headers:
                    if name == "Set-Cookie":
                        reply.cookies.set("serviceToken", "SECRETservice")
                return reply

            def via_urllib(handler, request):
                sent.append(wire(request.full_url, dict(request.header_items())))
                return Reply(*fake.answer(urlsplit(request.full_url), request))
            random.seed(7)
            with mock.patch("os.urandom", lambda n: bytes(range(n))), mock.patch("time.time", lambda: 1.8e9), \
                 mock.patch.object(HTTPAdapter, "send", via_requests), mock.patch.object(signin.urllib.request.HTTPSHandler, "https_open", via_urllib):
                run()
            return sent

        def theirs():
            cloud = module.QrCodeXiaomiCloudConnector()
            self.assertTrue(cloud.login())
            cloud.get_homes("in"), cloud.get_dev_cnt("in")
            self.assertEqual([LAMP, VACUUM], cloud.get_devices("in", 9, 8)["result"]["device_info"])

        def ours():
            cloud = signin.Xiaomi()
            cloud.sign_in(lambda image: None)
            self.assertEqual([LAMP, VACUUM], cloud.devices("in"))
        original, replacement = session(theirs), session(ours)
        self.assertEqual(7, len(original))
        for a, b in zip(original, replacement, strict=True):
            self.assertEqual(parse_qsl(urlsplit(a[0]).query), parse_qsl(urlsplit(b[0]).query))
            self.assertEqual(a[0], b[0])
            self.assertEqual(a[1:3], b[1:3])
            self.assertTrue(a[3] == b[3] or a[3].startswith("python-requests"))

    def test_robot_messages_against_openssl(self):
        """Our packets are opened, and packets for us made, by OpenSSL instead of by our own code."""
        token, md5 = bytes.fromhex(KEY), lambda b: hashlib.md5(b).digest()
        key, iv = md5(token), md5(md5(token) + token)

        def aes(data, *flags):
            return subprocess.run([shutil.which("openssl"), "enc", "-aes-128-cbc", "-K", key.hex(), "-iv", iv.hex(), *flags], input=data, capture_output=True, check=True).stdout
        packet = miio.pack(token, bytes(3) + b"\x6f", 7, {"id": 1, "method": "miIO.info", "params": []})
        self.assertEqual(len(packet), int.from_bytes(packet[2:4], "big"))
        self.assertEqual(packet[16:32], md5(packet[:16] + token + packet[32:]))
        self.assertEqual({"id": 1, "method": "miIO.info", "params": []}, json.loads(aes(packet[32:], "-d")))
        body = aes(b'{"id":1,"result":["ok"]}\0')
        head = b"\x21\x31" + (32 + len(body)).to_bytes(2, "big") + bytes(12)
        self.assertEqual({"id": 1, "result": ["ok"]}, miio.unpack(token, head + md5(head + token + body) + body))
        for broken in [head + bytes(16) + body, head, b""]:
            with self.assertRaises(vault.Stop):
                miio.unpack(token, broken)

    def test_only_this_windows_user_and_purpose_can_decrypt(self):
        sealed = vault.protect(b"SECRET")
        self.assertNotIn(b"SECRET", sealed)
        self.assertEqual(b"SECRET", vault.unprotect(sealed))
        with mock.patch.object(vault, "PURPOSE", b"other"), self.assertRaises(vault.Stop):
            vault.unprotect(sealed)
        with self.assertRaises(vault.Stop):
            vault.unprotect(sealed[:-1] + bytes([sealed[-1] ^ 1]))

    def test_a_secret_does_not_show_itself(self):
        import copy, pickle
        secret = vault.Secret(KEY)
        for text in (str(secret), repr(secret), f"{secret}", f"{secret:>40}", "%s" % secret, repr({"token": secret})):
            self.assertNotIn(KEY, text)
        for copier in (pickle.dumps, json.dumps, copy.copy):
            with self.assertRaises(TypeError):
                copier(secret)

    def command(self, *flags):
        done = subprocess.run([sys.executable, *flags], capture_output=True, text=True, timeout=30)
        return done.returncode, done.stdout + done.stderr

    def test_it_runs_only_on_pythons_own_code(self):
        script = str(HERE / "xiaomi_signin.py")
        self.assertEqual((0, "Nothing was done. Add --sign-in to start.\n"), self.command("-I", "-S", "-B", script))
        self.assertEqual((1, "Start it with: python -I -S -B\n"), self.command("-E", "-P", "-B", script, "--sign-in"))
        with mock.patch.object(signin.sys, "flags", types.SimpleNamespace(isolated=1, no_site=1)):
            with self.assertRaisesRegex(vault.Stop, "outside Python"):
                signin.check_python()  # this test file itself is the outside code
            with mock.patch.object(signin, "PYTHON", (3, 11, 3)), self.assertRaisesRegex(vault.Stop, "version"):
                signin.check_python()

    def test_closing_drops_the_session(self):
        with mock.patch.object(signin.urllib.request.HTTPSHandler, "https_open", lambda h, request, fake=FakeXiaomi(): fake.open(request)), \
             contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            cloud = signin.Xiaomi()
            cloud.sign_in(lambda image: None)
        self.assertTrue(cloud.service and len(cloud.jar))
        cloud.close()
        self.assertEqual((0, None, None, None), (len(cloud.jar), cloud.user, cloud.security, cloud.service))

    def test_forgetting(self):
        with tempfile.TemporaryDirectory(prefix="xiaomi-test-") as folder:
            root = pathlib.Path(folder)
            (root / "signing").mkdir()
            vault.key_file(root).write_bytes(b"x")
            vault.forget(root)
            self.assertFalse(vault.key_file(root).exists())
            with self.assertRaisesRegex(vault.Stop, "No vacuum key"):
                vault.load(root)

    def test_the_real_files_would_be_ignored_by_git(self):
        for name in ("vacuum.dpapi", "vacuum.dpapi.new", "xiaomi-qr.png"):
            vault.check_ignored(signin.ROOT, signin.ROOT / "signing" / name)


if __name__ == "__main__":
    if sys.argv[1:2] == ["--child"]:
        child(sys.argv[2], sys.argv[3])
    else:
        unittest.main(verbosity=2)
