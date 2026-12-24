"""Turn the raw Overture extract into the two compact files used by the app and server.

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
import pyarrow.parquet as pq
import shapely
from scipy.sparse import coo_matrix
from scipy.sparse.csgraph import connected_components
from scipy.spatial import cKDTree

MAGIC = b"SRG2"

CLASSES = {
    "motorway": 0, "trunk": 1, "primary": 2, "secondary": 3, "tertiary": 4,
    "unclassified": 5, "residential": 6, "living_street": 7, "service": 8,
    "track": 9, "unknown": 10,
}
DEFAULT_SPEED = {0: 100, 1: 80, 2: 60, 3: 50, 4: 40, 5: 35, 6: 30, 7: 15, 8: 15, 9: 15, 10: 20}

FORWARD, BACKWARD, TUNNEL, BRIDGE, LINK, UNPAVED, ROUNDABOUT = 1, 2, 4, 8, 16, 32, 64
CLOSED_FLAGS = {"is_under_construction", "is_abandoned", "is_indoor"}
CAR_MODES = {"motor_vehicle", "car", "vehicle"}
UNPAVED_SURFACES = {"unpaved", "gravel", "dirt"}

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
    if not names:
        return ""
    common = dict(names.get("common") or [])
    return clean(common.get("ar") or names.get("primary") or "")


def other_name(names, chosen):
    if not names:
        return ""
    common = dict(names.get("common") or [])
    for candidate in (common.get("en"), names.get("primary")):
        if candidate and clean(candidate) != chosen:
            return clean(candidate)
    return ""


def clean(text):
    return " ".join(text.split())[:120]


def overlaps(rule, start, end):
    """Does a linearly referenced rule touch the [start, end] part of a segment?"""
    between = rule.get("between")
    if not between:
        return True
    return between[0] < end - 1e-9 and between[1] > start + 1e-9


def direction_bits(access_restrictions, start, end):
    """Which travel directions a private car may use."""
    allowed = FORWARD | BACKWARD
    rules = [r for r in access_restrictions or [] if overlaps(r, start, end)]
    # Denials first, then explicit permissions override them.
    for wanted in ("denied", "allowed"):
        for rule in rules:
            kind = rule.get("access_type")
            if (kind == "denied") != (wanted == "denied"):
                continue
            when = rule.get("when") or {}
            modes = set(when.get("mode") or [])
            if modes and not modes & CAR_MODES:
                continue
            # Time windows, vehicle dimensions and private-only permissions are not granted.
            if wanted == "allowed" and (when.get("during") or when.get("recognized")
                                        or when.get("using") or when.get("vehicle")):
                continue
            if wanted == "denied" and (when.get("during") or when.get("vehicle")):
                continue
            heading = when.get("heading")
            bits = {"forward": FORWARD, "backward": BACKWARD}.get(heading, FORWARD | BACKWARD)
            allowed = allowed & ~bits if wanted == "denied" else allowed | bits
    return allowed


def road_bits(row, start, end):
    """Flags of one piece of a segment, or None when the piece is not drivable."""
    bits = 0
    for rule in row["road_flags"] or []:
        if not overlaps(rule, start, end):
            continue
        values = set(rule.get("values") or [])
        if values & CLOSED_FLAGS:
            return None
        # Covered passages feel as enclosed as tunnels, so they are treated alike.
        bits |= TUNNEL if values & {"is_tunnel", "is_covered"} else 0
        bits |= BRIDGE if "is_bridge" in values else 0
        bits |= LINK if "is_link" in values else 0
    for rule in row["road_surface"] or []:
        if overlaps(rule, start, end) and rule.get("value") in UNPAVED_SURFACES:
            bits |= UNPAVED
    directions = direction_bits(row["access_restrictions"], start, end)
    return bits | directions if directions else None


def speed_of(row, road_class):
    for rule in row["speed_limits"] or []:
        limit = rule.get("max_speed")
        if limit and limit.get("value"):
            value = limit["value"] * (1.609 if limit.get("unit") == "mph" else 1)
            # Drivers rarely hold the legal limit inside towns.
            return max(10, min(120, round(value * 0.85)))
    return DEFAULT_SPEED[road_class]


def split_segment(coords, connectors):
    """Cut a polyline at its connectors. Yields (from_id, to_id, start, end, points)."""
    lengths = [0.0]
    for (x1, y1), (x2, y2) in zip(coords, coords[1:]):
        lengths.append(lengths[-1] + haversine(x1, y1, x2, y2))
    total = lengths[-1]
    if total <= 0:
        return

    def point_at(distance):
        for i in range(1, len(coords)):
            if lengths[i] >= distance:
                span = lengths[i] - lengths[i - 1]
                t = 0 if span == 0 else (distance - lengths[i - 1]) / span
                (x1, y1), (x2, y2) = coords[i - 1], coords[i]
                return (x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)
        return coords[-1]

    ordered = sorted(connectors, key=lambda c: c["at"])
    for a, b in zip(ordered, ordered[1:]):
        start, end = a["at"] * total, b["at"] * total
        inner = [p for p, d in zip(coords, lengths) if start + 0.05 < d < end - 0.05]
        yield a["connector_id"], b["connector_id"], a["at"], b["at"], [point_at(start), *inner, point_at(end)]


def build_graph(rows):
    """rows: iterable of road dicts. Returns nodes, edges, names and turn restrictions."""
    node_ids, nodes = {}, []
    names, name_ids = [""], {"": 0}
    edges, pieces, pending = [], {}, []

    def node(connector, point):
        if connector not in node_ids:
            node_ids[connector] = len(nodes)
            nodes.append(point)
        return node_ids[connector]

    for row in rows:
        road_class = CLASSES.get(row["class"])
        if road_class is None or not row["connectors"]:
            continue
        name = arabic_name(row["names"])
        if name not in name_ids:
            name_ids[name] = len(names)
            names.append(name)
        coords = list(shapely.from_wkb(row["geometry"]).coords)
        for a, b, start, end, points in split_segment(coords, row["connectors"]):
            bits = road_bits(row, start, end)
            if bits is None:
                continue
            u, v = node(a, points[0]), node(b, points[-1])
            length = sum(haversine(*p, *q) for p, q in zip(points, points[1:]))
            pieces.setdefault(row["id"], []).append((len(edges), a, b))
            edges.append((u, v, length, road_class, bits, speed_of(row, road_class),
                          name_ids[name], points[1:-1]))
        for rule in row["prohibited_transitions"] or []:
            pending.append((row["id"], rule))

    return nodes, edges, names, resolve_restrictions(pieces, pending)


def resolve_restrictions(pieces, pending):
    """Map segment level turn bans onto sequences of directed edges (edge * 2 + reversed)."""
    # For every segment: the pieces that start at a connector, in travel direction.
    leaving = {}
    for segment_id, parts in pieces.items():
        table = leaving.setdefault(segment_id, {})
        for edge, a, b in parts:
            table.setdefault(a, []).append((edge * 2, b))
            table.setdefault(b, []).append((edge * 2 + 1, a))

    def walk(segment_id, start, goal):
        """Directed pieces of one segment leading from connector start to connector goal."""
        for direction in (0, 1):
            path, at, seen = [], start, set()
            while at != goal and at not in seen:
                seen.add(at)
                step = [s for s in leaving.get(segment_id, {}).get(at, []) if s[0] % 2 == direction]
                if not step:
                    break
                path.append(step[0][0])
                at = step[0][1]
            if at == goal and path:
                return path
        return None

    banned = set()
    for segment_id, rule in pending:
        sequence = rule.get("sequence") or []
        when = rule.get("when") or {}
        if not sequence or when.get("during") or when.get("mode") or when.get("vehicle"):
            continue  # time and vehicle dependent bans are not modelled
        first = sequence[0]["connector_id"]
        arrivals = []
        for edge, a, b in pieces.get(segment_id, []):
            if b == first and when.get("heading") != "backward":
                arrivals.append(edge * 2)
            if a == first and when.get("heading") != "forward":
                arrivals.append(edge * 2 + 1)

        middle = []
        for current, following in zip(sequence, sequence[1:]):
            part = walk(current["segment_id"], current["connector_id"], following["connector_id"])
            if part is None:
                break
            middle += part
        else:
            last = sequence[-1]
            departures = []
            for edge, a, b in pieces.get(last["segment_id"], []):
                if a == last["connector_id"] and rule.get("final_heading") != "backward":
                    departures.append(edge * 2)
                if b == last["connector_id"] and rule.get("final_heading") != "forward":
                    departures.append(edge * 2 + 1)
            banned.update((i, *middle, o) for i in arrivals for o in departures)
    return sorted(banned)


def find_roundabouts(nodes, edges):
    """Indices of edges forming small, round, one way loops (the data does not tag them)."""
    one_way = [i for i, e in enumerate(edges) if (e[4] & (FORWARD | BACKWARD)) in (FORWARD, BACKWARD)]
    if not one_way:
        return set()
    ends = [(edges[i][0], edges[i][1]) if edges[i][4] & FORWARD else (edges[i][1], edges[i][0])
            for i in one_way]
    # Only short edges can belong to a roundabout.
    short = [(i, u, v) for i, (u, v) in zip(one_way, ends) if edges[i][2] < 120]
    if not short:
        return set()
    matrix = coo_matrix((np.ones(len(short)), ([u for _, u, _ in short], [v for _, _, v in short])),
                        shape=(len(nodes), len(nodes)))
    _, labels = connected_components(matrix, directed=True, connection="strong")
    loops = {}
    for i, u, v in short:
        if labels[u] == labels[v]:
            loops.setdefault(labels[u], []).append(i)

    found = set()
    for members in loops.values():
        points = []
        for i in members:
            u, v, *_, inner = edges[i]
            points += [nodes[u], *inner, nodes[v]]
        lon, lat = np.array(points).T
        x = (lon - lon.mean()) * 111195 * math.cos(math.radians(lat.mean()))
        y = (lat - lat.mean()) * 111195
        radius = np.hypot(x, y)
        length = sum(edges[i][2] for i in members)
        # A circle: every point about as far from the centre, and length close to 2 pi r.
        if (4 < radius.mean() < 80 and radius.std() < 0.22 * radius.mean()
                and 0.8 < length / (2 * math.pi * radius.mean()) < 1.25):
            found.update(members)
    return found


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


def write_graph(path, nodes, edges, names, restrictions):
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
    with open(path, "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as stream:
        stream.write(out)


def build_places(raw, nodes, edges, names):
    """Rows of (name, alternative name, kind, lat, lon, area)."""
    localities = []
    for row in pq.read_table(raw / "divisions.parquet").to_pylist():
        name = arabic_name(row["names"])
        if name and row["subtype"] in {"locality", "neighborhood", "macrohood", "microhood"}:
            point = shapely.from_wkb(row["geometry"])
            localities.append((name, other_name(row["names"], name), point.y, point.x))
    tree = cKDTree([(lat, lon) for _, _, lat, lon in localities])

    def area_of(lat, lon):
        return localities[tree.query((lat, lon))[1]][0]

    rows = [(name, alt, "locality", lat, lon, "") for name, alt, lat, lon in localities]

    for row in pq.read_table(raw / "places.parquet").to_pylist():
        name = arabic_name(row["names"])
        if not name or row["operating_status"] == "permanently_closed":
            continue
        point = shapely.from_wkb(row["geometry"])
        kind = REST_CATEGORIES.get(row["basic_category"], "poi")
        rows.append((name, other_name(row["names"], name), kind, point.y, point.x,
                     area_of(point.y, point.x)))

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

    table = pq.read_table(args.raw / "roads.parquet")
    rows = (row for batch in table.to_batches(20000) for row in batch.to_pylist())
    nodes, edges, names, restrictions = build_graph(rows)
    nodes, edges, restrictions = largest_component(nodes, edges, restrictions)
    roundabouts = find_roundabouts(nodes, edges)
    edges = [e[:4] + (e[4] | ROUNDABOUT,) + e[5:] if i in roundabouts else e for i, e in enumerate(edges)]
    write_graph(args.out / "jordan.srg", nodes, edges, names, restrictions)
    print(f"graph: {len(nodes)} nodes, {len(edges)} edges, {len(restrictions)} turn bans, "
          f"{sum(bool(e[4] & TUNNEL) for e in edges)} tunnel or covered edges, "
          f"{len(roundabouts)} roundabout edges, {sum(len(b) > 2 for b in restrictions)} multi step bans")

    places = build_places(args.raw, nodes, edges, names)
    write_places(args.out / "places.srp", places)
    print(f"places: {len(places)}")


if __name__ == "__main__":
    main()
