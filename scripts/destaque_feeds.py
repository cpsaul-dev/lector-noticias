#!/usr/bin/env python3
"""Mira qué señal de «destacado» da cada feed del catálogo, sin IA: si el orden de las entradas
sigue la fecha (entonces el orden no dice nada) o no (el medio las ordena a mano), y qué campos
trae cada entrada (categorías, prioridad, etc.). Solo CI. Uso: python3 scripts/destaque_feeds.py"""
import re, sys, urllib.request, email.utils, datetime
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

SRC = Path(__file__).resolve().parent.parent / "app/src/main/java/dev/cpsaul/noticias/data/remote"

def urls():
    seen = []
    for f in ["FeedCatalog.kt", "FeedPacks.kt", "AustriaFeedPolicy.kt"]:
        for m in re.finditer(r'CuratedFeedSource\(\s*"([^"]+)",\s*"([^"]+)"', (SRC / f).read_text()):
            if m.group(2) not in [u for _, u, _ in seen]:
                seen.append((m.group(1), m.group(2), f))
    return seen + [(u, u, "extra") for u in sys.argv[1:]]

def when(text):
    if not text: return None
    text = text.strip()
    try:
        return email.utils.parsedate_to_datetime(text).timestamp()
    except Exception:
        pass
    try:
        return datetime.datetime.fromisoformat(text.replace("Z", "+00:00")).timestamp()
    except Exception:
        return None

def local(tag): return tag.split("}")[-1]

def analyse(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Android 17; Pulse feed check)"})
    with urllib.request.urlopen(req, timeout=20) as r:
        body = r.read()
    root = ET.fromstring(body)
    items = [e for e in root.iter() if local(e.tag) in ("item", "entry")]
    dates, fields, cats = [], Counter(), Counter()
    for it in items:
        d = None
        for c in it:
            n = local(c.tag)
            fields[n] += 1
            if n in ("pubDate", "date", "published", "updated") and d is None:
                d = when(c.text)
            if n in ("category", "subject"):
                cats[(c.text or c.get("term") or "").strip()[:30]] += 1
            for a in c.attrib:
                fields[n + "@" + local(a)] += 0
        dates.append(d)
    known = [(i, d) for i, d in enumerate(dates) if d is not None]
    inv = pairs = 0
    for a in range(len(known)):
        for b in range(a + 1, len(known)):
            pairs += 1
            if known[a][1] < known[b][1]: inv += 1  # una más antigua por encima de una más nueva
    # Entradas de las 5 primeras que son más antiguas que alguna de más abajo
    top_older = sum(1 for i, d in known[:5] if any(d2 > d for j, d2 in known[i+1:]))
    return len(items), len(known), inv, pairs, top_older, fields, cats

for name, url, f in urls():
    try:
        n, nd, inv, pairs, top, fields, cats = analyse(url)
        share = inv / pairs if pairs else 0
        kind = "SIN FECHAS" if nd < 2 else ("CRONOLOGICO" if inv == 0 else ("CASI CRONO" if share < 0.05 else "ORDEN EDITORIAL?"))
        extra = sorted(k for k in fields if k not in ("title", "link", "description", "pubDate", "guid", "category",
            "creator", "content", "encoded", "id", "updated", "published", "summary", "author", "enclosure"))
        print(f"{kind:17s} {n:3d} entradas, {inv}/{pairs} pares fuera de fecha ({share:.0%}), {top} de las 5 primeras más viejas que otras | {name} | {url}")
        print(f"    campos extra: {', '.join(extra)[:300]}")
        if cats: print(f"    categorías: {', '.join(f'{k}×{v}' for k, v in cats.most_common(8))}")
    except Exception as e:
        print(f"FALLA {type(e).__name__}: {e} | {name} | {url}")
