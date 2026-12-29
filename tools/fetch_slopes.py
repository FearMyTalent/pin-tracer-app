"""Maakt per green een plaatje van de helling, uit de hoogtemetingen van het AHN (PDOK): kleur voor hoe steil, een lijn per
10 cm hoogte en pijlen naar beneden.
Draaien: python3 tools/fetch_slopes.py (vraagt numpy, scipy, pillow, pyproj, tifffile, imagecodecs en contourpy)

Het plaatje past op de rechthoek om de green in web-mercator plus MARGIN meter, met het noorden boven. De app hoeft dus niets
te weten van de hoogtes zelf."""
import io
import json
import math
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import contourpy
import numpy as np
import tifffile
from PIL import Image, ImageDraw
from pyproj import Transformer
from scipy.ndimage import binary_dilation, distance_transform_edt, gaussian_filter, map_coordinates, zoom

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "App/Resources/slopes"
WCS = ("https://service.pdok.nl/rws/ahn/wcs/v1_0?SERVICE=WCS&VERSION=2.0.1&REQUEST=GetCoverage"
       "&COVERAGEID=dtm_05m&FORMAT=image/tiff&SUBSET=x({},{})&SUBSET=y({},{})")
TO_MERC = Transformer.from_crs(4326, 3857, always_xy=True)
TO_RD = Transformer.from_crs(3857, 28992, always_xy=True)
SHARP = 20  # beeldpunten per meter
MARGIN = 12  # meter om de green heen, waarin de lijnen vervagen. Gelijk aan Slope in HoleMap.swift.
FLAT = 0.5  # onder een halve graad een stip: dat valt weg in de meetfout
LINE = 0.1  # meter hoogte tussen de lijnen
# Per graad een kleur, de laatste vanaf 4 graden. Gelijk aan de legenda in HoleScreen.swift.
COLORS = [(47, 107, 82), (143, 165, 116), (233, 203, 128), (201, 139, 60), (156, 74, 34)]
FOREST = (20, 45, 36)
NEWER = {"loonsche-duynen-2"}  # aangelegd na de meting: het AHN toont daar nog een akker


def heights(x, y):
    """Hoogte in meters op punten in RD, glad gemaakt over ongeveer een meter, en waar er niet gemeten is (water)."""
    x0, y0, x1, y1 = math.floor(x.min() - 5), math.floor(y.min() - 5), math.ceil(x.max() + 5), math.ceil(y.max() + 5)
    with urllib.request.urlopen(WCS.format(x0, x1, y0, y1), timeout=60) as reply:
        grid = tifffile.imread(io.BytesIO(reply.read())).astype(float)
    assert grid.shape == ((y1 - y0) * 2, (x1 - x0) * 2), grid.shape
    grid[grid > 1e4] = np.nan
    missing = np.isnan(grid)
    if missing.any():  # neem de dichtstbijzijnde meting, anders ontstaat er een klif
        grid = grid[tuple(distance_transform_edt(missing, return_distances=False, return_indices=True))]
    at = [(y1 - y) * 2 - 0.5, (x - x0) * 2 - 0.5]
    near = binary_dilation(missing, iterations=4).astype(float)
    return map_coordinates(gaussian_filter(grid, 2), at, order=1), map_coordinates(near, at, order=1) > 0.5


def downhill(height):
    """Helling naar het oosten en het noorden, naar beneden gericht, in meter per meter. Rijen lopen van noord naar zuid."""
    south, east = np.gradient(gaussian_filter(height, SHARP * 0.6), 1 / SHARP)
    return -east, south


def points_per_meter(ring, tee):
    """Zo groot staat de green ongeveer op een iPhone, zie `frame` in HoleMap.swift. Zo zijn de pijlen overal even groot."""
    middle = ring.mean(0)
    ahead = (middle - tee) / np.hypot(*(middle - tee))
    along, across = np.ptp(ring @ ahead), np.ptp(ring @ np.array([ahead[1], -ahead[0]]))
    return min(430 / (across + 6), 390 / (along + 6), 11.5)


def arrow(pen, middle, way, length, width):
    side, tip, tail = np.array([-way[1], way[0]]), middle + way * length / 2, middle - way * length / 2
    ends = [tip - way * length * 0.36 + side * length * 0.29 * s for s in (1, -1)]
    for color, w in ((FOREST, width * 1.8), ("white", width)):
        for a, b in ((tail, tip), (ends[0], tip), (ends[1], tip)):
            pen.line([*a, *b], fill=color, width=round(w))
        for x, y in (tail, tip, *ends):
            pen.ellipse([x - w / 2, y - w / 2, x + w / 2, y + w / 2], fill=color)


def draw(job):
    name, ring, tee = job
    points = np.array([TO_MERC.transform(*p) for p in ring])
    ground = math.cos(math.radians(ring[0][1]))  # web-mercator is hier ruim anderhalf keer zo groot
    (west, south), (east, north) = points.min(0) - MARGIN / ground, points.max(0) + MARGIN / ground
    width, height = (round((b - a) * ground * SHARP) for a, b in ((west, east), (south, north)))
    column, row = np.meshgrid(np.arange(width) + 0.5, np.arange(height) + 0.5)
    level, missing = heights(*TO_RD.transform(west + column / width * (east - west), north - row / height * (north - south)))
    level = gaussian_filter(level, SHARP)

    # Dubbel zo groot tekenen en verkleinen: dat geeft gladde randen.
    outline = Image.new("L", (width * 2, height * 2))
    corners = [(2 * (x - west) / (east - west) * width, 2 * (north - y) / (north - south) * height) for x, y in points]
    ImageDraw.Draw(outline).polygon(corners, fill=255)
    inside = np.array(outline) > 128
    green = inside[::2, ::2]
    assert missing[green].mean() < 0.1, name  # hooguit een randje langs het water
    to_east, to_north = downhill(level)
    degrees = np.degrees(np.arctan(np.hypot(to_east, to_north)))
    steps = np.clip(zoom(degrees, 2, order=1), 0, len(COLORS) - 1).astype(int)

    point = 2 * SHARP / points_per_meter(points * ground, np.array(TO_MERC.transform(*tee)) * ground)  # een schermpunt
    lines = Image.new("L", outline.size)
    pen = ImageDraw.Draw(lines)
    contours = contourpy.contour_generator(z=level[::4, ::4])
    for at in np.arange(math.floor(level.min() / LINE) * LINE, level.max(), LINE):
        for line in contours.lines(at):
            pen.line([tuple(p) for p in line * 8 + 1], fill=255, width=round(point * 0.95), joint="curve")
    # Buiten de green dun, en weg aan de rand van het plaatje en bij water.
    away = np.clip(1 - distance_transform_edt(~green) / SHARP / MARGIN, 0, 1) * 0.35 * ~missing
    ink = np.array(lines) / 255 * np.where(inside, 0.75, zoom(away, 2, order=1))

    color = np.where(inside[..., None], np.array(COLORS)[steps], 255)
    color = color + (255 - color) * (ink * inside)[..., None]
    alpha = np.where(inside, 0.88, ink) * 255
    image = Image.fromarray(np.uint8(np.dstack([color, alpha])), "RGBA")
    pen = ImageDraw.Draw(image)
    step = 25 * point
    for number, y in enumerate(np.arange(step / 2, 2 * height, step * 0.87)):
        for x in np.arange(step / 2 * (1 + number % 2), 2 * width, step):
            middle, at = np.array([x, y]), (int(y / 2), int(x / 2))
            if not green[at]:
                continue
            if degrees[at] < FLAT:
                pen.ellipse([*(middle - point * 1.4), *(middle + point * 1.4)], fill="white")
                continue
            way = np.array([to_east[at], -to_north[at]])
            way /= np.hypot(*way)
            length = 17 * point * np.interp(degrees[at], [FLAT, 4], [0.7, 1.25])
            # Een pijl blijft binnen de rand.
            if all(inside[tuple(np.int64(middle + way * length * s)[::-1])] for s in (-0.6, 0.6)):
                arrow(pen, middle, way, length, 1.7 * point)
    image.resize((width, height), Image.LANCZOS).save(OUT / f"{name}.webp", quality=80, alpha_quality=20, method=6)
    return name, np.percentile(degrees[green], 90), missing[green].mean()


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
    jobs = []
    for path in sorted((ROOT / "App/Resources/courses").glob("*.geojson")):
        shapes = json.loads(path.read_text())["features"]
        tees = {f["properties"]["hole"]: f["geometry"]["coordinates"][0] for f in shapes if f["properties"]["kind"] == "hole"}
        jobs += [(f"{path.stem}-{hole}", f["geometry"]["coordinates"][0], tees[hole])
                 for f in shapes if f["properties"]["kind"] == "green" for hole in [f["properties"]["hole"]]
                 if f"{path.stem}-{hole}" not in NEWER]
    with ThreadPoolExecutor(4) as pool:
        for name, steep, gap in pool.map(draw, jobs):
            print(f"{name}: {steep:.1f} graden, {gap:.1%} dicht bij een gat in de meting")
