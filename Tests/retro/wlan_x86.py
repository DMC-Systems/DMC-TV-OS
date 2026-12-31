"""Update-Test im Emulator: wie Scripts/wlan_update.py, nur mit der x86_64-Fassung von RetroDMC. Nie gegen die Switch."""
import os, shutil, sys
R = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))); sys.path.insert(0, os.path.join(R, "Scripts"))
import wlan_update as W
X = sys.argv.pop(1); real = W.rd
W.rd = lambda p: open(X, "rb").read() if p == "Build/APK/RetroDMC.apk" else real(p)
sys.argv += ["--host", "127.0.0.1"]; W.main()
