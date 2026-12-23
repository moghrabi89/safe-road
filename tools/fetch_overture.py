"""Download the Jordan subset of Overture Maps (free, anonymous S3 access)."""

import argparse
from pathlib import Path

import pyarrow as pa
import pyarrow.compute as pc
import pyarrow.dataset as ds
import pyarrow.fs as fs
import pyarrow.parquet as pq
import shapely

BUCKET = "overturemaps-us-west-2/release"
# Bounding box around Jordan; the exact border polygon is applied afterwards.
WEST, SOUTH, EAST, NORTH = 34.85, 29.15, 39.35, 33.42


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release", default="2026-12-16.0")
    parser.add_argument("--out", type=Path, default=Path("build/raw"))
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)

    s3 = fs.S3FileSystem(anonymous=True, region="us-west-2")
    in_box = (
        (pc.field("bbox", "xmin") < EAST) & (pc.field("bbox", "xmax") > WEST)
        & (pc.field("bbox", "ymin") < NORTH) & (pc.field("bbox", "ymax") > SOUTH)
    )

    def read(path, columns, extra=None):
        data = ds.dataset(f"{BUCKET}/{args.release}/{path}", filesystem=s3, format="parquet")
        return data.to_table(columns=columns, filter=in_box if extra is None else in_box & extra)

    print("border ...", flush=True)
    area = read(
        "theme=divisions/type=division_area",
        ["geometry", "class"],
        (pc.field("country") == "JO") & (pc.field("subtype") == "country"),
    ).to_pylist()
    border = shapely.from_wkb(next(r["geometry"] for r in area if r["class"] == "land"))
    shapely.prepare(border)

    def clip(table):
        geometry = shapely.from_wkb(table.column("geometry").to_numpy(zero_copy_only=False))
        return table.filter(pa.array(shapely.intersects(border, geometry)))

    print("roads ...", flush=True)
    roads = clip(read(
        "theme=transportation/type=segment",
        ["id", "names", "class", "connectors", "road_surface", "road_flags",
         "access_restrictions", "speed_limits", "prohibited_transitions", "geometry"],
        pc.field("subtype") == "road",
    ))
    pq.write_table(roads, args.out / "roads.parquet")

    print("localities ...", flush=True)
    divisions = read("theme=divisions/type=division", ["geometry", "names", "subtype"],
                     pc.field("country") == "JO")
    pq.write_table(divisions, args.out / "divisions.parquet")

    print("places ...", flush=True)
    places = clip(read("theme=places/type=place",
                       ["geometry", "names", "basic_category", "operating_status"],
                       pc.field("confidence") > 0.6))
    pq.write_table(places, args.out / "places.parquet")
    print(f"done: {roads.num_rows} road segments, {places.num_rows} places")


if __name__ == "__main__":
    main()
