"""Haalt de luchtfototegels voor de app op bij PDOK. Draaien: python3 tools/fetch_tiles.py"""
import json
import math
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "App/Resources/tiles"
WMS = ("https://service.pdok.nl/hwh/luchtfotorgb/wms/v1_0?service=WMS&version=1.3.0&request=GetMap"
       "&layers=2026_quickortho25&styles=&crs=EPSG:3857&format=image/jpeg&width=256&height=256")
WORLD = 2 * math.pi * 6378137
MARGIN = 100 / math.cos(math.radians(51.49))  # 100 m op de grond, in web-mercator
MAX_MB = 80


def merc(p):
    return 6378137 * math.radians(p[0]), 6378137 * math.log(math.tan(math.pi / 4 + math.radians(p[1]) / 2))


def wanted():
    features = [f for path in sorted((ROOT / "App/Resources/courses").glob("*.geojson"))
                for f in json.loads(path.read_text())["features"]]
    tiles = set()
    for f in features:
        if f["properties"]["kind"] not in ("hole", "green", "tee"):
            continue
        c, t = f["geometry"]["coordinates"], f["geometry"]["type"]
        pts = [merc(p) for p in ([c] if t == "Point" else c if t == "LineString" else c[0])]
        steps = [(a[0] + (b[0] - a[0]) * i / 20, a[1] + (b[1] - a[1]) * i / 20)
                 for a, b in zip(pts, pts[1:] or pts) for i in range(21)]
        for x, y in steps:
            for z in range(14, 20):
                size = WORLD / 2 ** z
                for tx in range(int((x - MARGIN + WORLD / 2) // size), int((x + MARGIN + WORLD / 2) // size) + 1):
                    for ty in range(int((WORLD / 2 - y - MARGIN) // size), int((WORLD / 2 - y + MARGIN) // size) + 1):
                        tiles.add((z, tx, ty))
    return sorted(tiles)


def fetch(tile):
    z, x, y = tile
    path = OUT / f"{z}/{x}/{y}.jpg"
    if path.exists():
        return
    size = WORLD / 2 ** z
    x0, y1 = x * size - WORLD / 2, WORLD / 2 - y * size
    with urllib.request.urlopen(f"{WMS}&bbox={x0},{y1 - size},{x0 + size},{y1}", timeout=60) as r:
        data = r.read()
    if not data.startswith(b"\xff\xd8"):
        sys.exit(f"Geen JPEG voor {tile}: {data[:200]}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


if __name__ == "__main__":
    tiles = wanted()
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(fetch, tiles))
    files = list(OUT.rglob("*.jpg"))
    mb = sum(f.stat().st_size for f in files) / 1e6
    missing = [t for t in tiles if not (OUT / "{}/{}/{}.jpg".format(*t)).exists()]
    print(len(tiles), "tegels,", round(mb, 1), "MB")
    if missing or mb > MAX_MB:
        sys.exit(f"Ontbreekt: {missing[:5]} of groter dan {MAX_MB} MB")
