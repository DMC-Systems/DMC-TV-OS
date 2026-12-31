"""Uebersetzt den Touch-Dienst des DMC GameMapper: arm64 fuer die Switch, x86_64 fuer den Emulator.
Ergebnis: Build/TouchService/<abi>/dmc_touchd   Aufruf: python Scripts/build_touch_service.py [Werkzeugordner]"""
import glob, os, subprocess, sys
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); T = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Tools"))
B = sorted(glob.glob(os.path.join(T, "android-sdk", "ndk", "*", "toolchains", "llvm", "prebuilt", "*", "bin")))
if not B: sys.exit("FEHLER: Android NDK fehlt (sdkmanager \"ndk;28.2.13676358\")")
for abi, target in (("arm64-v8a", "aarch64-linux-android29"), ("x86_64", "x86_64-linux-android29")):
    out = os.path.join(R, "Build", "TouchService", abi, "dmc_touchd"); os.makedirs(os.path.dirname(out), exist_ok=True)
    subprocess.run([os.path.join(B[-1], "clang" + (".exe" if os.name == "nt" else "")), "--target=" + target, "-O2", "-Wall", "-Wextra", "-Werror", "-fPIE", "-pie", "-s", "-fstack-protector-strong", "-D_FORTIFY_SOURCE=2",
        "-Wl,-z,relro,-z,now", "-Wl,-z,max-page-size=16384", "-o", out, os.path.join(R, "Source", "TouchService", "dmc_touchd.c")], check=True)
    print(abi, os.path.getsize(out), "Bytes")
