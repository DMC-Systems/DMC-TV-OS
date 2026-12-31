"""Erzeugt alle DMC-Grafiken reproduzierbar: Logo (SVG+PNG), Icons, Banner, Hintergruende, Hekate-BMPs, Kacheln, Bootanimation.
Aufruf: python Scripts/make_assets.py <home.jpg aus DMC Stream 0.7>   (Pfad nur beim ersten Mal noetig)"""
import io, os, shutil, struct, sys, zipfile
from PIL import Image, ImageDraw, ImageFont

R = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
A, S = os.path.join(R, "Assets"), os.path.join(R, "Source")
RED, WHITE, BLACK, BG = (229, 9, 20), (255, 255, 255), (0, 0, 0), (10, 10, 12)
FONT = "C:/Windows/Fonts/seguisb.ttf"


def p(*x):
    f = os.path.join(*x); os.makedirs(os.path.dirname(f), exist_ok=True); return f


def mark(size, body=WHITE, body_a=1.0, play=1.0):
    """Bildmarke: D mit rotem Play-Dreieck. Gleiche Koordinaten wie LogoView.kt (512er Raster)."""
    q = 4; k = size * q / 512; im = Image.new("RGBA", (size * q, size * q), body + (0,)); d = ImageDraw.Draw(im)
    s = lambda *v: [round(a * k) for a in v]
    col = body + (round(255 * body_a),); clear = body + (0,)
    d.rounded_rectangle(s(88, 72, 200, 440), s(24)[0], fill=col); d.rectangle(s(150, 72, 248, 440), fill=col); d.pieslice(s(64, 72, 432, 440), -90, 90, fill=col)
    d.rectangle(s(156, 140, 248, 372), fill=clear); d.pieslice(s(132, 140, 364, 372), -90, 90, fill=clear)
    im = im.resize((size, size), Image.LANCZOS)
    if play > 0:
        t = Image.new("RGBA", (size * q, size * q), RED + (0,)); d = ImageDraw.Draw(t); r = 10 * play
        pts = [(246 + (x - 246) * play, 256 + (y - 256) * play) for x, y in ((208, 198), (310, 256), (208, 314))]
        d.polygon([c * k for pt in pts for c in pt], fill=RED + (255,))
        for i in range(3):
            d.line([c * k for c in pts[i] + pts[(i + 1) % 3]], fill=RED + (255,), width=round(2 * r * k)); x, y = pts[i]
            d.ellipse(s(x - r, y - r, x + r, y + r), fill=RED + (255,))
        im.alpha_composite(t.resize((size, size), Image.LANCZOS))
    return im


def text(im, s, cx, cy, size, fill, spacing=0.0, alpha=1.0, anchor="mm"):
    f = ImageFont.truetype(FONT, size); layer = Image.new("RGBA", im.size, fill + (0,)); d = ImageDraw.Draw(layer)
    w = [d.textlength(c, font=f) + size * spacing for c in s]; x = cx - (sum(w) - size * spacing) / 2 if anchor == "mm" else cx
    for c, a in zip(s, w):
        d.text((x, cy), c, font=f, fill=fill + (round(255 * alpha),), anchor="lm"); x += a
    im.alpha_composite(layer); return x


def bmp32(im, f):
    """32-Bit-BMP im selben Format wie die offiziellen Switchroot-Dateien."""
    im = im.convert("RGBA").transpose(Image.FLIP_TOP_BOTTOM); r, g, b, a = im.split(); data = Image.merge("RGBA", (b, g, r, a)).tobytes()
    with open(f, "wb") as o:
        o.write(b"BM" + struct.pack("<IHHI", 54 + len(data), 0, 0, 54) + struct.pack("<IiiHHIIiiII", 40, im.width, im.height, 1, 32, 0, len(data), 2835, 2835, 0, 0) + data)


def svg(body):
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><path fill="{body}" fill-rule="evenodd" d="M112 72H248A184 184 0 0 1 248 440H112Q88 440 88 416V96Q88 72 112 72ZM156 140V372H248A116 116 0 0 0 248 140Z"/><path fill="#E50914" stroke="#E50914" stroke-width="20" stroke-linejoin="round" d="M208 198L310 256L208 314Z"/></svg>'''


def lockup(label, dark=True):
    im = Image.new("RGBA", (2000, 480), (0, 0, 0, 0)); body = WHITE if dark else (16, 16, 18); im.alpha_composite(mark(480, body), (0, 0))
    a, b = label; x = text(im, a, 470, 236, 210, body, 0.02, anchor="lm"); text(im, b, x + 50, 236, 210, RED if b == "Stream" else body, 0.02, anchor="lm")
    return im.crop(im.getbbox())


def logos():
    for n, c in (("dark", "#FFFFFF"), ("light", "#101012")):
        open(p(A, "Logos", f"dmc_mark_on_{n}.svg"), "w").write(svg(c)); mark(1024, WHITE if n == "dark" else (16, 16, 18)).save(p(A, "Logos", f"dmc_mark_on_{n}.png"))
        lockup(("DMC", "TV OS"), n == "dark").save(p(A, "Logos", f"dmc_tv_os_on_{n}.png")); lockup(("DMC", "Stream"), n == "dark").save(p(A, "Logos", f"dmc_stream_on_{n}.png"))


def android():
    vec = lambda scale, extra="": f'''<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="512" android:viewportHeight="512">
<group android:pivotX="256" android:pivotY="256" android:scaleX="{scale}" android:scaleY="{scale}">
<path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="M112,72H248A184,184 0,0 1,248 440H112Q88,440 88,416V96Q88,72 112,72ZM156,140V372H248A116,116 0,0 0,248 140Z"/>
<path android:fillColor="#E50914" android:strokeColor="#E50914" android:strokeWidth="20" android:strokeLineJoin="round" android:pathData="M208,198L310,256L208,314Z"/></group></vector>'''
    for mod, bg, label in (("Launcher", BG, ("DMC", "TV OS")), ("DMCStream", (36, 8, 11), ("DMC", "Stream"))):
        res = os.path.join(S, mod, "src/main/res")
        open(p(res, "drawable/ic_fg.xml"), "w").write(vec(0.5))
        open(p(res, "values/icon.xml"), "w").write('<resources><color name="ic_icon">#%02X%02X%02X</color></resources>' % bg)
        open(p(res, "mipmap-anydpi-v26/ic_launcher.xml"), "w").write('<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@color/ic_icon"/><foreground android:drawable="@drawable/ic_fg"/></adaptive-icon>')
        im = Image.new("RGBA", (640, 360), bg + (255,)); lk = lockup(label); w = 500; lk = lk.resize((w, lk.height * w // lk.width), Image.LANCZOS); im.alpha_composite(lk, (70, (360 - lk.height) // 2))
        im.convert("RGB").save(p(res, "drawable-nodpi/banner.png"), optimize=True)
        ic = Image.new("RGBA", (512, 512), (0, 0, 0, 0)); ImageDraw.Draw(ic).rounded_rectangle((0, 0, 511, 511), 112, fill=bg + (255,)); ic.alpha_composite(mark(380), (66, 66)); ic.save(p(A, "AppIcons", mod.lower() + ".png"))


def tiles(src):
    if not src: return  # Kacheln liegen fertig im Quellcode
    keep = p(A, "AppIcons", "dmc_stream_home_v07.jpg")
    if src: shutil.copyfile(src, keep)
    art = Image.open(keep).convert("RGB")
    for n, (x, y, e) in {"filme": (108, 296, 336), "serien": (668, 296, 312), "anime": (1212, 298, 330)}.items():
        art.crop((x, y, x + e, y + e)).resize((500, 500), Image.LANCZOS).save(p(S, "DMCStream/src/main/res/drawable-nodpi", f"tile_{n}.jpg"), quality=88)


def scene(w, h, t=1.0):
    """Bild der Startanimation zum Zeitpunkt t (0..1), wie SplashView.kt."""
    ph = lambda a, b: 1 - (1 - min(1, max(0, (t - a) / (b - a)))) ** 3
    im = Image.new("RGBA", (w, h), BLACK + (255,)); u = h / 720; cx, cy = w / 2, h / 2; a = ph(.04, .30); s = round(190 * u * (.9 + .1 * a))
    im.alpha_composite(mark(s, body_a=a, play=ph(.22, .42)), (round(cx - s / 2), round(cy - 55 * u - s / 2)))
    d = ImageDraw.Draw(im); l = ph(.34, .56) * 150 * u
    if l > 2: d.rounded_rectangle((cx - l, cy + 62 * u, cx + l, cy + 65 * u), 2, fill=RED + (255,))
    b = ph(.46, .66)
    if b > 0: text(im, "DMC TV OS", cx, cy + 108 * u, round(44 * u), WHITE, .14, b)
    return im


def loading(w, h, t):
    im = scene(w, h); d = ImageDraw.Draw(im); u = h / 720; cx, cy = w / 2, h / 2; x = -40 + 220 * t
    d.rounded_rectangle((cx - 90 * u, cy + 170 * u, cx + 90 * u, cy + 174 * u), 2, fill=(42, 42, 48, 255))
    lo, hi = max(0, x), min(180, x + 40)
    if hi > lo: d.rounded_rectangle((cx - 90 * u + lo * u, cy + 170 * u, cx - 90 * u + hi * u, cy + 174 * u), 2, fill=RED + (255,))
    return im


def boot():
    out = os.path.join(R, "System/Configuration/hekate"); os.makedirs(out, exist_ok=True)
    ic = Image.new("RGBA", (192, 192), (0, 0, 0, 0)); ic.alpha_composite(mark(192)); bmp32(ic, os.path.join(out, "icon_dmctvos_hue_nobox.bmp")); bmp32(ic, os.path.join(out, "icon_dmctvos.bmp"))
    # Das Switch-Panel ist hochkant eingebaut: Querformat um 90 Grad gegen den Uhrzeigersinn gedreht.
    logo = scene(1280, 720); logo.convert("RGB").save(p(A, "Logos", "bootlogo_1280x720.png")); bmp32(logo.rotate(90, expand=True), os.path.join(out, "bootlogo_dmctvos.bmp"))
    ba = p(S, "BootAnimation", "bootanimation.zip"); W, H = 1280, 720
    # Zeilen: c = Teil vollstaendig abspielen; 1x Einblendung (2 s), dann Ladebalken bis Android bereit ist.
    with zipfile.ZipFile(ba, "w", zipfile.ZIP_STORED) as z:
        z.writestr("desc.txt", f"{W} {H} 30\nc 1 0 part0\np 0 0 part1\n")
        def add(im, name): f = io.BytesIO(); im.convert("RGB").save(f, "PNG", optimize=False, compress_level=9); z.writestr(name, f.getvalue())
        for i in range(48): add(scene(W, H, .68 * i / 47), f"part0/{i:03d}.png")
        for i in range(36): add(loading(W, H, i / 36), f"part1/{i:03d}.png")
    sheet = Image.new("RGB", (1280, 360))
    for i, im in enumerate([scene(W, H, x) for x in (.15, .30, .42, .56, .70)] + [loading(W, H, .5)]): sheet.paste(im.convert("RGB").resize((426, 180)), ((i % 3) * 427, i // 3 * 180))
    sheet.save(p(R, "Tests", "bootanimation_preview.png"))


def wallpapers():
    for n, a, b in (("schwarz", (18, 18, 21), BG), ("dunkelgrau", (37, 37, 43), (16, 16, 18)), ("dunkelrot", (30, 10, 12), BG)):
        g = Image.linear_gradient("L").resize((1920, 1080)); Image.composite(Image.new("RGB", g.size, b), Image.new("RGB", g.size, a), g).save(p(A, "Wallpapers", f"{n}_1920x1080.png"))


logos(); android(); tiles(sys.argv[1] if len(sys.argv) > 1 else None); boot(); wallpapers(); print("Grafiken erstellt")
