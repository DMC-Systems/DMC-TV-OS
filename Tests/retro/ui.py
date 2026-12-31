"""Bedient RetroDMC im Emulator mit einem virtuellen Switch-Controller und legt Bildschirmfotos ab.
Aufruf: python Tests/retro/ui.py Ordner "schritt schritt ..."   Schritte: A B X Y L R + - u d l r (Kreuz), wN (N Sekunden warten), #name (Foto), menu (L+R+Minus), 3xd wiederholt"""
import os, re, subprocess, sys, time
sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
from vpad import Pad
from PIL import Image, ImageDraw
import io
ADB = os.path.join(os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), "Tools")), "android-sdk", "platform-tools", "adb.exe")
K = {"A": "E", "B": "S", "X": "N", "Y": "W", "L": "L1", "R": "R1", "+": "START", "-": "SELECT", "ZL": "L2", "ZR": "R2", "R3": "R3", "L3": "L3"}; D = dict(u="up", d="down", l="left", r="right")
def main(out, steps, kind="switch"):
    os.makedirs(out, exist_ok=True); p = Pad(ADB, kind); pics = []
    try:
        for s in steps.split():
            m = re.match(r"(\d+)x(.+)", s); n, s = (int(m[1]), m[2]) if m else (1, s)
            for _ in range(n):
                if s in K: p.tap(K[s])
                elif s in D: p.dpad(D[s])
                elif s == "menu": p.down("L1", "R1"); time.sleep(.05); p.tap("SELECT"); p.up("L1", "R1"); time.sleep(.4)
                elif s[0] == "w": time.sleep(float(s[1:]))
                elif s[0] == "#":
                    b = subprocess.run([ADB, "-e", "exec-out", "screencap", "-p"], capture_output=True).stdout; i = Image.open(io.BytesIO(b)).convert("RGB"); i.save(os.path.join(out, s[1:] + ".png")); pics.append((s[1:], i))
                else: raise SystemExit("unbekannt: " + s)
    finally: p.close()
    if pics:
        c = 2 if len(pics) > 1 else 1; w = 760; h = 428; o = Image.new("RGB", (c * w, (len(pics) + c - 1) // c * h))
        for i, (n, x) in enumerate(pics): x = x.resize((w - 6, h - 4)); ImageDraw.Draw(x).text((4, 4), n, fill="red"); o.paste(x, (i % c * w, i // c * h))
        o.save(os.path.join(out, "_all.jpg"), quality=88)
if __name__ == "__main__": main(*sys.argv[1:])
