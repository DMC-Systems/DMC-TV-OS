"""Bereitet RetroDMC vor: Emulator-Kerne, eigene Laufzeit (C++), Spieledatenbank und Hilfsdateien der Kerne.
Ergebnis: Build/Retro/jni/<abi> und Build/Retro/assets   Aufruf: python Scripts/build_retro.py [Werkzeugordner] [Download-Ordner]
Quelle der Kerne: buildbot.libretro.com. Versionen und Pruefsummen stehen danach in Build/Retro/cores.json."""
import glob, gzip, hashlib, io, json, os, re, shutil, subprocess, sys, zipfile
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rdb import rdb
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); T = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Tools")); D = os.path.join(sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Downloads"), "retro")
O = os.path.join(R, "Build", "Retro"); j = os.path.join
CORES = ["fceumm", "snes9x", "mupen64plus_next_gles3", "gambatte", "mgba", "melondsds", "citra", "dolphin", "pcsx_rearmed", "play", "ppsspp", "genesis_plus_gx", "flycast", "fbneo", "cemu"]
DB = {"nes": "Nintendo - Nintendo Entertainment System", "snes": "Nintendo - Super Nintendo Entertainment System", "n64": "Nintendo - Nintendo 64", "gb": "Nintendo - Game Boy", "gbc": "Nintendo - Game Boy Color", "gba": "Nintendo - Game Boy Advance", "nds": "Nintendo - Nintendo DS",
      "3ds": "Nintendo - Nintendo 3DS", "gc": "Nintendo - GameCube", "wii": "Nintendo - Wii", "wiiu": "Nintendo - Wii U", "ps1": "Sony - PlayStation", "ps2": "Sony - PlayStation 2", "psp": "Sony - PlayStation Portable", "ms": "Sega - Master System - Mark III", "md": "Sega - Mega Drive - Genesis", "dc": "Sega - Dreamcast", "arcade": "FBNeo - Arcade Games"}
B = sorted(glob.glob(j(T, "android-sdk", "ndk", "*", "toolchains", "llvm", "prebuilt", "*", "bin")))
if not B: sys.exit("FEHLER: Android NDK fehlt")
X = ".exe" if os.name == "nt" else ""; info = {}
for abi, target in (("arm64-v8a", "aarch64-linux-android29"), ("x86_64", "x86_64-linux-android29")):
    out = j(O, "jni", abi); os.makedirs(out, exist_ok=True)
    subprocess.run([j(B[-1], "clang++" + X), "--target=" + target, "-std=c++17", "-O2", "-Wall", "-Wextra", "-Werror", "-Wno-missing-field-initializers", "-shared", "-fPIC", "-fvisibility=hidden", "-fstack-protector-strong", "-static-libstdc++", "-s", "-Wl,-z,relro,-z,now", "-Wl,-z,max-page-size=16384",
        "-o", j(out, "libretrodmc.so"), j(R, "Source", "RetroDMC", "src", "main", "jni", "retro.cpp"), "-landroid", "-lEGL", "-lGLESv3", "-lvulkan", "-laaudio", "-llog", "-ldl"], check=True)
    want = {"libretrodmc.so"}
    for c in CORES:
        n = f"libcore_{c}.so"; want.add(n)
        with zipfile.ZipFile(j(D, "cores", abi, c + ".zip")) as z: d = z.read(z.namelist()[0])
        p = j(out, n)
        if not os.path.exists(p) or open(p, "rb").read() != d: open(p, "wb").write(d)
        if abi == "arm64-v8a":
            i = dict(re.findall(r'^(\w+)\s*=\s*"?(.*?)"?\s*$', open(j(D, "info", c + ".info"), encoding="utf8").read(), re.M)); info[c] = {"name": i.get("corename", c), "license": i.get("license", "?"), "authors": i.get("authors", "").split("|")[0], "sha256": hashlib.sha256(d).hexdigest()}
    for f in os.listdir(out):
        if f not in want: os.remove(j(out, f))
A = j(O, "assets"); shutil.rmtree(A, ignore_errors=True); os.makedirs(j(A, "meta")); os.makedirs(j(A, "sys"))
json.dump(info, open(j(A, "cores.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1); shutil.copyfile(j(A, "cores.json"), j(O, "cores.json"))
c = lambda s: str(s if s is not None else "").replace("\t", " ").replace("\n", " ").strip()
for k, n in DB.items():
    rows = set()
    for g in rdb(j(D, "rdb", n.replace(" ", "_") + ".rdb")):
        if not g.get("name"): continue
        if k == "nes" and g["name"].startswith("["): continue
        rom = g.get("rom_name", "") if k == "arcade" else ""
        rows.add("\t".join([(g.get("crc") or b"").hex(), c(g["name"]), c(g.get("releaseyear")), c(g.get("developer")), c(g.get("publisher")), c(g.get("genre")), c(g.get("users")), c(rom).lower()]))
    b = io.BytesIO()
    with gzip.GzipFile(fileobj=b, mode="wb", compresslevel=9, mtime=0) as z: z.write("\n".join(sorted(rows, key=lambda r: r.split("\t")[1])).encode())
    open(j(A, "meta", k + ".bin"), "wb").write(b.getvalue()); print(k, len(rows), len(b.getvalue()) // 1024, "KB")
def pack(src, dst, keep):
    with zipfile.ZipFile(j(D, "sys", src)) as i, zipfile.ZipFile(j(A, "sys", dst), "w", zipfile.ZIP_DEFLATED, compresslevel=9) as o:
        for e in i.infolist():
            if not e.is_dir() and keep(e.filename): x = zipfile.ZipInfo(e.filename, (2026, 1, 1, 0, 0, 0)); x.compress_type = zipfile.ZIP_DEFLATED; o.writestr(x, i.read(e))
pack("PPSSPP.zip", "ppsspp.zip", lambda n: True); pack("Dolphin.zip", "dolphin.zip", lambda n: "/Themes/" not in n and "/wiitdb-" not in n and "/GraphicMods/" not in n)
print("Kerne:", sum(os.path.getsize(j(O, "jni", "arm64-v8a", f)) for f in os.listdir(j(O, "jni", "arm64-v8a"))) // 2**20, "MB, Beigaben:", sum(os.path.getsize(j(b, f)) for b, _, fs in os.walk(A) for f in fs) // 2**20, "MB")
