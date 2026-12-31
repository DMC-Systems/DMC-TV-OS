"""Liest die Spieledatenbanken (.rdb) des libretro-Projekts."""
def rdb(p):
    b = open(p, "rb").read(); assert b[:7] == b"RARCHDB"; end = int.from_bytes(b[8:16], "big"); i = 16
    def n(k):
        nonlocal i
        v = int.from_bytes(b[i:i + k], "big"); i += k; return v
    def raw(k):
        nonlocal i
        v = b[i:i + k]; i += k; return v
    def val():
        t = n(1)
        if t < 0x80: return t
        if t < 0x90: return {val(): val() for _ in range(t & 15)}
        if t < 0xa0: return [val() for _ in range(t & 15)]
        if t < 0xc0: return raw(t & 31).decode("utf8", "replace")
        if t == 0xc0: return None
        if t in (0xc2, 0xc3): return t == 0xc3
        if t in (0xc4, 0xc5, 0xc6): return raw(n(1 << (t - 0xc4)))
        if 0xcc <= t <= 0xcf: return n(1 << (t - 0xcc))
        if 0xd0 <= t <= 0xd3: return int.from_bytes(raw(1 << (t - 0xd0)), "big", signed=True)
        if t in (0xd9, 0xda, 0xdb): return raw(n(1 << (t - 0xd9))).decode("utf8", "replace")
        if t == 0xdc: return [val() for _ in range(n(2))]
        if t == 0xde: return {val(): val() for _ in range(n(2))}
        if t == 0xdf: return {val(): val() for _ in range(n(4))}
        raise ValueError(hex(t))
    while i < end:
        v = val()
        if v is None: break
        yield v
