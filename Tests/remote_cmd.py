"""Schickt einzelne Befehle an die Fernbedienung (Schluessel aus remote_e2e.py). Aufruf: remote_cmd.py host:port 'key ok' 'move 10 20' 'text Hallo' 'wait 0.5' 'raw {...}'"""
import asyncio, json, os, sys, tempfile, websockets
async def main():
    h = sys.argv[1]; k = open(os.path.join(tempfile.gettempdir(), "dmc_remote_test.token")).read()
    async with websockets.connect(f"ws://{h}/ws", origin=f"http://{h}") as w:
        await w.send(json.dumps({"t": "hello", "token": k, "name": "Test"})); print((await w.recv())[:200])
        for c in sys.argv[2:]:
            t, _, r = c.partition(" "); v = r.split()
            if t == "wait": await asyncio.sleep(float(r)); continue
            o = {"key": lambda: {"k": r}, "move": lambda: {"x": float(v[0]), "y": float(v[1])}, "scroll": lambda: {"x": float(v[0]), "y": float(v[1])}, "end": lambda: {"t": "scroll", "end": True}, "click": lambda: {"b": int(r)},
                 "text": lambda: {"del": 0, "s": r}, "del": lambda: {"t": "text", "del": int(r), "s": ""}, "launch": lambda: {"id": r}, "power": lambda: {"a": r}, "raw": lambda: json.loads(r)}[t]()
            await w.send(json.dumps({"t": t, **o})); await asyncio.sleep(.03)
        await asyncio.sleep(.5)
        while True:
            try: print((await asyncio.wait_for(w.recv(), .2))[:160])
            except asyncio.TimeoutError: break
asyncio.run(main())
