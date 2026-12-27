"""Keeps the vacuum's key encrypted by Windows (DPAPI) for this Windows user on this PC, in a file only they may open."""
import ctypes
import json
import os
import pathlib
import re
import subprocess
from ctypes import wintypes

SYSTEM32 = 0x800  # load Windows' own copy of a DLL, never one lying in some other folder
PURPOSE = b"aura vacuum key v1"  # the same value is needed to decrypt


class Stop(Exception):
    """Ends the run. Its message is written by us, never taken from a response, so it is safe to show."""


class Secret:
    """Text that does not show itself when printed, logged or put in an error."""

    def __init__(self, value):
        self._value = value

    def reveal(self):
        return self._value

    def __repr__(self):
        return "<hidden>"

    __str__ = __repr__
    __format__ = lambda self, spec: "<hidden>"

    def __reduce__(self):
        raise TypeError("a secret is not saved this way")


class _Blob(ctypes.Structure):
    _fields_ = [("size", wintypes.DWORD), ("data", ctypes.POINTER(ctypes.c_char))]

    @classmethod
    def of(cls, raw):
        return cls(len(raw), ctypes.cast(ctypes.create_string_buffer(raw, len(raw)), ctypes.POINTER(ctypes.c_char)))


def _dpapi(name, raw):
    crypt32, kernel32 = ctypes.WinDLL("crypt32.dll", winmode=SYSTEM32), ctypes.WinDLL("kernel32.dll", winmode=SYSTEM32)
    kernel32.LocalFree.argtypes = [ctypes.c_void_p]
    out, no_window = _Blob(), 1
    if not getattr(crypt32, name)(ctypes.byref(_Blob.of(raw)), None, ctypes.byref(_Blob.of(PURPOSE)), None, None, no_window, ctypes.byref(out)):
        raise Stop("Windows could not encrypt or decrypt the key. It only opens for the Windows user who saved it.")
    try:
        return ctypes.string_at(out.data, out.size)
    finally:
        kernel32.LocalFree(out.data)


def protect(raw):
    return _dpapi("CryptProtectData", raw)


def unprotect(raw):
    return _dpapi("CryptUnprotectData", raw)


def windows(tool, *args, **env):
    path = pathlib.Path(os.environ["SystemRoot"], "System32", tool)
    done = subprocess.run([str(path), *args], capture_output=True, text=True, env={**os.environ, **env})
    if done.returncode:
        raise Stop(f"Windows could not run {path.name}.")
    return done.stdout.strip()


def my_sid():
    return re.search(r"S-1-[\d-]+", windows("whoami.exe", "/user", "/fo", "csv", "/nh"))[0]


def access(path):
    """Who may open the file: (does it ignore the folder's rights, the list of entries)."""
    sddl = windows(r"WindowsPowerShell\v1.0\powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                   "(Get-Acl -LiteralPath $env:CHECK).Sddl", CHECK=str(path))
    flags, entries = re.search(r"D:([A-Z]*)((?:\([^)]*\))*)", sddl).groups()
    return "P" in flags, re.findall(r"\([^)]*\)", entries)


def check_ignored(root, path):
    def git(*args):
        return subprocess.run(["git", "-C", str(root), *args, "--", str(path)], capture_output=True).returncode
    if git("check-ignore", "-q") != 0 or git("ls-files", "--error-unmatch") == 0:
        raise Stop("Git would keep the key file, so nothing was saved.")


def key_file(root):
    return root / "signing" / "vacuum.dpapi"


def save(root, vacuum):
    """[vacuum] has a Secret under "token". Only encrypted bytes ever reach the disk."""
    path = key_file(root)
    fresh = path.with_name(path.name + ".new")
    check_ignored(root, path)
    check_ignored(root, fresh)
    plain = json.dumps({**vacuum, "token": vacuum["token"].reveal()}).encode()
    sealed = protect(plain)
    if unprotect(sealed) != plain or vacuum["token"].reveal().encode() in sealed:
        raise Stop("Windows did not encrypt the key properly, so nothing was saved.")
    try:
        fresh.write_bytes(b"")
        sid = my_sid()
        windows("icacls.exe", str(fresh), "/inheritance:r", "/grant:r", f"*{sid}:F")
        if access(fresh) != (True, [f"(A;;FA;;;{sid})"]):
            raise Stop("Windows did not lock the key file, so nothing was saved.")
        fresh.write_bytes(sealed)
        os.replace(fresh, path)  # keeps the lock
    finally:
        fresh.unlink(missing_ok=True)


def load(root):
    try:
        sealed = key_file(root).read_bytes()
    except FileNotFoundError:
        raise Stop("No vacuum key is saved on this PC.") from None
    vacuum = json.loads(unprotect(sealed))
    return {**vacuum, "token": Secret(vacuum["token"])}


def forget(root):
    key_file(root).unlink(missing_ok=True)
