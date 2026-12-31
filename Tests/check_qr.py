"""Gegenprobe der QR-Codes aus dem Unit-Test mit einem fremden Leser (OpenCV). Vorher: gradle :Launcher:testDebugUnitTest"""
import glob, os, sys, cv2, numpy as np
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); bad = 0; fs = glob.glob(os.path.join(R, "Source/Launcher/build/qr/*.txt"))
for f in fs:
    want, *rows = open(f, encoding="utf-8").read().split("\n"); m = np.pad(np.array([[255 * (c == "0") for c in r] for r in rows], np.uint8), 4, constant_values=255)
    got = cv2.QRCodeDetector().detectAndDecode(cv2.resize(m, None, fx=8, fy=8, interpolation=cv2.INTER_NEAREST))[0]; bad += got != want; print("ok " if got == want else "FEHLER", want, got)
sys.exit(bool(bad) or not fs)
