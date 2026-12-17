#!/usr/bin/env python3
"""Abre cada feed de FeedCatalog, FeedPacks y AustriaFeedPolicy y dice si responde con RSS/Atom
y cuántas entradas trae. Solo para CI o un equipo con red abierta (el contenedor de desarrollo no
llega a los medios). Uso: python3 scripts/validar_feeds.py"""
import re, sys, urllib.request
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
    # Como la app (Jsoup en modo XML): tolera XML algo roto y RSS 1.0 (RDF), así que se cuenta a mano.
    text = body.decode("utf-8", "replace")
    items = re.findall(r"<(?:\w+:)?(?:item|entry)[\s>]", text)
    links = re.findall(r"<link[^>]*?(?:href=\"([^\"]+)\"[^>]*)?>([^<]*)</link>|<link[^>]*href=\"([^\"]+)\"", text)
    sport = sum(1 for l in links if SPORT.search("".join(l)))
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
# Candidatos para sustituir un feed roto (argumentos: direcciones a probar).
for url in sys.argv[1:]:
    try:
        n, sport, final = check(url)
        print(f"CANDIDATO {n:3d} entradas | {url} -> {final}")
    except Exception as e:
        print(f"CANDIDATO FALLA {type(e).__name__}: {e} | {url}")
