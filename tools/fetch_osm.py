"""Haalt de vormen van een baan uit OpenStreetMap. Draaien: python3 tools/fetch_osm.py the-duke

De uitkomst komt in data/osm-<baan>.json: alleen golf, water en de grens van de baan, met de punten erbij."""
import json
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
# west, zuid, oost, noord
AREAS = {
    "bonte-bij": (5.596, 51.677, 5.607, 51.683),
    "the-duke": (5.549, 51.714, 5.572, 51.728),
    "haverleij": (5.244, 51.717, 5.268, 51.732),
    "loonsche-duynen": (5.020, 51.631, 5.049, 51.649),
}


def download(area):
    url = "https://api.openstreetmap.org/api/0.6/map.json?bbox=" + ",".join(map(str, area))
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "course-check"}), timeout=90) as r:
            return json.load(r)["elements"]
    except urllib.error.HTTPError as e:
        if e.code != 400:
            raise
        # Te veel punten in een keer: in vieren.
        w, s, o, n = area
        x, y = (w + o) / 2, (s + n) / 2
        return sum((download(a) for a in [(w, s, x, y), (x, s, o, y), (w, y, x, n), (x, y, o, n)]), [])


def rings(ways):
    """Plakt losse stukken oever aan elkaar tot gesloten ringen."""
    ways, done = [list(w) for w in ways], []
    while ways:
        ring = ways.pop()
        while ring[0] != ring[-1]:
            part = next((w for w in ways if ring[-1] in (w[0], w[-1])), None)
            if not part:
                break
            ways.remove(part)
            ring += (part if part[0] == ring[-1] else part[::-1])[1:]
        if ring[0] == ring[-1]:
            done.append(ring)
        else:
            print("Overgeslagen: water dat buiten het gebied doorloopt")
    return done


if __name__ == "__main__":
    for name in sys.argv[1:] or AREAS:
        found = {(e["type"], e["id"]): e for e in download(AREAS[name])}
        points = {i: {"lat": e["lat"], "lon": e["lon"]} for (t, i), e in found.items() if t == "node"}
        out = []
        for (kind, number), e in sorted(found.items()):
            tags = e.get("tags", {})
            if kind == "node" or not ("golf" in tags or tags.get("natural") == "water" or tags.get("leisure") == "golf_course"):
                continue
            if kind == "way":
                lines = [e["nodes"]]
            else:
                lines = rings([found["way", m["ref"]]["nodes"] for m in e["members"]
                               if m["role"] == "outer" and ("way", m["ref"]) in found])
            out += [{"type": kind, "id": number, "tags": tags, "geometry": [points[n] for n in l]} for l in lines]
        (ROOT / f"data/osm-{name}.json").write_text(json.dumps({"elements": out}, separators=(",", ":")))
        print(name, len(out), "vormen")
