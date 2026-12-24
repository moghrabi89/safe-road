"""Writes the app's own soft 3D map style (OpenMapTiles schema, served by OpenFreeMap)."""
import json
from pathlib import Path

LAND, BLOCK, PARK, WOOD, WATER = "#EEF1EA", "#E7E4DD", "#BFE6C2", "#AEDBB6", "#A9D8F2"
ROAD, CASING, SHADE = "#FFFFFF", "#DCD3C7", "#8C7B66"
MAIN, MAIN_CASING = "#F6DCC4", "#E6C2A2"
INK, FONT, BOLD = "#4A5A63", ["Noto Sans Regular"], ["Noto Sans Bold"]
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
    ("medium", ("secondary", "tertiary"), (10, 1, 16, 13, 19, 46), "#FFF8EF", CASING),
    ("main", ("primary", "trunk", "motorway"), (7, 0.8, 16, 15, 19, 52), MAIN, MAIN_CASING),
]


def style():
    layers = [
        layer("background", "background", paint={"background-color": LAND}),
        layer("residential", "fill", "landuse", classes("residential", "commercial", "retail"),
              paint={"fill-color": BLOCK}),
        layer("grounds", "fill", "landuse", classes("school", "hospital", "university", "cemetery"),
              paint={"fill-color": "#E6E0EE"}),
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
              paint={"line-color": "#B7A9C9", "line-width": zoom(10, 1, 16, 10, 19, 36),
                     "line-dasharray": [1.2, 0.8], "line-opacity": 0.45}),
        layer("path", "line", "transportation", classes("path"), 15,
              {"line-color": "#CFC5B8", "line-width": 1.5, "line-dasharray": [2, 2]}),
        layer("building-shadow", "fill", "building", minzoom=15,
              paint={"fill-color": SHADE, "fill-opacity": 0.20, "fill-translate": [7, 7]}),
        layer("building-3d", "fill-extrusion", "building", minzoom=14.5, paint={
            # The tiles merge neighbouring buildings, so height is the only thing to colour by.
            "fill-extrusion-color": ["interpolate", ["linear"], ["coalesce", ["get", "render_height"], 6],
                                     0, "#FFE8D1", 8, "#FFE3C8", 14, "#DED3F6", 24, "#CCE1F8", 60, "#C4EADF"],
            "fill-extrusion-height": ["interpolate", ["linear"], ["zoom"], 14.5, 0, 15.5,
                                      ["*", 1.5, ["max", ["coalesce", ["get", "render_height"], 6], 6]]],
            "fill-extrusion-opacity": 0.94,
            "fill-extrusion-vertical-gradient": True,
        }),
        layer("landmarks", "symbol", "poi",
              classes("place_of_worship", "hospital", "pharmacy", "fuel", "park"), 16,
              {"text-color": "#2F7D74", "text-halo-color": "#FFFFFF", "text-halo-width": 2},
              {"text-field": NAME, "text-font": FONT, "text-size": 12, "text-max-width": 8}),
        layer("street-names", "symbol", "transportation_name", minzoom=14,
              paint={"text-color": INK, "text-halo-color": "#FFFFFF", "text-halo-width": 2.2},
              layout={"symbol-placement": "line", "text-field": NAME, "text-font": BOLD,
                      "text-size": zoom(14, 11, 18, 15), "symbol-spacing": 350}),
        layer("places", "symbol", "place", classes("city", "town", "suburb", "neighbourhood", "quarter", "village"),
              paint={"text-color": "#33454D", "text-halo-color": "#FFFFFF", "text-halo-width": 2},
              layout={"text-field": NAME, "text-font": BOLD, "text-size": zoom(8, 11, 14, 17), "text-max-width": 8}),
    ]
    return {
        "version": 8,
        "name": "Safe Road Soft",
        "sources": {"openmaptiles": {"type": "vector", "url": "https://tiles.openfreemap.org/planet"}},
        "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
        "light": {"anchor": "viewport", "color": "#FFFFFF", "intensity": 0.22, "position": [1.3, 210, 35]},
        "layers": layers,
    }


if __name__ == "__main__":
    target = Path(__file__).resolve().parent.parent / "android/src/main/assets/soft_style.json"
    target.write_text(json.dumps(style(), ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"wrote {target}")
