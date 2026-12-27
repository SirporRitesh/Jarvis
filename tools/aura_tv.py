"""Hands the vacuum's key to Jarvis on the TV, encrypted so that only that TV can open it. Prints no part of it.

    python -I -S -B tools/aura_tv.py <adb> <tv address:port>
"""
import base64
import hashlib
import os
import pathlib
import re
import subprocess
import sys

TOOLS = pathlib.Path(__file__).resolve().parent
sys.path.append(str(TOOLS))
import aura_vault


def numbers(der):
    """The two numbers of an RSA public key as Java writes it."""
    def item(data, at):
        size, at = data[at + 1], at + 2
        if size & 128:
            many = size & 127
            size, at = int.from_bytes(data[at:at + many], "big"), at + many
        return data[at:at + size], at + size
    outer, _ = item(der, 0)
    _, after = item(outer, 0)
    bits, _ = item(outer, after)
    pair, _ = item(bits[1:], 0)
    n, after = item(pair, 0)
    e, _ = item(pair, after)
    return int.from_bytes(n, "big"), int.from_bytes(e, "big")


def seal(plain, n, e):
    """RSA-OAEP: SHA-256, with SHA-1 inside the mask, as Android's key store does it."""
    size, hashed = (n.bit_length() + 7) // 8, hashlib.sha256(b"").digest()
    if size < 256 or len(plain) > size - 66:
        raise aura_vault.Stop("The TV's public key is not in the expected form.")

    def mask(data, seed):
        stream = b"".join(hashlib.sha1(seed + i.to_bytes(4, "big")).digest() for i in range(len(data) // 20 + 1))
        return bytes(a ^ b for a, b in zip(data, stream))
    seed = os.urandom(32)
    block = mask(hashed + bytes(size - len(plain) - 66) + b"\1" + plain, seed)
    return pow(int.from_bytes(b"\0" + mask(seed, block) + block, "big"), e, n).to_bytes(size, "big")


def main(adb, tv):
    def ask(action, *extra):
        done = subprocess.run([adb, "-s", tv, "shell", "am", "broadcast", "--include-stopped-packages", "-n", "tv.aura.bard/.VacuumKeyReceiver", "-a", action, *extra],
                              capture_output=True, text=True, timeout=40)
        found = re.search(r'data="([^"]*)"', done.stdout)
        return found[1] if found else "no answer"
    state = subprocess.run([adb, "-s", tv, "shell", "dumpsys", "package", "tv.aura.bard"], capture_output=True, text=True, timeout=40).stdout
    if "HAS_CODE" not in state or "DEBUGGABLE" in state:
        raise aura_vault.Stop("The TV has a debug build of Jarvis, so the key was not sent.")
    public = ask("public")
    if len(public) < 300:
        raise aura_vault.Stop("The TV did not give its public key: " + public[:60])
    v = aura_vault.load(TOOLS.parent)
    sealed = seal(f"{v['did']} {v['token'].reveal()} {v['last_ip']}".encode(), *numbers(base64.b64decode(public)))
    print("key:", ask("keep", "--es", "sealed", base64.b64encode(sealed).decode()))
    print("the TV asks the vacuum:", ask("check"))


if __name__ == "__main__":
    try:
        main(*sys.argv[1:3])
    except aura_vault.Stop as stop:
        sys.exit(str(stop))
