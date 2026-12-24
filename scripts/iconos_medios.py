#!/usr/bin/env python3
"""Busca el icono de cada medio del catálogo como lo hace la app (OutletSites y OutletIconFetcher) y
dice cuál sale y de qué tamaño. Solo para CI o un equipo con red abierta. Uso: python3 scripts/iconos_medios.py"""
import collections, io, itertools, json, re, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urljoin, urlparse

from PIL import Image

SRC = Path(__file__).resolve().parent.parent / "app/src/main/java/dev/cpsaul/noticias/data/remote"
UA = "PulsoNewsReader/1.0 (+https://github.com/cpsaul-dev/lector-noticias)"
GOOD = 64

def get(url, limit):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=12) as r:
        return r.read(limit)

def key(host):
    return re.sub(r"^www\.", "", host or "")

def site_of(feed_url):
    text = get(feed_url, 2_000_000).decode("utf-8", "replace")
    head, *items = re.split(r"<(?:item|entry)[\s>]", text)
    found = []
    for it in items:
        m = re.search(r"<link>\s*(?:<!\[CDATA\[)?\s*(http[^<\]\s]+)", it) or re.search(r'<link[^>]*href="(http[^"]+)"', it)
        if m: found.append(urlparse(m.group(1)).hostname)
    if found:
        top, n = collections.Counter(map(key, found)).most_common(1)[0]
        if n >= 0.6 * len(found):
            return "https://%s/" % next(h for h in found if key(h) == top)
    m = re.search(r"<link>\s*(http[^<\s]+)", head) or re.search(r'<link[^>]*rel="alternate"[^>]*href="(http[^"]+)"', head)
    return "https://%s/" % urlparse(m.group(1)).hostname if m else None

class Links(HTMLParser):
    def __init__(self, base):
        super().__init__(); self.base = base; self.touch, self.large, self.small = [], [], []
    def handle_starttag(self, tag, attrs):
        a = {k: v or "" for k, v in attrs}
        if tag != "link" or not a.get("href"): return
        rel = a.get("rel", "").lower().split()
        if "svg" in a.get("type", "") or a["href"].split("?")[0].endswith(".svg") or a["href"].startswith("data:"): return
        size = max([int(n) for n in re.findall(r"(\d+)x\d+", a.get("sizes", ""), re.I)] or [0])
        url = urljoin(self.base, a["href"])
        if any(r.startswith("apple-touch-icon") for r in rel): self.touch.append((size or 180, url))
        elif "icon" in rel: (self.large if size >= GOOD else self.small).append((size, url))

def check(entry):
    name, feed = entry
    try:
        site = site_of(feed)
        if not site: return f"SIN WEB | {name} | {feed}"
        links = Links(site)
        html = ""
        try:
            html = get(site, 384 * 1024).decode("utf-8", "replace")
            links.feed(html)
        except urllib.error.HTTPError as e: html = f"HTTP {e.code}"
        best = lambda l: [u for _, u in sorted(l, key=lambda x: -x[0])][:2]
        urls = best(links.touch) + best(links.large) + [site + "apple-touch-icon.png"] + best(links.small) + [site + "favicon.ico"]
        side, chosen = 0, None
        def manifest():
            m = re.search(r'<link[^>]*rel="manifest"[^>]*href="([^"]+)"', html)
            if not m: return
            base = urljoin(site, m.group(1))
            try: icons = json.loads(get(base, 64 * 1024)).get("icons", [])
            except Exception as e: print("manifiesto", base, e); return
            icons = [i for i in icons if "svg" not in i.get("type", "") + i["src"] and i.get("purpose") != "monochrome"]
            icons.sort(key=lambda i: -int(re.match(r"\d*", i.get("sizes", "")).group() or 0))
            yield from (urljoin(base, i["src"]) for i in icons[:2])
        for u in itertools.chain(dict.fromkeys(urls), manifest()):
            try: w, h = Image.open(io.BytesIO(get(u, 1024 * 1024))).size
            except Exception: continue
            if min(w, h) >= 32 and max(w, h) <= min(w, h) * 1.3 and min(w, h) > side: side, chosen = min(w, h), u
            if side >= GOOD: break
        # Lo que declara la página, para entender por qué falta un icono bueno.
        why = "" if side >= GOOD else " | declara: " + " ".join(
            re.findall(r"<(?:link|meta)[^>]*(?:icon|manifest|TileImage)[^>]*>", html)[:8] or [repr(html[:300])])
        return f"{'OK   ' if side >= GOOD else 'BAJO ' if side else 'LETRA'} {side:4d} px | {name} | {site} | {chosen}{why}"
    except Exception as e:
        return f"FALLA {type(e).__name__}: {e} | {name} | {feed}"

if __name__ == "__main__":
    feeds = {}
    for f in ["FeedCatalog.kt", "FeedPacks.kt", "AustriaFeedPolicy.kt"]:
        for m in re.finditer(r'CuratedFeedSource\(\s*"([^"]+)",\s*"([^"]+)"', (SRC / f).read_text()):
            feeds.setdefault(m.group(2), m.group(1))
    with ThreadPoolExecutor(8) as pool:
        for line in pool.map(check, [(n, u) for u, n in feeds.items()]): print(line, flush=True)
