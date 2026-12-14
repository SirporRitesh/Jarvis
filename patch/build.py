"""Turn an official TizenTube Cobalt APK into the family's "Youtube" build.

Usage (from D:\\TVLauncher):  python -I patch/build.py apk/cobalt-arm.apk
Result: patch/out/youtube.apk, signed with signing/youtube.keystore.

Keep signing/ safe: a build signed with another key cannot be installed over this one.
"""
import glob
import os
import pathlib
import re
import secrets
import shutil
import subprocess
import sys

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
PATCH = ROOT / "patch"
SRC = PATCH / "work" / "src"
OUT = PATCH / "out"
KEYSTORE = ROOT / "signing" / "youtube.keystore"
PASSFILE = ROOT / "signing" / "keystore.pass"
APKTOOL = [ "java", "-jar", str(PATCH / "tools" / "apktool.jar") ]
BUILD_TOOLS = sorted(glob.glob(os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\build-tools\*")))[-1]


def run(*cmd):
    subprocess.run([str(c) for c in cmd], check=True)


def card(logo, width, height):
    """The artwork on its own dark canvas at width x height, with the dot top right. Never stretched."""
    art = Image.open(ROOT / "YTicon.png").convert("RGB")
    background = art.getpixel((0, 0))
    canvas = Image.new("RGB", (width * 4, height * 4), background)  # drawn large, then scaled down
    piece = art.crop(logo["box"]) if logo["box"] else art
    scale = min(canvas.width * logo["fill"] / piece.width, canvas.height / piece.height)
    piece = piece.resize((round(piece.width * scale), round(piece.height * scale)), Image.LANCZOS)
    canvas.paste(piece, ((canvas.width - piece.width) // 2, (canvas.height - piece.height) // 2))
    draw = ImageDraw.Draw(canvas)
    d, m = round(canvas.height * 0.11), round(canvas.height * 0.08)
    ring = max(2, d // 7)
    x, y = canvas.width - m - d, m
    if logo.get("round"):  # the TV crops square icons to a circle, so the dot moves inside it
        x, y = round(canvas.width * 0.74) - d // 2, round(canvas.height * 0.26) - d // 2
    draw.ellipse([x - ring, y - ring, x + d + ring, y + d + ring], fill=(7, 8, 11))
    draw.ellipse([x, y, x + d, y + d], fill=(143, 134, 240))
    return canvas.resize((width, height), Image.LANCZOS)


def logo_box():
    art = Image.open(ROOT / "YTicon.png").convert("RGB")
    background = Image.new("RGB", art.size, art.getpixel((0, 0)))
    from PIL import ImageChops
    return ImageChops.difference(art, background).convert("L").point(lambda v: 255 if v > 24 else 0).getbbox()


def replace_art(folder_glob, name, logo):
    files = [p for p in SRC.glob(f"res/{folder_glob}/{name}*") if p.stem == name]
    assert files, f"no {name} found: TizenTube changed its resources"
    for old in files:
        width, height = Image.open(old).size
        old.unlink()
        card(logo, width, height).save(old.with_name(f"{name}.png"))
    return len(files)


def main(apk):
    shutil.rmtree(SRC, ignore_errors=True)
    run(*APKTOOL, "d", "-f", "-p", PATCH / "tools" / "framework", "-o", SRC, pathlib.Path(apk).resolve())

    manifest = SRC / "AndroidManifest.xml"
    text = manifest.read_text(encoding="utf-8")
    text, count = re.subn(r'(<application\b[^>]*?:label=")[^"]*(")', r"\g<1>Youtube\g<2>", text)
    assert count == 1, "application label not found in the manifest"
    manifest.write_text(text, encoding="utf-8")

    banners = replace_art("drawable*", "app_banner", {"box": None, "fill": 1.0})
    icons = replace_art("mipmap*", "ic_app", {"box": logo_box(), "fill": 0.84, "round": True})
    print(f"replaced {banners} banners and {icons} icons")

    OUT.mkdir(exist_ok=True)
    unsigned, aligned, signed = OUT / "unsigned.apk", OUT / "aligned.apk", OUT / "youtube.apk"
    run(*APKTOOL, "b", "-p", PATCH / "tools" / "framework", "-o", unsigned, SRC)
    run(f"{BUILD_TOOLS}\\zipalign.exe", "-f", "-P", "16", "4", unsigned, aligned)

    if not KEYSTORE.exists():
        KEYSTORE.parent.mkdir(exist_ok=True)
        PASSFILE.write_text(secrets.token_urlsafe(24), encoding="ascii")
        run("keytool", "-genkeypair", "-keystore", KEYSTORE, "-storepass:file", PASSFILE, "-alias", "youtube",
            "-keyalg", "RSA", "-keysize", "3072", "-validity", "10000", "-dname", "CN=Youtube personal build")
    run(f"{BUILD_TOOLS}\\apksigner.bat", "sign", "--ks", KEYSTORE, "--ks-pass", f"file:{PASSFILE}",
        "--ks-key-alias", "youtube", "--out", signed, aligned)
    run(f"{BUILD_TOOLS}\\apksigner.bat", "verify", signed)
    unsigned.unlink()
    aligned.unlink()
    print(f"built {signed}")


if __name__ == "__main__":
    main(sys.argv[1])
