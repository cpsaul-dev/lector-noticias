#!/usr/bin/env python3
"""Compara el orden de cada feed con el orden de los enlaces en la portada web del medio: si las
primeras entradas del feed son las primeras de la portada, el orden del feed es el destacado real.
Solo CI. Uso: python3 scripts/portada_vs_feed.py"""
import re, urllib.request, urllib.parse
import xml.etree.ElementTree as ET

PARES = [
    ("El País", "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada", "https://elpais.com/"),
    ("elDiario.es", "https://www.eldiario.es/rss/", "https://www.eldiario.es/"),
    ("El Mundo", "https://e00-elmundo.uecdn.es/rss/portada.xml", "https://www.elmundo.es/"),
    ("ABC", "https://www.abc.es/rss/2.0/portada/", "https://www.abc.es/"),
    ("RTVE", "https://api2.rtve.es/rss/temas_noticias.xml", "https://www.rtve.es/noticias/"),
    ("BBC Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml", "https://www.bbc.com/mundo"),
    ("La Vanguardia home", "https://www.lavanguardia.com/rss/home.xml", "https://www.lavanguardia.com/"),
    ("Der Standard", "https://www.derstandard.at/rss", "https://www.derstandard.at/"),
    ("Der Standard Inland", "https://www.derstandard.at/rss/inland", "https://www.derstandard.at/inland"),
    ("ORF", "https://rss.orf.at/news.xml", "https://orf.at/"),
    ("Kurier", "https://kurier.at/xml/rssd", "https://kurier.at/"),
    ("Kurier Politik", "https://kurier.at/politik/xml/rss", "https://kurier.at/politik"),
    ("Die Presse Innenpolitik", "https://www.diepresse.com/rss/innenpolitik", "https://www.diepresse.com/innenpolitik"),
    ("tagesschau", "https://www.tagesschau.de/index~rss2.xml", "https://www.tagesschau.de/"),
    ("tagesschau Inland", "https://www.tagesschau.de/inland/index~rss2.xml", "https://www.tagesschau.de/inland"),
    ("tagesschau Ausland", "https://www.tagesschau.de/ausland/index~rss2.xml", "https://www.tagesschau.de/ausland"),
    ("SPIEGEL", "https://www.spiegel.de/index.rss", "https://www.spiegel.de/"),
    ("SPIEGEL Politik", "https://www.spiegel.de/politik/index.rss", "https://www.spiegel.de/politik/"),
    ("FAZ Politik", "https://www.faz.net/rss/aktuell/politik/", "https://www.faz.net/aktuell/politik/"),
    ("taz", "https://taz.de/!p4608;rss/", "https://taz.de/"),
    ("ZEIT Politik", "https://newsfeed.zeit.de/politik/index", "https://www.zeit.de/politik/index"),
    ("Falter", "https://www.falter.at/rss", "https://www.falter.at/"),
]
UA = {"User-Agent": "Mozilla/5.0 (Linux; Android 17) AppleWebKit/537.36 Chrome/140 Mobile Safari/537.36"}

def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=20) as r:
        return r.read().decode("utf-8", "replace")

def local(t): return t.split("}")[-1]

def key(url):
    p = urllib.parse.urlparse(url.strip())
    path = re.sub(r"[?#].*", "", p.path).rstrip("/")
    return path.lower()

def feed_links(xml):
    root = ET.fromstring(xml.encode())
    out = []
    for it in (e for e in root.iter() if local(e.tag) in ("item", "entry")):
        link = None
        for c in it:
            if local(c.tag) == "link":
                link = (c.text or c.get("href") or "").strip()
                if link: break
        if link: out.append(link)
    return out

def page_links(html, base):
    seen, out = set(), []
    for m in re.finditer(r'href="([^"]+)"', html):
        u = urllib.parse.urljoin(base, m.group(1).replace("&amp;", "&"))
        k = key(u)
        if len(k) > 15 and k not in seen:
            seen.add(k); out.append(k)
    return out

def spearman(xs, ys):
    n = len(xs)
    if n < 3: return None
    rx = {v: i for i, v in enumerate(sorted(xs))}; ry = {v: i for i, v in enumerate(sorted(ys))}
    d = sum((rx[a] - ry[b]) ** 2 for a, b in zip(xs, ys))
    return 1 - 6 * d / (n * (n * n - 1))

for name, feed, home in PARES:
    try:
        fl = [key(u) for u in feed_links(get(feed))]
        pl = page_links(get(home), home)
        pos = {k: i for i, k in enumerate(pl)}
        found = [(i, pos[k]) for i, k in enumerate(fl[:30]) if k in pos]
        rho = spearman([a for a, _ in found], [b for _, b in found])
        top5 = [pos.get(k) for k in fl[:5]]
        print(f"{name}: {len(found)}/{min(30, len(fl))} del feed están en la portada; rho orden feed~portada = "
              f"{'n/a' if rho is None else f'{rho:.2f}'}; posiciones en portada de las 5 primeras del feed: {top5}; enlaces en portada: {len(pl)}")
    except Exception as e:
        print(f"{name}: FALLA {type(e).__name__}: {e}")
