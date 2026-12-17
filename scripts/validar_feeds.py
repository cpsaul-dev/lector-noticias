#!/usr/bin/env python3
"""Abre cada feed de FeedCatalog, FeedPacks y AustriaFeedPolicy y dice si responde con RSS/Atom
y cuántas entradas trae. Solo para CI o un equipo con red abierta (el contenedor de desarrollo no
llega a los medios). Uso: python3 scripts/validar_feeds.py"""
import re, sys, urllib.request, xml.etree.ElementTree as ET
from pathlib import Path

SRC = Path(__file__).resolve().parent.parent / "app/src/main/java/dev/cpsaul/noticias/data/remote"
FILES = ["FeedCatalog.kt", "FeedPacks.kt", "AustriaFeedPolicy.kt"]
SPORT = re.compile(r"/(sport|deporte|fussball|futbol|fußball)", re.I)

def urls():
    seen = []
    for f in FILES:
        for m in re.finditer(r'CuratedFeedSource\(\s*"([^"]+)",\s*"([^"]+)"', (SRC / f).read_text()):
            if m.group(2) not in [u for _, u, _ in seen]:
                seen.append((m.group(1), m.group(2), f))
    return seen

def check(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Android 17; Pulse feed check)"})
    with urllib.request.urlopen(req, timeout=20) as r:
        body = r.read()
        final = r.geturl()
    root = ET.fromstring(body)
    items = root.findall(".//item") or root.findall(".//{http://www.w3.org/2005/Atom}entry")
    links = [ (i.findtext("link") or "") for i in items ]
    sport = sum(1 for l in links if SPORT.search(l))
    return len(items), sport, final

bad = 0
for name, url, f in urls():
    try:
        n, sport, final = check(url)
        flag = "OK " if n > 0 else "VACIO"
        if n == 0: bad += 1
        extra = f" redirige a {final}" if final.rstrip('/') != url.rstrip('/') else ""
        print(f"{flag} {n:3d} entradas, {sport} de deporte | {f} | {name} | {url}{extra}")
    except Exception as e:
        bad += 1
        print(f"FALLA {type(e).__name__}: {e} | {f} | {name} | {url}")
print(f"\n{bad} feeds con problemas")
