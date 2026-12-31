"""Macht die Fernbedienung des Emulators im WLAN erreichbar (Port 8090). Nur private Adressen, nur Port 8080 des Emulators."""
import asyncio, ipaddress, os, socket, subprocess, sys
ADB, PORT, LOCAL = sys.argv[1], 8090, 18080

def lan():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.connect(("192.0.2.1", 9)); return s.getsockname()[0]  # sendet nichts

async def pipe(r, w):
    try:
        while d := await r.read(65536): w.write(d); await w.drain()
    except (OSError, asyncio.IncompleteReadError): pass
    finally: w.close()

async def client(r, w):
    a = ipaddress.ip_address(w.get_extra_info("peername")[0])
    if not (a.is_private or a.is_loopback): return w.close()
    try: r2, w2 = await asyncio.open_connection("127.0.0.1", LOCAL)
    except OSError: return w.close()
    for x in (w, w2): x.get_extra_info("socket").setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    await asyncio.gather(pipe(r, w2), pipe(r2, w))

async def forward(ip):
    while True:  # nach einem Neustart des Emulators erneut einrichten; der QR-Code im Emulator zeigt dann diese Adresse
        for c in (["forward", f"tcp:{LOCAL}", "tcp:8080"], ["shell", f"settings put global dmc_test_url http://{ip}:{PORT}"]):
            await asyncio.to_thread(subprocess.run, [ADB, "-e", *c], capture_output=True)
        await asyncio.sleep(10)

async def main():
    ip = lan(); s = await asyncio.start_server(client, ip, PORT)
    print(f"TESTUMGEBUNG (Emulator): http://{ip}:{PORT}/\nAndroid-App:             http://{ip}:{PORT}/DMC-Remote.apk", flush=True)
    async with s: await asyncio.gather(s.serve_forever(), forward(ip))
try: asyncio.run(main())
except KeyboardInterrupt: pass
