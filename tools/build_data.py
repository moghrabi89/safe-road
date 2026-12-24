"""Turn the OpenStreetMap download (fetch_osm.py) into the two compact files used by the app and server.

jordan.srg     gzipped binary routing graph (format: docs/DATA_FORMAT.md)
places.srp  gzipped tab separated search index
"""

import argparse
import gzip
import math
import re
import struct
from pathlib import Path

import numpy as np
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
from scipy.spatial import cKDTree

import osm
from elevation import Elevation

MAGIC = b"SRG3"

CLASSES = {
    "motorway": 0, "trunk": 1, "primary": 2, "secondary": 3, "tertiary": 4,
    "unclassified": 5, "residential": 6, "living_street": 7, "service": 8,
    "track": 9, "unknown": 10,
}
DEFAULT_SPEED = {0: 100, 1: 80, 2: 60, 3: 50, 4: 40, 5: 35, 6: 30, 7: 15, 8: 15, 9: 15, 10: 20}

FORWARD, BACKWARD, TUNNEL, BRIDGE, LINK, UNPAVED, ROUNDABOUT, STEEP = 1, 2, 4, 8, 16, 32, 64, 128

# A stretch counts as steep from this grade, measured over at least SPAN metres so that the
# noise of the elevation survey does not invent slopes.
STEEP_GRADE, SPAN, SHORTEST, LEAST_DROP = 0.10, 90.0, 50.0, 6.0
# A traffic light mapped this close to a junction controls it.
SIGNAL_REACH = 35.0

ARABIC = re.compile(r"[\u0600-\u06FF]")

# Places offered when the driver asks to stop and rest.
REST_CATEGORIES = {
    "parking": "parking", "gas_station": "fuel", "cafe": "cafe", "coffee_shop": "cafe",
    "park": "park", "hospital": "hospital", "fueling_station": "fuel",
    "muslim_place_of_worship": "mosque", "pharmacy_and_drug_store": "pharmacy",
    # Shown with their own icon on the map; not places to rest.
    "restaurant": "restaurant", "casual_eatery": "restaurant", "fast_food_restaurant": "restaurant",
    "fashion_and_apparel_store": "shop", "hardware_home_and_garden_store": "shop", "shopping": "shop",
    "food_and_beverage_store": "shop", "electronics_store": "shop", "shopping_mall": "shop",
    "place_of_learning": "school", "education": "school", "preschool": "school", "elementary_school": "school",
    "middle_school": "school", "high_school": "school", "college_university": "college",
    "hotel": "hotel", "bank_or_credit_union": "bank", "government_office": "government",
    "dental_clinic": "clinic", "health_care": "clinic", "outpatient_care_facility": "clinic",
    "christian_place_of_worship": "church", "library": "library",
}


def haversine(lon1, lat1, lon2, lat2):
    p1, p2 = math.radians(lat1), math.radians(lat2)
    a = (math.sin((p2 - p1) / 2) ** 2
         + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lon2 - lon1) / 2) ** 2)
    return 2 * 6371000 * math.asin(min(1.0, math.sqrt(a)))


def arabic_name(names):
    """Prefer the Arabic name, fall back to whatever the primary name is."""
    return clean(names.get("ar") or names.get("primary") or "")


def other_name(names, chosen):
    for candidate in (names.get("en"), names.get("primary")):
        if candidate and clean(candidate) != chosen:
            return clean(candidate)
    return ""


def clean(text):
    return " ".join(text.split())[:120]


def speed_of(row, road_class):
    if limit := row["speed_limit"]:
        # Drivers rarely hold the legal limit inside towns.
        return max(10, min(120, round(limit * 0.85)))
    return DEFAULT_SPEED[road_class]


def road_bits(row):
    """Flags of a way, or None when a car may not use it."""
    bits = (FORWARD if row["forward"] else 0) | (BACKWARD if row["backward"] else 0)
    if not bits:
        return None
    for key, flag in (("tunnel", TUNNEL), ("bridge", BRIDGE), ("link", LINK),
                      ("unpaved", UNPAVED), ("roundabout", ROUNDABOUT)):
        bits |= flag if row[key] else 0
    return bits


def build_graph(rows, restrictions=()):
    """rows: road dicts from osm.road_rows. Returns nodes, edges, names and turn restrictions."""
    node_ids, nodes = {}, []
    names, name_ids = [""], {"": 0}
    edges, pieces = [], {}

    def node(osm_id, point):
        if osm_id not in node_ids:
            node_ids[osm_id] = len(nodes)
            nodes.append(point)
        return node_ids[osm_id]

    for row in rows:
        road_class = CLASSES.get(row["class"])
        bits = road_bits(row)
        if road_class is None or bits is None:
            continue
        name = arabic_name(row["names"])
        if name not in name_ids:
            name_ids[name] = len(names)
            names.append(name)
        speed = speed_of(row, road_class)
        for i, j in zip(row["junctions"], row["junctions"][1:]):
            points = row["coords"][i:j + 1]
            a, b = row["nodes"][i], row["nodes"][j]
            length = sum(haversine(*p, *q) for p, q in zip(points, points[1:]))
            pieces.setdefault(row["id"], []).append((len(edges), a, b))
            edges.append((node(a, points[0]), node(b, points[-1]), length, road_class, bits, speed,
                          name_ids[name], points[1:-1]))

    return nodes, edges, names, resolve_restrictions(edges, pieces, restrictions)


def resolve_restrictions(edges, pieces, restrictions):
    """Map OpenStreetMap turn restrictions onto sequences of directed edges (edge * 2 + reversed)."""
    # Every directed edge a car may leave a junction by.
    leaving = {}
    for parts in pieces.values():
        for edge, a, b in parts:
            if edges[edge][4] & FORWARD:
                leaving.setdefault(a, []).append((edge * 2, b))
            if edges[edge][4] & BACKWARD:
                leaving.setdefault(b, []).append((edge * 2 + 1, a))

    def ends_of(way):
        parts = pieces.get(way, [])
        return {n for _, a, b in parts for n in (a, b)}

    def walk(way, start, goal):
        """Directed pieces of one way leading from junction start to junction goal."""
        own = {e for e, _, _ in pieces.get(way, [])}
        for direction in (0, 1):
            path, at, seen = [], start, set()
            while at != goal and at not in seen:
                seen.add(at)
                step = [s for s in leaving.get(at, []) if s[0] // 2 in own and s[0] % 2 == direction]
                if not step:
                    break
                path.append(step[0][0])
                at = step[0][1]
            if at == goal and path:
                return path
        return None

    banned = set()
    for kind, source, via, target in restrictions:
        middle = []
        if via[0][0] == "node":
            first = last = via[0][1]
        else:
            # Via ways: find where each one joins the next, from the source to the target.
            at = next(iter(ends_of(source) & ends_of(via[0][1])), None)
            first = at
            following = [ref for _, ref in via[1:]] + [target]
            for (_, way), after in zip(via, following):
                joint = next((n for n in ends_of(way) & ends_of(after) if n != at), None)
                part = None if at is None or joint is None else walk(way, at, joint)
                if part is None:
                    at = None
                    break
                middle += part
                at = joint
            last = at
            if first is None or last is None:
                continue

        def arriving(way):
            return [edge * 2 + (a == first) for edge, a, b in pieces.get(way, []) if first in (a, b)]

        def departing(way):
            return [edge * 2 + (b == last) for edge, a, b in pieces.get(way, []) if last in (a, b)]

        targets = departing(target)
        if not targets:
            continue
        if kind == "only":
            banned_out = [d for d, _ in leaving.get(last, []) if d not in targets]
        else:
            banned_out = targets
        for i in arriving(source):
            for out in banned_out:
                # Going back the way one came is judged only when the ban names that way.
                if out == i ^ 1 and source != target:
                    continue
                # "No U turn" on a single way must not also ban driving straight on.
                if kind == "no" and source == target and not middle and out != i ^ 1:
                    continue
                banned.add((i, *middle, out))
    return sorted(banned)


def sample(points, step):
    """Points every step metres along a polyline, both ends included, with their distances."""
    lengths = [0.0]
    for p, q in zip(points, points[1:]):
        lengths.append(lengths[-1] + haversine(*p, *q))
    total = lengths[-1]
    count = max(1, round(total / step))
    out, i = [], 1
    for k in range(count + 1):
        at = total * k / count
        while i < len(points) - 1 and lengths[i] < at:
            i += 1
        span = lengths[i] - lengths[i - 1]
        t = 0 if span == 0 else (at - lengths[i - 1]) / span
        (x1, y1), (x2, y2) = points[i - 1], points[i]
        out.append((at, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t))
    return out, total


def is_steep(points, height):
    """Does any stretch of the polyline climb or drop sharply? height(lat, lon) may return None."""
    marks, total = sample(points, 30.0)
    if total < SHORTEST:
        return False
    heights = [(at, height(lat, lon)) for at, lon, lat in marks]
    heights = [(at, h) for at, h in heights if h is not None]
    for i, (start, low) in enumerate(heights):
        # The first mark a full span further on, or the far end of a short road.
        later = next(((at, h) for at, h in heights[i + 1:] if at - start >= min(SPAN, total) - 1), None)
        if later and abs(later[1] - low) >= max(LEAST_DROP, STEEP_GRADE * (later[0] - start)):
            return True
    return False


def mark_steep(nodes, edges, height):
    """Adds STEEP to the edges that climb or drop sharply. Tunnels and bridges leave the ground."""
    marked = []
    for u, v, length, road_class, bits, speed, name, inner in edges:
        if not bits & (TUNNEL | BRIDGE) and length >= SHORTEST:
            if is_steep([nodes[u], *inner, nodes[v]], height):
                bits |= STEEP
        marked.append((u, v, length, road_class, bits, speed, name, inner))
    return marked


def signalled_nodes(nodes, signals):
    """Indices of the nodes that a traffic light controls."""
    if not signals:
        return []
    scale = math.cos(math.radians(31.5))
    tree = cKDTree([(lat * 111195, lon * scale * 111195) for lon, lat in nodes])
    found = set()
    for element in signals:
        near = (element["lat"] * 111195, element["lon"] * scale * 111195)
        found.update(tree.query_ball_point(near, SIGNAL_REACH))
    return sorted(int(i) for i in found)


def largest_component(nodes, edges, restrictions):
    """Drop islands and one-way traps so every snapped point can reach every other."""
    source, target = [], []
    for u, v, _, _, bits, *_ in edges:
        if bits & FORWARD:
            source.append(u)
            target.append(v)
        if bits & BACKWARD:
            source.append(v)
            target.append(u)
    matrix = coo_matrix((np.ones(len(source)), (source, target)), shape=(len(nodes), len(nodes)))
    _, labels = connected_components(matrix, directed=True, connection="strong")
    main = np.bincount(labels).argmax()

    node_map = np.full(len(nodes), -1)
    kept_nodes = [p for i, p in enumerate(nodes) if labels[i] == main]
    node_map[labels == main] = np.arange(len(kept_nodes))
    edge_map, kept_edges = {}, []
    for i, (u, v, *rest) in enumerate(edges):
        if node_map[u] >= 0 and node_map[v] >= 0:
            edge_map[i] = len(kept_edges)
            kept_edges.append((int(node_map[u]), int(node_map[v]), *rest))
    kept_restrictions = [
        tuple(edge_map[d // 2] * 2 + d % 2 for d in ban)
        for ban in restrictions if all(d // 2 in edge_map for d in ban)
    ]
    return kept_nodes, kept_edges, kept_restrictions


def micro(value):
    return int(round(value * 1_000_000))


def write_graph(path, nodes, edges, names, restrictions, signals=()):
    out = bytearray(MAGIC)
    out += struct.pack(">iiii", len(nodes), len(edges), len(names), len(restrictions))
    for name in names:
        encoded = name.encode("utf-8")
        out += struct.pack(">H", len(encoded)) + encoded
    for lon, lat in nodes:
        out += struct.pack(">ii", micro(lat), micro(lon))
    for u, v, length, road_class, bits, speed, name, inner in edges:
        out += struct.pack(">iifBBBiH", u, v, length, road_class, bits, speed, name, len(inner))
        for lon, lat in inner:
            out += struct.pack(">ii", micro(lat), micro(lon))
    for ban in restrictions:
        out += struct.pack(f">B{len(ban)}i", len(ban), *ban)
    out += struct.pack(f">i{len(signals)}i", len(signals), *signals)
    with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as stream:
        stream.write(out)


def build_places(localities, places, nodes, edges, names):
    """Rows of (name, alternative name, kind, lat, lon, area)."""
    towns = []
    for row in localities:
        if name := arabic_name(row["names"]):
            towns.append((name, other_name(row["names"], name), row["lat"], row["lon"]))
    tree = cKDTree([(lat, lon) for _, _, lat, lon in towns])

    def area_of(lat, lon):
        return towns[tree.query((lat, lon))[1]][0]

    rows = [(name, alt, "locality", lat, lon, "") for name, alt, lat, lon in towns]

    for row in places:
        name = arabic_name(row["names"])
        if name:
            lat, lon = row["lat"], row["lon"]
            rows.append((name, other_name(row["names"], name), REST_CATEGORIES.get(row["category"], "poi"),
                         lat, lon, area_of(lat, lon)))

    streets = {}
    for u, v, _, _, _, _, name, _ in edges:
        if name and ARABIC.search(names[name]):
            lon, lat = nodes[u]
            streets.setdefault((names[name], area_of(lat, lon)), (lat, lon))
    rows += [(name, "", "street", lat, lon, area) for (name, area), (lat, lon) in streets.items()]
    return sorted(set(rows))


def write_places(path, rows):
    text = "".join(f"{n}\t{a}\t{k}\t{lat:.6f}\t{lon:.6f}\t{area}\n" for n, a, k, lat, lon, area in rows)
    with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as stream:
        stream.write(text.encode("utf-8"))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--raw", type=Path, default=Path("build/raw"))
    parser.add_argument("--out", type=Path, default=Path("../data"))
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    rows = osm.road_rows(osm.load(args.raw / "roads.json"))
    bans = osm.turn_restrictions(osm.load(args.raw / "restrictions.json"))
    nodes, edges, names, restrictions = build_graph(rows, bans)
    nodes, edges, restrictions = largest_component(nodes, edges, restrictions)
    edges = mark_steep(nodes, edges, Elevation(args.raw / "dem").height)
    signals = signalled_nodes(nodes, osm.load(args.raw / "signals.json"))
    write_graph(args.out / "jordan.srg", nodes, edges, names, restrictions, signals)
    print(f"steep edges: {sum(bool(e[4] & STEEP) for e in edges)}, signalled nodes: {len(signals)}")
    print(f"graph: {len(nodes)} nodes, {len(edges)} edges, {len(restrictions)} turn bans, "
          f"{sum(bool(e[4] & TUNNEL) for e in edges)} tunnel or covered edges, "
          f"{sum(bool(e[4] & ROUNDABOUT) for e in edges)} roundabout edges, {sum(len(b) > 2 for b in restrictions)} multi step bans")

    localities, found = osm.place_rows(osm.load(args.raw / "places.json"))
    places = build_places(localities, found, nodes, edges, names)
    write_places(args.out / "places.srp", places)
    print(f"places: {len(places)}")


if __name__ == "__main__":
    main()
