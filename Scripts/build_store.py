"""Erzeugt den Katalog des Homebrew Stores (Source/RetroDMC/src/main/assets/store.json).
Quelle: Homebrew Hub (gbdev). Aufgenommen werden nur Eintraege mit einer Lizenz, die das Weitergeben ausdruecklich erlaubt.
Jede Datei wird einmal geladen und mit SHA-256 festgeschrieben. Aufruf: python Scripts/build_store.py"""
import concurrent.futures as cf, hashlib, json, os, re, urllib.parse, urllib.request
R = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); API = "https://hh3.gbdev.io"
OPEN = re.compile(r"^(MIT|GPL-[23]\.0(-only|-or-later)?|Zlib|MPL-2\.0|Unlicense|0BSD|Apache-2\.0|WTFPL-2\.0|FSFAP|CC0.*|CC-BY(-NC)?(-SA|-ND)?[- ]?[34]\.0|CC-BY-NC-SA)( /.*)?$", re.I)
SYS = {"GB": "gb", "GBC": "gbc", "GBA": "gba", "NES": "nes"}; EXT = {"gb": ("gb",), "gbc": ("gbc", "gb"), "gba": ("gba",), "nes": ("nes",)}
# Offene Quelltexte, aber fremde Marken, Figuren oder Spiele als Vorlage: bewusst nicht aufgenommen.
SKIP = set(open(os.path.join(R, "Scripts", "store_skip.txt"), encoding="utf8").read().split())
def get(u):
    with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "RetroDMC-Build/1.0"}), timeout=30) as r: return r.read()
def page(i): return json.loads(get(f"{API}/api/search?page={i}"))
first = page(1)
with cf.ThreadPoolExecutor(8) as x: raw = first["entries"] + [e for p in x.map(page, range(2, first["page_total"] + 1)) for e in p["entries"]]
def lic(e): return next((l for l in (e.get("gameLicense"), e.get("license")) if l), "")
def entry(e):
    s = SYS.get(e.get("platform")); l = lic(e); a = e.get("assetLicense") or e.get("assetsLicense") or ""
    if not s or not OPEN.match(l.strip()) or a and not OPEN.match(a.strip()) or e.get("typetag") not in ("game", "demo") or e.get("nsfw") or e["slug"] in SKIP: return None
    if e.get("tags") and "Homebrew Hack" in e["tags"]: return None
    f = [f for f in e.get("files", []) if f.get("filename", "").rsplit(".", 1)[-1].lower() in EXT[s]]
    f = next((x for x in f if x.get("default")), f[0] if f else None)
    if not f: return None
    if f["filename"].lower().endswith(".gb"): s = "gb"
    base = f"{API}/static/{e['basepath']}/entries/{e['slug']}/"; u = base + urllib.parse.quote(f["filename"])
    try: d = get(u)
    except Exception as x: print("  nicht ladbar:", e["slug"], x); return None
    dev = e.get("developer"); dev = dev if isinstance(dev, str) else ", ".join(x.get("name", "") for x in (dev if isinstance(dev, list) else [dev or {}]))
    y = re.search(r"(19|20)\d\d", str(e.get("date") or "")); shots = [base + urllib.parse.quote(x) for x in e.get("screenshots", []) if x.rsplit(".", 1)[-1].lower() in ("png", "jpg", "jpeg", "bmp", "gif", "webp")][:3]
    name = re.sub(r'[\\/:*?"<>|]', "", e["title"]).strip() + "." + f["filename"].rsplit(".", 1)[-1].lower()
    return {"id": e["slug"], "title": e["title"].strip(), "dev": dev, "sys": s, "tags": [t for t in e.get("tags") or [] if t not in ("Open Source", "Source Included")] + (["Demo"] if e["typetag"] == "demo" else []), "desc": re.sub(r"\s*\n\s*", "\n", re.sub(r"[*_`#]|\[|\]\([^)]*\)", "", (e.get("description") or ""))).strip()[:900], "license": l.strip(), "repo": e.get("repository") or "", "url": u, "file": name, "shots": shots, "sha": hashlib.sha256(d).hexdigest(), "size": len(d), "year": y[0] if y else ""}
with cf.ThreadPoolExecutor(8) as x: o = sorted(filter(None, x.map(entry, raw)), key=lambda e: e["title"].lower())
seen = set(); o = [e for e in o if e["sha"] not in seen and not seen.add(e["sha"])]
json.dump(o, open(os.path.join(R, "Source", "RetroDMC", "src", "main", "assets", "store.json"), "w", encoding="utf8", newline="\n"), ensure_ascii=False, indent=1)
print(len(o), "Spiele"); [print(e["sys"], "|", e["id"], "|", e["title"], "|", e["license"], "|", e["dev"]) for e in o]
