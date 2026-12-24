import gzip
import math
import struct
import sys
import tempfile
import unittest
from pathlib import Path

import shapely

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_data as bd  # noqa: E402


def road(segment_id, coords, connectors, road_class="residential", **extra):
    return {
        "id": segment_id, "class": road_class, "names": None,
        "geometry": shapely.to_wkb(shapely.LineString(coords)),
        "connectors": [{"connector_id": c, "at": at} for c, at in connectors],
        "road_surface": None, "road_flags": None, "access_restrictions": None,
        "speed_limits": None, "prohibited_transitions": None, **extra,
    }


class BuildDataTest(unittest.TestCase):
    def test_segment_is_split_at_connectors_and_flags_follow_the_piece(self):
        rows = [road("s", [(35.9, 31.9), (35.92, 31.9)], [("a", 0), ("b", 0.5), ("c", 1)],
                     road_flags=[{"values": ["is_tunnel"], "between": [0.6, 0.9]}])]
        nodes, edges, _, _ = bd.build_graph(rows)
        self.assertEqual(3, len(nodes))
        self.assertEqual([False, True], [bool(e[4] & bd.TUNNEL) for e in edges])
        self.assertAlmostEqual(944, edges[0][2], delta=5)

    def test_one_way_and_mode_specific_denials(self):
        backward = [{"access_type": "denied", "when": {"heading": "backward"}, "between": None}]
        self.assertEqual(bd.FORWARD, bd.direction_bits(backward, 0, 1))
        walkers = [{"access_type": "denied", "when": {"mode": ["foot"]}, "between": None}]
        self.assertEqual(bd.FORWARD | bd.BACKWARD, bd.direction_bits(walkers, 0, 1))
        closed = [{"access_type": "denied", "when": None, "between": None}]
        self.assertEqual(0, bd.direction_bits(closed, 0, 1))

    def test_roads_under_construction_and_footways_are_skipped(self):
        rows = [
            road("s", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)],
                 road_flags=[{"values": ["is_under_construction"], "between": None}]),
            road("f", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)], road_class="footway"),
        ]
        self.assertEqual([], bd.build_graph(rows)[1])

    def test_turn_ban_maps_to_directed_edges(self):
        ban = [{"sequence": [{"connector_id": "b", "segment_id": "two"}],
                "final_heading": "forward", "when": {"heading": "forward"}}]
        rows = [
            road("one", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)], prohibited_transitions=ban),
            road("two", [(35.91, 31.9), (35.91, 31.91)], [("b", 0), ("c", 1)]),
        ]
        self.assertEqual([(0, 2)], bd.build_graph(rows)[3])

    def test_dead_one_way_traps_are_removed(self):
        one_way = [{"access_type": "denied", "when": {"heading": "backward"}, "between": None}]
        rows = [
            road("main", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)]),
            road("trap", [(35.91, 31.9), (35.92, 31.9)], [("b", 0), ("c", 1)], access_restrictions=one_way),
        ]
        nodes, edges, _, restrictions = bd.build_graph(rows)
        nodes, edges, _ = bd.largest_component(nodes, edges, restrictions)
        self.assertEqual((2, 1), (len(nodes), len(edges)))

    def test_covered_passages_count_as_tunnels(self):
        rows = [road("s", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)],
                     road_flags=[{"values": ["is_covered"], "between": None}])]
        self.assertTrue(bd.build_graph(rows)[1][0][4] & bd.TUNNEL)

    def test_multi_step_turn_ban_keeps_the_whole_sequence(self):
        ban = [{"sequence": [{"connector_id": "b", "segment_id": "two"},
                             {"connector_id": "c", "segment_id": "three"}],
                "final_heading": "forward", "when": {"heading": "forward"}}]
        rows = [
            road("one", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)], prohibited_transitions=ban),
            road("two", [(35.91, 31.9), (35.91, 31.91)], [("b", 0), ("c", 1)]),
            road("three", [(35.91, 31.91), (35.9, 31.91)], [("c", 0), ("d", 1)]),
        ]
        self.assertEqual([(0, 2, 4)], bd.build_graph(rows)[3])

    def test_round_one_way_loop_is_a_roundabout_but_a_square_block_is_not(self):
        def loop(count, radius):
            nodes = [(35.9 + radius * math.cos(2 * math.pi * i / count) / 94400,
                      31.9 + radius * math.sin(2 * math.pi * i / count) / 111195) for i in range(count)]
            edges = [(i, (i + 1) % count, 2 * radius * math.sin(math.pi / count), 6, bd.FORWARD, 30, 0, [])
                     for i in range(count)]
            return bd.find_roundabouts(nodes, edges)

        self.assertEqual(8, len(loop(8, 20)))
        self.assertEqual(0, len(loop(4, 200)))

    def test_mosques_and_pharmacies_keep_their_kind(self):
        # The category names used by the source; a wrong name silently loses the places.
        self.assertEqual("mosque", bd.REST_CATEGORIES["muslim_place_of_worship"])
        self.assertEqual("pharmacy", bd.REST_CATEGORIES["pharmacy_and_drug_store"])

    def test_written_header_matches_content(self):
        nodes, edges, names, bans = bd.build_graph(
            [road("s", [(35.9, 31.9), (35.91, 31.9)], [("a", 0), ("b", 1)])])
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "g.srg"
            bd.write_graph(path, nodes, edges, names, bans)
            data = gzip.decompress(path.read_bytes())
        self.assertEqual(bd.MAGIC, data[:4])
        self.assertEqual((2, 1, 1, 0), struct.unpack(">iiii", data[4:20]))


if __name__ == "__main__":
    unittest.main()
