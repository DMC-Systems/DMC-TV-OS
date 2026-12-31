"""Baut Build/Release/DMC-TV-OS-Addon-1.4.zip (Installation ueber die LineageOS-Recovery).
Aufruf: python build_addon.py <MindTheGapps-ZIP oder toybox> [--retro]
Der Dienst fuer WLAN-Updates ist absichtlich nicht dabei: Er vertraut dem Schluessel dessen, der das Paket gebaut hat."""
import hashlib, os, sys, zipfile
H = os.path.dirname(os.path.abspath(__file__)); R = os.path.dirname(os.path.dirname(H))
retro = "--retro" in sys.argv; src = next((a for a in sys.argv[1:] if a != "--retro"), None) or sys.exit(__doc__)
out = os.path.join(R, "Build", "Release", "DMC-TV-OS-Addon-1.4.zip")
rd = lambda *p: open(os.path.join(*p), "rb").read()
sh = lambda *p: rd(*p).replace(b"\r\n", b"\n")
toybox = zipfile.ZipFile(src).read("toybox") if zipfile.is_zipfile(src) else rd(src)
files = {
    "product/priv-app/DMCLauncher/DMCLauncher.apk": rd(R, "Build/APK/DMC-TV-Launcher.apk"),
    "product/app/DMCStream/DMCStream.apk": rd(R, "Build/APK/DMC-Stream.apk"),
    "product/media/bootanimation.zip": rd(R, "Source/BootAnimation/bootanimation.zip"),
    "product/etc/permissions/privapp-permissions-dmc.xml": sh(H, "addon/product/etc/permissions/privapp-permissions-dmc.xml"),
    # Touch-Dienst des GameMapper: Programm, Startdatei fuer Android-init, Geraetebeschreibung
    "product/bin/dmc_touchd": rd(R, "Build/TouchService/arm64-v8a/dmc_touchd"),
    "product/etc/init/dmc_gamemapper.rc": sh(H, "addon/product/etc/init/dmc_gamemapper.rc"),
    "product/usr/idc/DMC_GameMapper_Touch.idc": sh(H, "addon/product/usr/idc/DMC_GameMapper_Touch.idc"),
}
if retro:  # Port 445 fuer die Netzwerkfreigabe von RetroDMC
    files["product/etc/init/dmc_retro.rc"] = sh(H, "addon/product/etc/init/dmc_retro.rc"); files["product/etc/dmc/retro_smb.sh"] = sh(H, "addon/product/etc/dmc/retro_smb.sh")
line = lambda n, d: f"{hashlib.sha256(d).hexdigest()}  {n}\n"
extra = {"product.sha256": "".join(line(n[len("product/"):], d) for n, d in files.items()).encode(), "toybox": toybox}
if retro: extra["retro/RetroDMC.apk"] = rd(R, "Build/APK/RetroDMC.apk")
extra["files.sha256"] = "".join(line(n, d) for n, d in {**files, **extra}.items()).encode()
meta = {n: sh(H, "addon", n) for n in ("META-INF/com/google/android/update-binary", "META-INF/com/google/android/updater-script")}
os.makedirs(os.path.dirname(out), exist_ok=True)
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for n, d in {**meta, **files, **extra}.items():
        i = zipfile.ZipInfo(n, (2026, 12, 24, 0, 0, 0)); i.external_attr = 0o100755 << 16 if n == "toybox" or n.endswith("update-binary") else 0o100644 << 16
        i.compress_type = zipfile.ZIP_DEFLATED; z.writestr(i, d)
print(out, os.path.getsize(out))
