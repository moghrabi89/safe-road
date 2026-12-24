"""Download Jordan from OpenStreetMap through the Overpass API (free, no key).

Writes roads.json, restrictions.json and places.json to --out. build_data.py reads them.
Data (c) OpenStreetMap contributors, ODbL 1.0.
"""

import argparse
import json
import time
import urllib.parse
import urllib.request
from pathlib import Path

# Public Overpass servers, tried in order. All serve the OpenStreetMap database.
SERVERS = [
    "https://overpass-api.de/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
]
USER_AGENT = "safe-road-data-build/1.4"

DRIVABLE = "^(motorway|trunk|primary|secondary|tertiary)(_link)?$|^(unclassified|residential|living_street|service|track|road)$"
HEADER = '[out:json][timeout:900][maxsize:1073741824];area["ISO3166-1"="JO"]["admin_level"="2"]->.jo;'
QUERIES = {
    "roads": f'way["highway"~"{DRIVABLE}"](area.jo);out body qt;>;out skel qt;',
    "restrictions": 'relation["type"="restriction"](area.jo);out body;',
    "signals": 'node["highway"="traffic_signals"](area.jo);out body qt;',
    "places": (
        '(nwr["place"~"^(city|town|village|hamlet|suburb|neighbourhood|quarter)$"]["name"](area.jo);'
        'nwr["amenity"]["name"](area.jo);nwr["shop"]["name"](area.jo);nwr["office"]["name"](area.jo);'
        'nwr["tourism"]["name"](area.jo);nwr["historic"]["name"](area.jo);nwr["leisure"]["name"](area.jo);'
        'nwr["amenity"~"^(parking|fuel|place_of_worship)$"](area.jo););out tags center qt;'
    ),
}


def download(query):
    body = urllib.parse.urlencode({"data": HEADER + query}).encode()
    failure = None
    for attempt in range(2):
        for server in SERVERS:
            try:
                request = urllib.request.Request(server, body, {"User-Agent": USER_AGENT})
                with urllib.request.urlopen(request, timeout=960) as response:
                    result = json.load(response)
                # A "remark" means the server stopped early and the data is incomplete.
                if result.get("elements") and "remark" not in result:
                    return result
                failure = result.get("remark", "empty result")
            except (OSError, ValueError) as error:
                failure = error
            print(f"  {server}: {failure}", flush=True)
        time.sleep(60 * (attempt + 1))
    raise SystemExit(f"every Overpass server failed: {failure}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("build/raw"))
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    for name, query in QUERIES.items():
        print(f"{name} ...", flush=True)
        result = download(query)
        (args.out / f"{name}.json").write_text(json.dumps(result), encoding="utf-8")
        print(f"  {len(result['elements'])} elements, data of {result['osm3s']['timestamp_osm_base']}", flush=True)


if __name__ == "__main__":
    main()
