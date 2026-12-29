"""Tekent de vormen van elke hole op de zomerfoto. Draaien: python3 tools/overlay.py UITVOERMAP best-golf (vraagt Pillow)"""
import io
import json
import math
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
WMS = ("https://service.pdok.nl/hwh/luchtfotorgb/wms/v1_0?service=WMS&version=1.3.0&request=GetMap"
       "&layers=2026_quickortho25&styles=&crs=EPSG:3857&format=image/jpeg")
COLORS = {"hole": "cyan", "green": "yellow", "tee": "magenta", "bunker": "orange", "water": "dodgerblue"}
K = math.cos(math.radians(51.49))


def merc(p):
    return 6378137 * math.radians(p[0]), 6378137 * math.log(math.tan(math.pi / 4 + math.radians(p[1]) / 2))


def points(f):
    c, t = f["geometry"]["coordinates"], f["geometry"]["type"]
    return [merc(p) for p in ([c] if t == "Point" else c if t == "LineString" else c[0])]


def draw(features, around, pad, size, draw_shapes=True):
    xs, ys = zip(*around)
    x0, x1, y0, y1 = min(xs) - pad / K, max(xs) + pad / K, min(ys) - pad / K, max(ys) + pad / K
    s = size / max(x1 - x0, y1 - y0)
    w, h = round((x1 - x0) * s), round((y1 - y0) * s)
    with urllib.request.urlopen(f"{WMS}&bbox={x0},{y0},{x1},{y1}&width={w}&height={h}", timeout=60) as r:
        img = Image.open(io.BytesIO(r.read())).convert("RGB")
    d = ImageDraw.Draw(img)
    for f in features if draw_shapes else []:
        q = [((x - x0) * s, (y1 - y) * s) for x, y in points(f)]
        color = COLORS[f["properties"]["kind"]]
        if len(q) == 1:
            (x, y), = q
            d.ellipse((x - 6, y - 6, x + 6, y + 6), outline=color, width=3)
            d.text((x + 10, y - 6), "/".join(f["properties"]["tees"]), fill="white", stroke_width=2, stroke_fill="black")
        else:
            d.line(q, fill=color, width=2)
    return img


def hole_image(features, n, out):
    mine = [f for f in features if f["properties"]["hole"] == n]
    core = [p for f in mine if f["properties"]["kind"] in ("hole", "green", "tee") for p in points(f)]
    green = next(points(f) for f in mine if f["properties"]["kind"] == "green")
    parts = [draw(mine, core, 25, 1100), draw(mine, green, 12, 550), draw(mine, green, 12, 550, False)]
    sheet = Image.new("RGB", (parts[0].width + 550, 1100))
    for img, at in zip(parts, [(0, 0), (parts[0].width, 0), (parts[0].width, 550)]):
        sheet.paste(img, at)
    ImageDraw.Draw(sheet).text((10, 10), f"Hole {n}", fill="white", font_size=40, stroke_width=3, stroke_fill="black")
    sheet.save(out / f"hole-{n:02}.jpg", quality=85)


if __name__ == "__main__":
    out = Path(sys.argv[1])
    out.mkdir(parents=True, exist_ok=True)
    features = json.loads((ROOT / f"App/Resources/courses/{sys.argv[2]}.geojson").read_text())["features"]
    with ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda n: hole_image(features, n, out), range(1, 19)))
