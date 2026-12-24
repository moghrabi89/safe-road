"""Ground heights from the SRTM elevation tiles (public domain, served by AWS Open Data)."""

import gzip
import math
import urllib.request

import numpy as np

SOURCE = "https://s3.amazonaws.com/elevation-tiles-prod/skadi/{band}/{name}.hgt.gz"
VOID = -32768


def tile_name(lat, lon):
    return f"N{math.floor(lat):02d}E{math.floor(lon):03d}"


class Elevation:
    """Reads .hgt.gz tiles from a folder, downloading the missing ones."""

    def __init__(self, folder):
        self.folder = folder
        self.tiles = {}

    def tile(self, name):
        if name not in self.tiles:
            path = self.folder / f"{name}.hgt.gz"
            if not path.exists():
                self.folder.mkdir(parents=True, exist_ok=True)
                urllib.request.urlretrieve(SOURCE.format(band=name[:3], name=name), path)
            raw = np.frombuffer(gzip.decompress(path.read_bytes()), dtype=">i2")
            size = math.isqrt(raw.size)
            self.tiles[name] = raw.reshape(size, size)
        return self.tiles[name]

    def height(self, lat, lon):
        """Metres above sea level, interpolated; None where the survey has a hole."""
        data = self.tile(tile_name(lat, lon))
        last = data.shape[0] - 1
        y = (1 - (lat - math.floor(lat))) * last  # the first row is the northern edge
        x = (lon - math.floor(lon)) * last
        row, column = min(int(y), last - 1), min(int(x), last - 1)
        square = data[row:row + 2, column:column + 2].astype(float)
        if (square == VOID).any():
            return None
        dy, dx = y - row, x - column
        top = square[0, 0] * (1 - dx) + square[0, 1] * dx
        bottom = square[1, 0] * (1 - dx) + square[1, 1] * dx
        return float(top * (1 - dy) + bottom * dy)
