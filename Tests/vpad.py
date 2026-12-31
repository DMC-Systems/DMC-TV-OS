"""Virtuelle Controller fuer den Emulator (Linux uinput ueber den Android-Befehl "uinput")."""
import json, subprocess, time
B = dict(S=304, E=305, N=307, W=308, L1=310, R1=311, L2=312, R2=313, SELECT=314, START=315, HOME=316, L3=317, R3=318)
KINDS = {  # name, vendor, product, bus, Achsen: (code, min, max)
    "switch": ("Nintendo Switch Virtual Pro Controller", 0x057e, 0x2008, "bluetooth", {0: (-32767, 32767), 1: (-32767, 32767), 3: (-32767, 32767), 4: (-32767, 32767), 2: (0, 255), 5: (0, 255), 16: (-1, 1), 17: (-1, 1)}),
    "ps5": ("DualSense Wireless Controller", 0x054c, 0x0ce6, "bluetooth", {0: (0, 255), 1: (0, 255), 2: (0, 255), 3: (0, 255), 4: (0, 255), 5: (0, 255), 16: (-1, 1), 17: (-1, 1)}),
    "xbox": ("Xbox Wireless Controller", 0x045e, 0x02fd, "bluetooth", {0: (0, 65535), 1: (0, 65535), 2: (0, 1023), 3: (0, 65535), 4: (0, 65535), 5: (0, 1023), 16: (-1, 1), 17: (-1, 1)}),
    "usb": ("USB Gamepad", 0x1234, 0x5678, "usb", {0: (0, 255), 1: (0, 255), 2: (0, 255), 5: (0, 255), 16: (-1, 1), 17: (-1, 1)}),
}
class Pad:
    def __init__(self, adb, kind="switch", ident=1):
        self.id = ident; self.name, vid, pid, bus, self.ax = KINDS[kind]; self.keys = set()
        self.p = subprocess.Popen([adb, "-e", "shell", "uinput -"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self._w(command="register", name=self.name, vid=vid, pid=pid, bus=bus, configuration=[
            {"type": 100, "data": [1, 3]}, {"type": 101, "data": list(B.values())}, {"type": 103, "data": list(self.ax)}],
            abs_info=[{"code": c, "info": {"value": self._mid(c), "minimum": a, "maximum": b, "fuzz": 0, "flat": 0, "resolution": 0}} for c, (a, b) in self.ax.items()])
        time.sleep(1.5)
    def _mid(self, c): a, b = self.ax[c]; return 0 if a < 0 or b in (1023,) or (c in (2, 5) and self.ax[c] == (0, 255) and 4 in self.ax and self.ax[4][0] < 0) else (a + b + 1) // 2
    def _w(self, **o): self.p.stdin.write((json.dumps({"id": self.id, **o}) + "\n").encode()); self.p.stdin.flush()
    def send(self, *ev): self._w(command="inject", events=[*ev, 0, 0, 0])
    def down(self, *k): self.send(*sum(([1, B[x], 1] for x in k), []))
    def up(self, *k): self.send(*sum(([1, B[x], 0] for x in k), []))
    def tap(self, k, hold=.07, gap=.1): self.down(k); time.sleep(hold); self.up(k); time.sleep(gap)
    def triple(self, k): [self.tap(k) for _ in range(3)]; time.sleep(.5)
    def axis(self, **v):
        """x, y, rx, ry von -1 bis 1, l2 und r2 von 0 bis 1, hx und hy -1, 0, 1 (Belegung "switch")."""
        c = dict(x=0, y=1, rx=3, ry=4, l2=2, r2=5, hx=16, hy=17); e = []
        for k, f in v.items():
            a, b = self.ax[c[k]]; e += [3, c[k], int(f) if k in ("hx", "hy") else int(a + (b - a) * (f if k in ("l2", "r2") else (f + 1) / 2))]
        self.send(*e)
    def dpad(self, d, hold=.06, gap=.09):
        k, s = dict(left=("hx", -1), right=("hx", 1), up=("hy", -1), down=("hy", 1))[d]; self.axis(**{k: s}); time.sleep(hold); self.axis(**{k: 0}); time.sleep(gap)
    def close(self): self.p.stdin.close(); self.p.wait(10); time.sleep(.6)
class Mouse(Pad):
    """Nachgestellte Maus des Joy-Con-Dienstes von LineageOS (rechter Stick bewegt, ZR klickt)."""
    def __init__(self, adb, name="Joycond Virtual Mouse"):
        self.id = 1; self.p = subprocess.Popen([adb, "-e", "shell", "uinput -"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        self._w(command="register", name=name, vid=0x057e, pid=0x2010, bus="bluetooth", configuration=[{"type": 100, "data": [1, 2]}, {"type": 101, "data": [272]}, {"type": 102, "data": [0, 1]}]); time.sleep(1.5)
    def move(self, x, y): self.send(2, 0, x, 2, 1, y)
    def click(self, hold=.08): self.send(1, 272, 1); time.sleep(hold); self.send(1, 272, 0)
