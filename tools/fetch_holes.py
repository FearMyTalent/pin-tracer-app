"""Maakt per hole één luchtfoto voor de kaart op het horloge, met het noorden boven, van de open data van PDOK.
Draaien: python3 tools/fetch_holes.py (vraagt numpy en pillow). Opnieuw draaien na een wijziging van tees, speellijn of green.

De foto past om alles wat het ronde scherm kan tonen tussen de verste tee en de green, zie HoleView.kt. index.json bewaart per
foto de randen: zuid, west, noord, oost."""
import io
import json
import math
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "android/wear/src/main/assets/holes"
WMS = ("https://service.pdok.nl/hwh/luchtfotorgb/wms/v1_0?service=WMS&version=1.3.0&request=GetMap&layers=Actueel_orthoHR"
       "&styles=&crs=EPSG:3857&bbox={},{},{},{}&width={}&height={}&format=image/jpeg")
SIZE = 1024
SCREEN = 53 / 33 * 1.06  # van de cirkel om de hole tot de rand van het scherm, met wat ruimte voor wie naast de baan staat
RADIUS = 6378137
NEAREST = 45  # meter: dichterbij zoomt de kaart niet in, gelijk aan HoleView.kt


def merc(lon, lat):
    return RADIUS * math.radians(lon), RADIUS * math.log(math.tan(math.pi / 4 + math.radians(lat) / 2))


def degrees(x, y):
    return math.degrees(x / RADIUS), math.degrees(2 * math.atan(math.exp(y / RADIUS)) - math.pi / 2)


def circle(points):
    """Ongeveer de kleinste cirkel om deze punten."""
    middle = points.mean(0)
    for step in range(1, 400):
        middle = middle + (points[np.argmax(np.hypot(*(points - middle).T))] - middle) / (step + 1)
    return middle, np.hypot(*(points - middle).T).max()


def bounds(shapes):
    one = lambda kind: next(s["geometry"]["coordinates"] for s in shapes if s["properties"]["kind"] == kind)
    green = np.array([merc(*p) for p in one("green")[0]])
    line = np.array([merc(*p) for p in one("hole")])
    middle = green.mean(0)
    low, high = [], []
    for tee in [s["geometry"]["coordinates"] for s in shapes if s["properties"]["kind"] == "tee"]:
        tee = np.array(merc(*tee))
        for part in np.linspace(0, 1, 11):
            start = tee + part * (middle - tee)
            to_go = [p for p in line if np.hypot(*(p - middle)) < np.hypot(*(start - middle))]
            center, radius = circle(np.array([start, *to_go, *green]))
            radius = max(radius, NEAREST / math.cos(math.radians(one("hole")[0][1])))
            low.append(center - radius * SCREEN)
            high.append(center + radius * SCREEN)
    low, high = np.min(low, 0), np.max(high, 0)
    half = (high - low).max() / 2
    return *((low + high) / 2 - half), *((low + high) / 2 + half)


def fetch(job):
    name, (west, south, east, north) = job
    with urllib.request.urlopen(WMS.format(west, south, east, north, SIZE, SIZE), timeout=120) as reply:
        Image.open(io.BytesIO(reply.read())).convert("RGB").save(OUT / f"{name}.webp", quality=60, method=6)
    (w, s), (e, n) = degrees(west, south), degrees(east, north)
    return name, [round(v, 7) for v in (s, w, n, e)]


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    jobs = []
    for path in sorted((ROOT / "App/Resources/courses").glob("*.geojson")):
        course = json.loads(path.read_text())
        holes = {n: [f for f in course["features"] if f["properties"]["hole"] == n] for n in range(1, 19)}
        greens = {n: next(f["geometry"] for f in shapes if f["properties"]["kind"] == "green") for n, shapes in holes.items()}
        # Een baan van 9 holes die je twee keer loopt: één keer opslaan.
        last = 9 if greens[1] == greens[10] else 18
        jobs += [(f"{course['id']}-{n}", bounds(holes[n])) for n in range(1, last + 1)]
    with ThreadPoolExecutor(4) as pool:
        index = dict(pool.map(fetch, jobs))
    (OUT / "index.json").write_text(json.dumps(index, separators=(",", ":")).replace("],", "],\n") + "\n")
    print(len(index), "foto's", sum(p.stat().st_size for p in OUT.iterdir()) // 1024, "kB")


if __name__ == "__main__":
    main()
