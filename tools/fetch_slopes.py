"""Maakt per green een plaatje van de hoogte, met pijltjes naar beneden, uit de hoogtemetingen van het AHN (PDOK).
Draaien: python3 tools/fetch_slopes.py (vraagt numpy, scipy, pillow, pyproj, tifffile en imagecodecs)

Het plaatje past precies op de rechthoek om de green in web-mercator, met het noorden boven. De app hoeft dus niets te weten
van de hoogtes zelf."""
import io
import json
import math
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
import tifffile
from PIL import Image, ImageDraw
from pyproj import Transformer
from scipy.ndimage import gaussian_filter, map_coordinates

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "App/Resources/slopes"
WCS = ("https://service.pdok.nl/rws/ahn/wcs/v1_0?SERVICE=WCS&VERSION=2.0.1&REQUEST=GetCoverage"
       "&COVERAGEID=dtm_05m&FORMAT=image/tiff&SUBSET=x({},{})&SUBSET=y({},{})")
TO_MERC = Transformer.from_crs(4326, 3857, always_xy=True)
TO_RD = Transformer.from_crs(3857, 28992, always_xy=True)
SHARP = 16  # beeldpunten per meter
STEP = 3  # meter tussen de pijltjes
FLAT = 0.01  # onder 1% helling een stip: dat valt weg in de meetfout
# Forest, pine, gold en photoGold uit Style.swift. Gelijk aan de legenda in HoleScreen.swift.
COLORS = [(0, (20, 45, 36)), (0.35, (40, 84, 67)), (0.7, (183, 155, 99)), (1, (250, 217, 140))]


def heights(x, y):
    """Hoogte in meters op punten in RD, glad gemaakt over ongeveer een meter."""
    x0, y0, x1, y1 = math.floor(x.min() - 5), math.floor(y.min() - 5), math.ceil(x.max() + 5), math.ceil(y.max() + 5)
    with urllib.request.urlopen(WCS.format(x0, x1, y0, y1), timeout=60) as reply:
        grid = tifffile.imread(io.BytesIO(reply.read())).astype(float)
    assert grid.shape == ((y1 - y0) * 2, (x1 - x0) * 2), grid.shape
    grid[grid > 1e4] = np.nan
    assert np.isnan(grid).mean() < 0.3
    grid = np.where(np.isnan(grid), np.nanmean(grid), grid)
    return map_coordinates(gaussian_filter(grid, 2), [(y1 - y) * 2 - 0.5, (x - x0) * 2 - 0.5], order=1)


def downhill(height):
    """Helling naar het oosten en het noorden, naar beneden gericht, in meter per meter. Rijen lopen van noord naar zuid."""
    south, east = np.gradient(gaussian_filter(height, SHARP * 0.6), 1 / SHARP)
    return -east, south


def draw(job):
    name, ring = job
    points = np.array([TO_MERC.transform(*p) for p in ring])
    (west, south), (east, north) = points.min(0), points.max(0)
    ground = math.cos(math.radians(ring[0][1]))  # web-mercator is hier ruim anderhalf keer zo groot
    width, height = (round((b - a) * ground * SHARP) for a, b in ((west, east), (south, north)))
    column, row = np.meshgrid(np.arange(width) + 0.5, np.arange(height) + 0.5)
    level = heights(*TO_RD.transform(west + column / width * (east - west), north - row / height * (north - south)))

    mask = Image.new("L", (width * 2, height * 2))
    corners = [(2 * (x - west) / (east - west) * width, 2 * (north - y) / (north - south) * height) for x, y in points]
    ImageDraw.Draw(mask).polygon(corners, fill=255)
    mask = mask.resize((width, height))
    inside = np.array(mask) > 128
    low, high = level[inside].min(), level[inside].max()
    share = np.clip((level - low) / (high - low), 0, 1)
    color = np.stack([np.interp(share, [s for s, _ in COLORS], [c[i] for _, c in COLORS]) for i in range(3)], -1)
    # Dubbel zo groot tekenen en verkleinen: dat geeft gladde pijltjes.
    image = Image.fromarray(np.uint8(color)).resize((width * 2, height * 2))
    pen = ImageDraw.Draw(image)
    to_east, to_north = downhill(level)
    room = SHARP  # een pijltje blijft binnen de rand
    for y in range(STEP * SHARP // 2, height - room, STEP * SHARP):
        for x in range(STEP * SHARP // 2, width - room, STEP * SHARP):
            if y < room or x < room or not inside[y - room:y + room + 1:room, x - room:x + room + 1:room].all():
                continue
            way = np.array([to_east[y, x], -to_north[y, x]])
            slope = np.hypot(*way)
            if slope < FLAT:
                pen.ellipse([2 * x - 4, 2 * y - 4, 2 * x + 4, 2 * y + 4], fill="white")
                continue
            way /= slope
            across, size, middle = np.array([-way[1], way[0]]), min(30, 11 + slope * 320), np.array([2 * x, 2 * y])
            pen.polygon([tuple(middle + way * size), tuple(middle - way * size * 0.55 + across * size * 0.6),
                         tuple(middle - way * size * 0.55 - across * size * 0.6)], fill="white", outline=(20, 45, 36), width=3)
    image = image.resize((width, height), Image.LANCZOS)
    image.putalpha(mask.point(lambda v: int(v * 0.88)))
    image.save(OUT / f"{name}.webp", quality=82, method=6)
    return name, high - low


def check():
    """Een vlak dat naar het oosten afloopt: de helling wijst naar het oosten, en niet naar noord of zuid."""
    slope = np.tile(np.arange(200) / SHARP * -0.05, (200, 1))
    east, north = downhill(slope)
    assert abs(east[100, 100] - 0.05) < 1e-6 and abs(north[100, 100]) < 1e-6
    # Lager naar beneden in het plaatje is lager naar het zuiden.
    east, north = downhill(slope.T)
    assert abs(north[100, 100] + 0.05) < 1e-6 and abs(east[100, 100]) < 1e-6


if __name__ == "__main__":
    check()
    OUT.mkdir(exist_ok=True)
    jobs = [(f"{path.stem}-{f['properties']['hole']}", f["geometry"]["coordinates"][0])
            for path in sorted((ROOT / "App/Resources/courses").glob("*.geojson"))
            for f in json.loads(path.read_text())["features"] if f["properties"]["kind"] == "green"]
    with ThreadPoolExecutor(6) as pool:
        for name, difference in pool.map(draw, jobs):
            print(f"{name}: {difference * 100:.0f} cm")
