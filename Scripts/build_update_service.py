"""Baut den Dienst fuer Updates ueber WLAN: dmc_updated (C, arm64 und x86_64) und dmc_update.jar (Java).
Legt beim ersten Mal den Update-Schluessel an. Ergebnis: Build/UpdateService   Aufruf: python Scripts/build_update_service.py [Werkzeugordner]"""
import base64, glob, os, shutil, subprocess, sys, tempfile
from cryptography.hazmat.primitives import serialization as S
from cryptography.hazmat.primitives.asymmetric import ec
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); T = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("DMC_TOOLS", os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Tools"))
O = os.path.join(R, "Build", "UpdateService"); Q = os.path.join(R, "Source", "UpdateService"); K = os.path.join(R, "System", "Configuration", "dmc-update.key"); X = ".exe" if os.name == "nt" else ""
os.makedirs(O, exist_ok=True)
if not os.path.exists(K):
    pem = ec.generate_private_key(ec.SECP256R1()).private_bytes(S.Encoding.PEM, S.PrivateFormat.PKCS8, S.NoEncryption())
    open(K, "xb").write(pem); print("Neuer Update-Schluessel:", K)
pub = S.load_pem_private_key(open(K, "rb").read(), None).public_key().public_bytes(S.Encoding.DER, S.PublicFormat.SubjectPublicKeyInfo)
open(os.path.join(O, "update_key.pub"), "wb").write(base64.b64encode(pub) + b"\n")

B = sorted(glob.glob(os.path.join(T, "android-sdk", "ndk", "*", "toolchains", "llvm", "prebuilt", "*", "bin")))
if not B: sys.exit("FEHLER: Android NDK fehlt")
for abi, target in (("arm64-v8a", "aarch64-linux-android29"), ("x86_64", "x86_64-linux-android29")):
    out = os.path.join(O, abi, "dmc_updated"); os.makedirs(os.path.dirname(out), exist_ok=True)
    subprocess.run([os.path.join(B[-1], "clang" + X), "--target=" + target, "-O2", "-Wall", "-Wextra", "-Werror", "-fPIE", "-pie", "-s", "-fstack-protector-strong", "-D_FORTIFY_SOURCE=2",
        "-Wl,-z,relro,-z,now", "-Wl,-z,max-page-size=16384", "-o", out, os.path.join(Q, "dmc_updated.c")], check=True)

J = os.path.join(T, "jdk17", "bin"); SDK = os.path.join(T, "android-sdk"); A = os.path.join(SDK, "platforms", "android-35", "android.jar"); D8 = os.path.join(sorted(glob.glob(os.path.join(SDK, "build-tools", "*")))[-1], "lib", "d8.jar")
with tempfile.TemporaryDirectory() as t:
    subprocess.run([os.path.join(J, "javac" + X), "-Xlint:-options", "-source", "11", "-target", "11", "-encoding", "UTF-8", "-cp", A, "-d", t, os.path.join(Q, "DmcUpdate.java")], check=True)
    jar = os.path.join(t, "dmc_update.jar")
    subprocess.run([os.path.join(J, "java" + X), "-cp", D8, "com.android.tools.r8.D8", "--release", "--min-api", "29", "--lib", A, "--output", jar, *glob.glob(os.path.join(t, "**", "*.class"), recursive=True)], check=True)
    shutil.copyfile(jar, os.path.join(O, "dmc_update.jar"))
for b, _, fs in os.walk(O):
    for f in fs: print(os.path.relpath(os.path.join(b, f), O), os.path.getsize(os.path.join(b, f)), "Bytes")
