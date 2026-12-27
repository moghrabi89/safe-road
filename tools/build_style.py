"""Writes the app's map style: familiar Google Maps like colours with soft 3D buildings."""
import json
from pathlib import Path

LAND, BLOCK, PARK, WOOD, WATER = "#F4F3F0", "#F1F0EC", "#CBEBC9", "#BCE3BE", "#9CCFF2"
ROAD, CASING, SHADE = "#FFFFFF", "#D5D8DE", "#6B7280"
HIGHWAY, HIGHWAY_CASING, MAIN, MAIN_CASING = "#FCD975", "#EDB24A", "#FDE9A9", "#EFC968"
INK, FONT, BOLD = "#565D66", ["Noto Sans Regular"], ["Noto Sans Bold"]
NAME = ["coalesce", ["get", "name:ar"], ["get", "name"]]


def layer(id, type, source_layer=None, filter=None, minzoom=None, paint=None, layout=None):
    result = {"id": id, "type": type}
    if source_layer:
        result.update({"source": "openmaptiles", "source-layer": source_layer})
    for key, value in (("filter", filter), ("minzoom", minzoom), ("paint", paint), ("layout", layout)):
        if value is not None:
            result[key] = value
    return result


def zoom(*stops):
    return ["interpolate", ["exponential", 1.5], ["zoom"], *stops]


def classes(*names):
    return ["match", ["get", "class"], list(names), True, False]


ROUND = {"line-cap": "round", "line-join": "round"}
TUNNEL = ["==", ["get", "brunnel"], "tunnel"]
OPEN = ["!=", ["get", "brunnel"], "tunnel"]

ROADS = [  # id, classes, width stops, fill, casing
    ("service", ("service", "track"), (13, 0.5, 16, 5, 19, 20), ROAD, CASING),
    ("minor", ("minor",), (12, 0.8, 16, 11, 19, 40), ROAD, CASING),
    ("medium", ("secondary", "tertiary"), (10, 1.2, 16, 13, 19, 46), ROAD, CASING),
    ("main", ("primary",), (7, 1, 16, 15, 19, 50), MAIN, MAIN_CASING),
    ("highway", ("trunk", "motorway"), (6, 1.2, 16, 16, 19, 54), HIGHWAY, HIGHWAY_CASING),
]

# OpenStreetMap place class: icon in the sprite and label colour. The names come from the
# map tiles, which volunteers survey; the business list bundled for search is far less reliable.
PLACES = {
    "restaurant": ("restaurant", "#B4610A"), "fast_food": ("fast_food", "#B4610A"), "cafe": ("cafe", "#B4610A"),
    "shop": ("shop", "#3F5FB8"), "grocery": ("grocery", "#3F5FB8"), "bank": ("bank", "#3F5FB8"),
    "lodging": ("lodging", "#8A4FA8"), "place_of_worship": ("place_of_worship", "#6D5446"),
    "school": ("school", "#6D5446"), "college": ("college", "#6D5446"),
    "town_hall": ("town_hall", "#6D5446"), "library": ("library", "#6D5446"),
    "hospital": ("hospital", "#B3372A"), "pharmacy": ("pharmacy", "#B3372A"),
    "park": ("park", "#3C7D2A"), "fuel": ("fuel", "#1F6FB2"), "parking": ("parking", "#1F6FB2"),
}
EARLY = ["place_of_worship", "hospital", "fuel", "college", "park", "town_hall"]


def by_class(index, default):
    pairs = [value for kind, look in PLACES.items() for value in (kind, look[index])]
    return ["match", ["get", "class"], *pairs, default]


def place_layer(id, classes_shown, minzoom):
    # Muslim places of worship get the crescent rather than the generic symbol.
    icon = ["match", ["get", "subclass"], "muslim", "religious_muslim", "christian", "religious_christian",
            by_class(0, "dot_11")]
    return layer(id, "symbol", "poi", ["all", classes(*classes_shown), ["has", "name"]], minzoom,
                 {"text-color": by_class(1, INK), "text-halo-color": "#FFFFFF", "text-halo-width": 1.8},
                 {"icon-image": icon, "icon-size": 0.95, "text-field": NAME, "text-font": BOLD,
                  "text-size": 11.5, "text-anchor": "top", "text-offset": [0, 1.0], "text-max-width": 8,
                  "text-optional": True, "icon-padding": 6, "symbol-sort-key": ["get", "rank"]})


def style():
    layers = [
        layer("background", "background", paint={"background-color": LAND}),
        layer("residential", "fill", "landuse", classes("residential", "commercial", "retail"),
              paint={"fill-color": BLOCK}),
        layer("grounds", "fill", "landuse", classes("school", "university", "cemetery"),
              paint={"fill-color": "#E9E9EF"}),
        layer("medical", "fill", "landuse", classes("hospital"), paint={"fill-color": "#FBE4E4"}),
        layer("grass", "fill", "landcover", classes("grass"), paint={"fill-color": PARK}),
        layer("wood", "fill", "landcover", classes("wood"), paint={"fill-color": WOOD}),
        layer("park", "fill", "park", paint={"fill-color": PARK, "fill-opacity": 0.8}),
        layer("water", "fill", "water", paint={"fill-color": WATER}),
        layer("waterway", "line", "waterway", paint={"line-color": WATER, "line-width": 2}),
    ]
    # A soft shadow under every road lifts it off the ground.
    for id, names, width, _, _ in ROADS[1:]:
        layers.append(layer(f"{id}-shadow", "line", "transportation", ["all", classes(*names), OPEN], 14,
                            {"line-color": SHADE, "line-opacity": 0.22, "line-blur": 6,
                             "line-width": zoom(*[v if i % 2 == 0 else v * 1.35 for i, v in enumerate(width)]),
                             "line-translate": [0, 3]}, ROUND))
    for id, names, width, _, casing in ROADS:
        layers.append(layer(f"{id}-casing", "line", "transportation", ["all", classes(*names), OPEN], 13,
                            {"line-color": casing,
                             "line-width": zoom(*[v if i % 2 == 0 else v * 1.18 + 1 for i, v in enumerate(width)])},
                            ROUND))
    for id, names, width, fill, _ in ROADS:
        layers.append(layer(id, "line", "transportation", ["all", classes(*names), OPEN],
                            paint={"line-color": fill, "line-width": zoom(*width)}, layout=ROUND))
    layers += [
        layer("tunnel", "line", "transportation",
              ["all", TUNNEL, classes("motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service")],
              paint={"line-color": "#B9BCC4", "line-width": zoom(10, 1, 16, 10, 19, 36),
                     "line-dasharray": [1.2, 0.8], "line-opacity": 0.45}),
        layer("path", "line", "transportation", classes("path"), 15,
              {"line-color": "#CFC5B8", "line-width": 1.5, "line-dasharray": [2, 2]}),
        layer("building-shadow", "fill", "building", minzoom=15,
              paint={"fill-color": SHADE, "fill-opacity": 0.20, "fill-translate": [7, 7]}),
        layer("building-3d", "fill-extrusion", "building", minzoom=14.5, paint={
            "fill-extrusion-color": ["interpolate", ["linear"], ["coalesce", ["get", "render_height"], 6],
                                     0, "#EDEBE7", 14, "#E6E7EC", 60, "#D7DCE6"],
            "fill-extrusion-height": ["interpolate", ["linear"], ["zoom"], 14.5, 0, 15.5,
                                      ["*", 1.5, ["max", ["coalesce", ["get", "render_height"], 6], 6]]],
            "fill-extrusion-opacity": 0.94,
            "fill-extrusion-vertical-gradient": True,
        }),
        layer("street-names", "symbol", "transportation_name", minzoom=14,
              paint={"text-color": INK, "text-halo-color": "#FFFFFF", "text-halo-width": 2.2},
              layout={"symbol-placement": "line", "text-field": NAME, "text-font": BOLD,
                      "text-size": zoom(14, 11, 18, 15), "symbol-spacing": 350}),
        layer("places", "symbol", "place", classes("city", "town", "suburb", "neighbourhood", "quarter", "village"),
              paint={"text-color": "#33454D", "text-halo-color": "#FFFFFF", "text-halo-width": 2},
              layout={"text-field": NAME, "text-font": BOLD, "text-size": zoom(8, 11, 14, 17), "text-max-width": 8}),
        place_layer("places-main", EARLY, 14),
        place_layer("places-near", [k for k in PLACES if k not in EARLY], 15.5),
    ]
    return {
        "version": 8,
        "name": "Safe Road Soft",
        "sources": {
            "openmaptiles": {"type": "vector", "url": "https://tiles.openfreemap.org/planet"},
        },
        "sprite": "https://tiles.openfreemap.org/sprites/ofm_f384/ofm",
        "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
        "light": {"anchor": "viewport", "color": "#FFFFFF", "intensity": 0.22, "position": [1.3, 210, 35]},
        "layers": layers,
    }


# Night driving: the same map with every colour turned calm and dim. No pure black, and
# the labels stay clearly readable.
NIGHT = {
    LAND: "#182230", BLOCK: "#1B2634", PARK: "#1C3330", WOOD: "#1A302C", WATER: "#10314A",
    ROAD: "#3A475A", CASING: "#222D3C", SHADE: "#05090F", HIGHWAY: "#8A7442", HIGHWAY_CASING: "#4F4329",
    MAIN: "#6C6247", MAIN_CASING: "#403A2B", INK: "#C3CDD9",
    "#E9E9EF": "#202B3B", "#FBE4E4": "#33242B", "#B9BCC4": "#4A5566", "#CFC5B8": "#4E5666",
    "#EDEBE7": "#253142", "#E6E7EC": "#2A3749", "#D7DCE6": "#324156", "#33454D": "#D5DEE8",
    "#FFFFFF": "#111A26",
    "#B4610A": "#E3A766", "#3F5FB8": "#93AEEB", "#8A4FA8": "#C9A0DE", "#6D5446": "#C9B2A4",
    "#B3372A": "#EC9A91", "#3C7D2A": "#92CB84", "#1F6FB2": "#86BFEA",
}


def night():
    def dim(value):
        if isinstance(value, str):
            return NIGHT.get(value, value)
        if isinstance(value, list):
            return [dim(item) for item in value]
        if isinstance(value, dict):
            return {key: dim(item) for key, item in value.items()}
        return value

    result = style()
    result["name"] = "Safe Road Night"
    for item in result["layers"]:
        if "paint" in item:
            item["paint"] = dim(item["paint"])
    result["light"]["intensity"] = 0.12
    return result


if __name__ == "__main__":
    assets = Path(__file__).resolve().parent.parent / "android/src/main/assets"
    for name, content in (("soft_style.json", style()), ("soft_style_night.json", night())):
        (assets / name).write_text(json.dumps(content, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"wrote {assets / name}")
