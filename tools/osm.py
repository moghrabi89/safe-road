"""Read the Overpass answers of fetch_osm.py into the rows build_data.py works on."""

import json

CLOSED = {"no", "private", "military", "agricultural", "forestry"}
UNPAVED_SURFACES = {"unpaved", "gravel", "dirt", "ground", "sand", "earth", "mud"}


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))["elements"]


def names_of(tags):
    return {"primary": tags.get("name"), "ar": tags.get("name:ar"), "en": tags.get("name:en")}


def directions(tags):
    """(forward, backward): which ways a private car may drive along the way."""
    # The most specific access key wins.
    access = next((tags[k] for k in ("motorcar", "motor_vehicle", "vehicle", "access") if k in tags), None)
    if access in CLOSED:
        return False, False
    oneway = tags.get("oneway")
    if oneway is None and (tags.get("junction") in ("roundabout", "circular") or tags["highway"] == "motorway"):
        oneway = "yes"
    if oneway in ("yes", "1", "true"):
        return True, False
    if oneway == "-1":
        return False, True
    return True, True


def speed_limit(tags):
    """The posted limit in km/h, or None."""
    value = tags.get("maxspeed", "").split()
    if not value or not value[0].isdigit():
        return None
    return int(value[0]) * (1.609 if value[-1] == "mph" else 1)


def road_rows(elements):
    """One row per drivable way, cut where it meets other ways."""
    coords = {e["id"]: (e["lon"], e["lat"]) for e in elements if e["type"] == "node"}
    ways = [e for e in elements if e["type"] == "way"]
    uses = {}
    for way in ways:
        for node in way["nodes"]:
            uses[node] = uses.get(node, 0) + 1

    rows = []
    for way in ways:
        tags = way.get("tags", {})
        nodes = [n for n in way["nodes"] if n in coords]
        if len(nodes) < 2:
            continue
        kind = tags.get("highway", "")
        link = kind.endswith("_link")
        forward, backward = directions(tags)
        rows.append({
            "id": way["id"],
            "class": "unknown" if kind == "road" else kind.removesuffix("_link"),
            "names": names_of(tags),
            "nodes": nodes,
            "coords": [coords[n] for n in nodes],
            "junctions": [i for i, n in enumerate(nodes) if uses[n] > 1 or i in (0, len(nodes) - 1)],
            "forward": forward,
            "backward": backward,
            # Covered passages feel as enclosed as tunnels, so they are treated alike.
            "tunnel": tags.get("tunnel", "no") != "no" or tags.get("covered") == "yes",
            "bridge": tags.get("bridge", "no") != "no",
            "link": link,
            "unpaved": tags.get("surface") in UNPAVED_SURFACES,
            "roundabout": tags.get("junction") in ("roundabout", "circular"),
            "speed_limit": speed_limit(tags),
        })
    return rows


def turn_restrictions(elements):
    """(kind, from way, via nodes or ways, to way) for every ban that applies to cars at all hours."""
    found = []
    for relation in elements:
        tags = relation.get("tags", {})
        kind = tags.get("restriction:motorcar") or tags.get("restriction", "")
        if not kind.startswith(("no_", "only_")) or "motorcar" in tags.get("except", ""):
            continue
        roles = {}
        for member in relation.get("members", []):
            roles.setdefault(member["role"], []).append((member["type"], member["ref"]))
        via = roles.get("via", [])
        for _, source in roles.get("from", []):
            for _, target in roles.get("to", []):
                if via:
                    found.append((kind.split("_")[0], source, via, target))
    return found


def shop_kind(tags):
    """The category build_data.py knows, or "other"."""
    amenity = tags.get("amenity")
    if amenity == "place_of_worship":
        return {"muslim": "muslim_place_of_worship", "christian": "christian_place_of_worship"}.get(
            tags.get("religion"), "other")
    direct = {
        "parking": "parking", "fuel": "gas_station", "cafe": "cafe", "restaurant": "restaurant",
        "fast_food": "fast_food_restaurant", "pharmacy": "pharmacy_and_drug_store", "hospital": "hospital",
        "clinic": "health_care", "doctors": "health_care", "dentist": "dental_clinic",
        "school": "elementary_school", "kindergarten": "preschool", "university": "college_university",
        "college": "college_university", "bank": "bank_or_credit_union", "library": "library",
        "townhall": "government_office",
    }
    if amenity in direct:
        return direct[amenity]
    if tags.get("leisure") in ("park", "garden"):
        return "park"
    if tags.get("office") == "government":
        return "government_office"
    if tags.get("tourism") == "hotel":
        return "hotel"
    return "shopping" if "shop" in tags else "other"


# Places worth stopping at even when nobody has named them.
UNNAMED = {"parking": "موقف سيارات", "gas_station": "محطة وقود", "muslim_place_of_worship": "مسجد"}
LOCALITIES = {"city", "town", "village", "hamlet", "suburb", "neighbourhood", "quarter"}


def place_rows(elements):
    """(localities, places): each a list of dicts with names, category, lat and lon."""
    localities, places = [], []
    for element in elements:
        tags = element.get("tags", {})
        point = element if "lat" in element else element.get("center")
        if not point:
            continue
        names = names_of(tags)
        row = {"names": names, "lat": point["lat"], "lon": point["lon"]}
        if tags.get("place") in LOCALITIES:
            localities.append(row)
            continue
        category = shop_kind(tags)
        if not (names["primary"] or names["ar"]):
            if category not in UNNAMED or tags.get("access") in CLOSED:
                continue
            row["names"] = {"ar": UNNAMED[category]}
        places.append(row | {"category": category})
    return localities, places
