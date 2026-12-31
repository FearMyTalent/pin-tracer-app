"""Maakt App/Resources/courses/<baan>.geojson uit de bestanden in data/. Draaien: python3 tools/build_course.py"""
import csv
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHECKED_ON = "2026-12-29"
COURSES = {
    "best-golf": "Best Golf",
    "the-duke": "The Duke",
    "haverleij": "Golfpark De Haverleij",
    "loonsche-duynen": "Golfpark De Loonsche Duynen",
    "bonte-bij": "Golfpark De Bonte Bij",
}
COLORS = ["white", "yellow", "blue", "red", "orange"]
LAT = 51.49
K = math.cos(math.radians(LAT))


def xy(p):
    """[lon, lat] naar meters in een plat vlak rond de baan."""
    return (p[0] - 5.4) * 111320 * K, (p[1] - LAT) * 111195


def center(ring):
    pts = [xy(p) for p in ring]
    a = x = y = 0
    for (x1, y1), (x2, y2) in zip(pts, pts[1:] + pts[:1]):
        c = x1 * y2 - x2 * y1
        a, x, y = a + c, x + (x1 + x2) * c, y + (y1 + y2) * c
    return [round(x / 3 / a / 111320 / K + 5.4, 7), round(y / 3 / a / 111195 + LAT, 7)]


def to_segment(p, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]
    t = max(0, min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / ((dx * dx + dy * dy) or 1)))
    return math.hypot(p[0] - a[0] - t * dx, p[1] - a[1] - t * dy)


def gap(shape, line):
    """Kleinste afstand in meters tussen een vorm (punt of ring) en een lijn."""
    s, l = [xy(p) for p in shape], [xy(p) for p in line]
    steps = [(a[0] + (b[0] - a[0]) * i / 100, a[1] + (b[1] - a[1]) * i / 100)
             for a, b in zip(l, l[1:]) for i in range(101)]
    return min(to_segment(p, a, b) for p in steps for a, b in zip(s, s[1:] + s[:1]))


def outline(e):
    # Alleen de buitenrand: een eiland in het water telt niet mee.
    g = e.get("geometry") or next(m["geometry"] for m in e["members"] if m["role"] == "outer")
    ring = [[p["lon"], p["lat"]] for p in g]
    return ring[:-1] if ring[0] == ring[-1] else ring


def inside(p, ring):
    hit = False
    for a, b in zip(ring, ring[1:] + ring[:1]):
        if (a[1] > p[1]) != (b[1] > p[1]) and p[0] < a[0] + (p[1] - a[1]) / (b[1] - a[1]) * (b[0] - a[0]):
            hit = not hit
    return hit


def length(line):
    return sum(math.dist(xy(a), xy(b)) for a, b in zip(line, line[1:]))


def place_tee(tees, line, green, meters):
    """OpenStreetMap kent hier geen kleuren. Neem de afslag die het best bij de scorekaart past, anders het punt op de speellijn."""
    rest = [*line[1:-1], center(green)]
    way = math.dist(xy(line[0]), xy(rest[0]))
    lon, lat = line[0][0] - rest[0][0], line[0][1] - rest[0][1]
    back = [rest[0][0] + lon * (1 + 100 / way), rest[0][1] + lat * (1 + 100 / way)]
    near = [p for p in tees if gap([p], [back, *rest]) <= 20]
    best = min(near, key=lambda p: abs(length([p, *rest]) - meters), default=None)
    if best and abs(length([best, *rest]) - meters) <= 12:
        return best, True
    part = (meters - length(rest)) / way
    return [round(rest[0][0] + lon * part, 7), round(rest[0][1] + lat * part, 7)], False


def build(course):
    global LAT, K
    osm = [e for e in json.loads((ROOT / f"data/osm-{course}.json").read_text())["elements"] if e["type"] != "node"]
    path = ROOT / f"data/corrections-{course}.geojson"
    fixes = json.loads(path.read_text())["features"] if path.exists() else []
    # Een correctie met "osm" vervangt die vorm, een correctie zonder "osm" komt erbij.
    replaced = {f["properties"]["osm"]: f["geometry"]["coordinates"][0][:-1] for f in fixes if "osm" in f["properties"]}
    drawn = [f for f in fixes if "golf" in f["properties"]]
    added = [f for f in fixes if "tees" in f["properties"]]
    LAT = 51.49 if course == "best-golf" else osm[0]["geometry"][0]["lat"]
    K = math.cos(math.radians(LAT))

    def shapes(key, value):
        return [(e["tags"], replaced.get(e["id"]) or outline(e)) for e in osm if e["tags"].get(key) == value] + [
            (f["properties"], f["geometry"]["coordinates"] if value == "hole" else f["geometry"]["coordinates"][0][:-1])
            for f in drawn if f["properties"].get(key) == value]

    lines = [(int(t["ref"]), l) for t, l in shapes("golf", "hole")]
    greens = [ring for _, ring in shapes("golf", "green")]
    # Een enkele hole is in OpenStreetMap van green naar tee getekend.
    lines = [(ref, min(l, l[::-1], key=lambda l: min(math.dist(xy(center(g)), xy(l[-1])) for g in greens))) for ref, l in lines]
    tees = [(t.get("tee", "").split(";"), center(ring)) for t, ring in shapes("golf", "tee")]
    hazards = [("bunker", r) for _, r in shapes("golf", "bunker")] + [("water", r) for _, r in shapes("natural", "water")]
    hazards += [("water", r) for t, r in shapes("golf", "water_hazard") + shapes("golf", "lateral_water_hazard")
                if t.get("natural") != "water"]

    out, guessed = [], 0

    def add(kind, hole, type_, coordinates, **extra):
        out.append({"type": "Feature", "properties": {"kind": kind, "hole": hole, **extra},
                    "geometry": {"type": type_, "coordinates": coordinates}})

    for row in csv.DictReader((ROOT / f"data/scorecard-{course}.csv").open()):
        n = int(row["hole"])
        card = {c: int(row[c]) for c in COLORS if row.get(c)}
        # Een baan van 9 holes loop je twee keer. Een oefenbaan ernaast heeft dezelfde nummers, maar andere lengtes.
        same = [l for ref, l in lines if ref == n] or [l for ref, l in lines if ref == n - 9]
        line = min(same, key=lambda l: abs(length(l) - max(card.values())))
        green = min(greens, key=lambda g: math.dist(xy(center(g)), xy(line[-1])))
        add("hole", n, "LineString", line, par=int(row["par"]), si=int(row["si"]),
            lengths=card)
        add("green", n, "Polygon", [green + green[:1]])
        own = {c: tuple(f["geometry"]["coordinates"]) for f in added
               if f["properties"]["hole"] == n for c in f["properties"]["tees"]}
        for c in card:
            near = [(gap([p], line), tuple(p)) for cs, p in tees if c in cs]
            # Verder dan 35 m van de speellijn hoort de tee bij een andere hole.
            if c not in own and near and min(near)[0] < 35:
                own[c] = min(near)[1]
            if c not in own:
                spot, known = place_tee([p for _, p in tees], line, green, card[c])
                own[c] = tuple(spot)
                guessed += not known
        for p in dict.fromkeys(own.values()):
            add("tee", n, "Point", list(p), tees=[c for c in card if own[c] == p])
        if int(row["par"]) > 3:
            for _, ring in shapes("golf", "fairway"):
                if gap(ring, line) <= 10:
                    add("fairway", n, "Polygon", [ring + ring[:1]])
        for kind, ring in hazards:
            if gap(ring, line) <= 40:
                add(kind, n, "Polygon", [ring + ring[:1]])
    print(f"{COURSES[course]}: {guessed} tees geschat")
    ratings = [{"gender": r["gender"], "part": r["part"], "tee": r["tee"], "cr": float(r["cr"]), "sr": int(r["sr"])}
               for r in csv.DictReader((ROOT / "data/ratings.csv").open()) if r["course"] == course]
    # Loopt een hole over de grens, dan klopt die niet.
    boundary = next((r for _, r in shapes("leisure", "golf_course") if all(inside(p, r) for _, l in lines for p in l)), None)
    if not boundary:
        print("  geen bruikbare grens")
    return {"type": "FeatureCollection", "id": course, "name": COURSES[course], "checkedOn": CHECKED_ON,
            "ratings": ratings, **({"boundary": boundary} if boundary else {}), "features": out}


if __name__ == "__main__":
    for name in COURSES:
        course = build(name)
        (ROOT / f"App/Resources/courses/{name}.geojson").write_text(json.dumps(course, separators=(",", ":")))
        for n in range(1, 19):
            mine = [f["properties"] for f in course["features"] if f["properties"]["hole"] == n]
            found = sum((p["tees"] for p in mine if p["kind"] == "tee"), [])
            print(n, len(found), "tees,", *(f"{sum(p['kind'] == k for p in mine)} {k}" for k in ("bunker", "water")))
