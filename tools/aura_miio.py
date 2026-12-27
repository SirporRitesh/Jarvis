"""The little of Xiaomi's local protocol needed to prove which robot a key belongs to. It never starts anything."""
import ctypes
import hashlib
import ipaddress
import json
import socket
import time

from aura_vault import SYSTEM32, Stop

PORT = 54321
HELLO = bytes.fromhex("21310020" + "ff" * 28)


HOME = [ipaddress.ip_network(n) for n in ("192.168.0.0/16", "10.0.0.0/8", "172.16.0.0/12")]


def at_home(address):
    """Is this an address on the home network? Xiaomi's servers and the internet never are."""
    try:
        return address == "255.255.255.255" or any(ipaddress.IPv4Address(address) in network for network in HOME)
    except ValueError:
        return False


def aes_cbc(key, iv, data, encrypt):
    """AES-128-CBC with padding, done by Windows."""
    dll = ctypes.WinDLL("bcrypt.dll", winmode=SYSTEM32)
    algorithm, handle, size = ctypes.c_void_p(), ctypes.c_void_p(), ctypes.c_ulong()

    def ok(status):
        if status:
            raise Stop("The robot's answer could not be decrypted with this key." if not encrypt else "Windows could not encrypt.")
    ok(dll.BCryptOpenAlgorithmProvider(ctypes.byref(algorithm), ctypes.c_wchar_p("AES"), None, 0))
    try:
        ok(dll.BCryptGenerateSymmetricKey(algorithm, ctypes.byref(handle), None, 0, key, len(key), 0))
        out = ctypes.create_string_buffer(len(data) + 16)
        ok((dll.BCryptEncrypt if encrypt else dll.BCryptDecrypt)(handle, data, len(data), None, ctypes.create_string_buffer(iv, 16), 16,
                                                                 out, len(out), ctypes.byref(size), 1))
        return out.raw[:size.value]
    finally:
        if handle:
            dll.BCryptDestroyKey(handle)
        dll.BCryptCloseAlgorithmProvider(algorithm, 0)


def keys(token):
    key = hashlib.md5(token).digest()
    return key, hashlib.md5(key + token).digest()


def pack(token, device, stamp, message):
    body = aes_cbc(*keys(token), json.dumps(message).encode(), True)
    head = b"\x21\x31" + (32 + len(body)).to_bytes(2, "big") + bytes(4) + device + stamp.to_bytes(4, "big")
    return head + hashlib.md5(head + token + body).digest() + body


def unpack(token, packet):
    head, seal, body = packet[:16], packet[16:32], packet[32:]
    if len(packet) <= 32 or hashlib.md5(head + token + body).digest() != seal:
        raise Stop("The robot did not accept this key, so nothing was saved.")
    return json.loads(aes_cbc(*keys(token), body, False).rstrip(b"\0"))


def exchange(packet, addresses, seconds):
    """Sends [packet] on the home network and returns the answers. Refuses any other destination."""
    if not all(map(at_home, addresses)):
        raise Stop("Refused to contact a robot outside the home network.")
    answers, end = [], time.monotonic() + seconds
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp:
        udp.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        for address in addresses:
            udp.sendto(packet, (address, PORT))
        while (left := end - time.monotonic()) > 0:
            udp.settimeout(left)
            try:
                data, (sender, _) = udp.recvfrom(4096)
            except ConnectionResetError:
                continue  # Windows' way of saying that some other device refused; the robot may still answer
            except OSError:
                break
            answers.append((data, sender))
            if len(addresses) == 1:
                break
    return answers


def find(did, hint):
    """Where the robot with this device ID is now. [hint] is Xiaomi's last known address and may be out of date."""
    wanted = (int(did) & 0xFFFFFFFF).to_bytes(4, "big")
    places = ["255.255.255.255"]
    if hint and at_home(hint):
        places += [hint, hint.rsplit(".", 1)[0] + ".255"]
    for _ in range(3):
        for data, sender in exchange(HELLO, places, 2):
            if len(data) == 32 and data[:2] == b"\x21\x31" and data[8:12] == wanted:
                return sender, wanted, int.from_bytes(data[12:16], "big")
    raise Stop("The vacuum did not answer on the home network, so nothing was saved. Is it on its dock and on this Wi-Fi?")


def describe(did, hint, token):
    """Asks the robot who it is. It can only answer readably if the key is really its own."""
    ip, device, stamp = find(did, hint)
    for attempt in range(1, 4):
        for data, _ in exchange(pack(token, device, stamp + attempt, {"id": attempt, "method": "miIO.info", "params": []}), [ip], 3):
            reply = unpack(token, data)
            if reply.get("id") != attempt:
                continue  # a late or repeated answer to something else
            result = reply.get("result") or {}
            return {"ip": ip, "model": result.get("model"), "mac": result.get("mac")}
    raise Stop("The vacuum did not accept this key, so nothing was saved.")
