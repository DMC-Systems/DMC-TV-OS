"""Laedt Emulator-Kerne, Datenbanken und Hilfsdateien fuer RetroDMC nach Downloads/retro. Mit --pruefen werden nur die Adressen getestet."""
import concurrent.futures as cf, os, sys, urllib.parse, urllib.request
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); O = os.path.join(R, "Downloads", "retro"); check = "--pruefen" in sys.argv
CORES = "fceumm snes9x mupen64plus_next_gles3 gambatte mgba melondsds citra dolphin pcsx_rearmed play ppsspp genesis_plus_gx flycast fbneo cemu".split()
RDB = ["Nintendo - Nintendo Entertainment System", "Nintendo - Super Nintendo Entertainment System", "Nintendo - Nintendo 64", "Nintendo - Game Boy", "Nintendo - Game Boy Color", "Nintendo - Game Boy Advance", "Nintendo - Nintendo DS", "Nintendo - Nintendo 3DS", "Nintendo - GameCube", "Nintendo - Wii", "Nintendo - Wii U", "Sony - PlayStation", "Sony - PlayStation 2", "Sony - PlayStation Portable", "Sega - Master System - Mark III", "Sega - Mega Drive - Genesis", "Sega - Dreamcast", "FBNeo - Arcade Games"]
L = {f"cores/{a}/{c}.zip": f"https://buildbot.libretro.com/nightly/android/latest/{a}/{c}_libretro_android.so.zip" for a in ("arm64-v8a", "x86_64") for c in CORES}
L |= {f"info/{c}.info": f"https://raw.githubusercontent.com/libretro/libretro-core-info/master/{c}_libretro.info" for c in CORES}
L |= {f"rdb/{n.replace(' ', '_')}.rdb": "https://raw.githubusercontent.com/libretro/libretro-database/master/rdb/" + urllib.parse.quote(n) + ".rdb" for n in RDB}
L |= {f"sys/{n}.zip": f"https://buildbot.libretro.com/assets/system/{n}.zip" for n in ("PPSSPP", "Dolphin")}
def get(x):
    p = os.path.join(O, *x[0].split("/"))
    if not check and os.path.exists(p): return None
    try:
        with urllib.request.urlopen(urllib.request.Request(x[1], headers={"User-Agent": "RetroDMC-Build/1.0"}, method="HEAD" if check else "GET"), timeout=60) as r:
            if check: return None
            d = r.read()
        os.makedirs(os.path.dirname(p), exist_ok=True); open(p + ".teil", "wb").write(d); os.replace(p + ".teil", p)
    except Exception as e: return f"FEHLER: {x[0]}: {e}"
with cf.ThreadPoolExecutor(6) as q: bad = [e for e in q.map(get, L.items()) if e]
print("\n".join(bad) or f"{len(L)} Dateien in Ordnung"); sys.exit(bool(bad))
