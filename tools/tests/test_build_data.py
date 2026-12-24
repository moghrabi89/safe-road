import gzip
import struct
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_data as bd  # noqa: E402
import osm  # noqa: E402

# A small street grid: node id -> (lon, lat).
NODES = {1: (35.90, 31.90), 2: (35.91, 31.90), 3: (35.92, 31.90),
         4: (35.91, 31.91), 5: (35.90, 31.91), 6: (35.91, 31.89)}


def rows(*ways):
    """ways: (id, node ids, tags) as Overpass would return them."""
    elements = [{"type": "node", "id": i, "lon": x, "lat": y} for i, (x, y) in NODES.items()]
    elements += [{"type": "way", "id": i, "nodes": n, "tags": {"highway": "residential"} | t}
                 for i, n, t in ways]
    return osm.road_rows(elements)


def restriction(kind, source, via, target):
    members = [{"role": "from", "type": "way", "ref": source}]
    members += [{"role": "via", "type": t, "ref": r} for t, r in via]
    members += [{"role": "to", "type": "way", "ref": target}]
    return osm.turn_restrictions([{"type": "relation", "tags": {"restriction": kind}, "members": members}])


class BuildDataTest(unittest.TestCase):
    def test_ways_are_cut_where_they_meet(self):
        nodes, edges, _, _ = bd.build_graph(rows((10, [1, 2, 3], {}), (11, [2, 4], {"tunnel": "yes"})))
        self.assertEqual(4, len(nodes))
        self.assertEqual([False, False, True], [bool(e[4] & bd.TUNNEL) for e in edges])
        self.assertAlmostEqual(944, edges[0][2], delta=5)

    def test_one_way_and_access_tags(self):
        both = {"highway": "residential"}
        self.assertEqual((True, True), osm.directions(both))
        self.assertEqual((True, False), osm.directions(both | {"oneway": "yes"}))
        self.assertEqual((False, True), osm.directions(both | {"oneway": "-1"}))
        self.assertEqual((True, False), osm.directions(both | {"junction": "roundabout"}))
        self.assertEqual((False, False), osm.directions(both | {"access": "private"}))
        self.assertEqual((True, True), osm.directions(both | {"access": "no", "motor_vehicle": "yes"}))

    def test_footways_and_closed_roads_are_skipped(self):
        ways = rows((10, [1, 2], {"highway": "footway"}), (11, [2, 3], {"access": "no"}))
        self.assertEqual([], bd.build_graph(ways)[1])

    def test_covered_passages_count_as_tunnels_and_roundabouts_are_tagged(self):
        edges = bd.build_graph(rows((10, [1, 2], {"covered": "yes", "junction": "roundabout"})))[1]
        self.assertTrue(edges[0][4] & bd.TUNNEL)
        self.assertTrue(edges[0][4] & bd.ROUNDABOUT)

    def test_no_turn_maps_to_directed_edges(self):
        ways = rows((10, [1, 2], {}), (11, [2, 4], {}))
        bans = restriction("no_left_turn", 10, [("node", 2)], 11)
        self.assertEqual([(0, 2)], bd.build_graph(ways, bans)[3])

    def test_only_turn_bans_every_other_exit(self):
        ways = rows((10, [1, 2], {}), (11, [2, 4], {}), (12, [2, 3], {}), (13, [2, 6], {}))
        bans = restriction("only_straight_on", 10, [("node", 2)], 12)
        self.assertEqual([(0, 2), (0, 6)], bd.build_graph(ways, bans)[3])

    def test_no_u_turn_on_a_way_keeps_straight_on(self):
        ways = rows((10, [1, 2, 3], {}), (11, [2, 4], {}))
        bans = restriction("no_u_turn", 10, [("node", 2)], 10)
        banned = bd.build_graph(ways, bans)[3]
        self.assertIn((0, 1), banned)
        self.assertNotIn((0, 2), banned)

    def test_ban_through_a_via_way_keeps_the_whole_sequence(self):
        ways = rows((10, [1, 2], {}), (11, [2, 4], {}), (12, [4, 5], {}))
        bans = restriction("no_u_turn", 10, [("way", 11)], 12)
        self.assertEqual([(0, 2, 4)], bd.build_graph(ways, bans)[3])

    def test_dead_one_way_traps_are_removed(self):
        ways = rows((10, [1, 2], {}), (11, [2, 3], {"oneway": "yes"}))
        nodes, edges, _, restrictions = bd.build_graph(ways)
        nodes, edges, _ = bd.largest_component(nodes, edges, restrictions)
        self.assertEqual((2, 1), (len(nodes), len(edges)))

    def test_places_keep_their_kind_and_unnamed_stops_are_kept(self):
        localities, places = osm.place_rows([
            {"type": "node", "lat": 31.9, "lon": 35.9, "tags": {"place": "suburb", "name": "عبدون"}},
            {"type": "way", "center": {"lat": 31.9, "lon": 35.9},
             "tags": {"amenity": "place_of_worship", "religion": "muslim"}},
            {"type": "node", "lat": 31.9, "lon": 35.9, "tags": {"amenity": "cafe"}},
            {"type": "node", "lat": 31.9, "lon": 35.9, "tags": {"amenity": "pharmacy", "name": "الشفاء"}},
        ])
        self.assertEqual(1, len(localities))
        kinds = [(p["names"]["ar"] or p["names"]["primary"], bd.REST_CATEGORIES[p["category"]]) for p in places]
        self.assertEqual([("مسجد", "mosque"), ("الشفاء", "pharmacy")], kinds)

    def test_steep_streets_are_found_and_noise_is_ignored(self):
        street = [(35.90, 31.90), (35.903, 31.90)]  # about 280 m, west to east
        slope = lambda lat, lon: (lon - 35.90) * 94400 * 0.15  # climbs 15 m every 100 m
        self.assertTrue(bd.is_steep(street, slope))
        self.assertFalse(bd.is_steep(street, lambda lat, lon: (lon - 35.90) * 94400 * 0.04))
        self.assertFalse(bd.is_steep([(35.90, 31.90), (35.9002, 31.90)], slope))  # too short to judge
        self.assertFalse(bd.is_steep(street, lambda lat, lon: None))

    def test_traffic_lights_mark_the_junctions_beside_them(self):
        nodes = [(35.90, 31.90), (35.91, 31.90)]
        self.assertEqual([0], bd.signalled_nodes(nodes, [{"lat": 31.9001, "lon": 35.90}]))
        self.assertEqual([], bd.signalled_nodes(nodes, []))

    def test_written_header_matches_content(self):
        nodes, edges, names, bans = bd.build_graph(rows((10, [1, 2], {})))
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "g.srg"
            bd.write_graph(path, nodes, edges, names, bans)
            data = gzip.decompress(path.read_bytes())
        self.assertEqual(bd.MAGIC, data[:4])
        self.assertEqual((2, 1, 1, 0), struct.unpack(">iiii", data[4:20]))


if __name__ == "__main__":
    unittest.main()
