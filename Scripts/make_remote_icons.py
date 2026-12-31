"""Erzeugt das App-Icon von DMC Remote: weisser Steuerkreis mit vier Richtungsmarken und rotem DMC-Play-Dreieck."""
import os
from PIL import Image, ImageDraw
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BG, WHITE, RED = (10, 10, 12), (255, 255, 255), (229, 9, 20)

def icon(size, scale, corner):
    q = 4; n = size * q; im = Image.new("RGBA", (n, n), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
    if corner is not None: d.rounded_rectangle((0, 0, n - 1, n - 1), n * corner, fill=BG + (255,))
    k = n * scale / 512; c = n / 2; f = lambda x, y: (c + x * k, c + y * k)
    d.ellipse(f(-220, -220) + f(220, 220), fill=WHITE + (255,)); d.ellipse(f(-104, -104) + f(104, 104), fill=BG + (255,))
    for dx, dy in ((0, -1), (0, 1), (-1, 0), (1, 0)):  # Richtungspfeile
        x, y = dx * 162, dy * 162; a = [(x + dx * 24, y + dy * 24)] + [(x - dx * 12 + s * dy * 34, y - dy * 12 + s * dx * 34) for s in (-1, 1)]
        d.polygon([f(*p) for p in a], fill=BG + (255,))
    t = [f(-34, -56), f(62, 0), f(-34, 56)]; w = round(16 * k)
    d.polygon(t, fill=RED + (255,)); d.line(t + [t[0]], fill=RED + (255,), width=w, joint="curve")
    for x, y in t: d.ellipse((x - w / 2, y - w / 2, x + w / 2, y + w / 2), fill=RED + (255,))
    return im.resize((size, size), Image.LANCZOS)

A = os.path.join(R, "Source/Launcher/src/main/assets/remote")
icon(192, .82, .22).save(os.path.join(A, "icon-192.png"), optimize=True); icon(512, .82, .22).save(os.path.join(A, "icon-512.png"), optimize=True)
icon(512, .68, 0).save(os.path.join(A, "icon-maskable.png"), optimize=True); icon(180, .8, 0).convert("RGB").save(os.path.join(A, "apple-touch-icon.png"), optimize=True)
icon(432, .5, None).save(os.path.join(R, "Source/DMCRemote/src/main/res/drawable-nodpi/ic_fg.png"), optimize=True)
icon(512, .82, .22).save(os.path.join(R, "Assets/AppIcons/dmcremote.png"), optimize=True)
