package jo.saferoad.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Sanity checks against the shipped Jordan data. */
class RealDataTest {
    private val graph by lazy { File("../data/jordan.srg").inputStream().use(Graph::load) }

    @Test
    fun `common trips stay away from main roads and tunnels`() {
        val router = Router(graph)
        val places = mapOf(
            "وسط البلد" to LatLng(31.9516, 35.9340),
            "الجامعة الأردنية" to LatLng(32.0140, 35.8730),
            "مرج الحمام" to LatLng(31.8900, 35.8400),
            "الزرقاء" to LatLng(32.0728, 36.0880),
            "إربد" to LatLng(32.5556, 35.8500),
            "العقبة" to LatLng(29.5320, 35.0060),
        )
        val trips = listOf(
            "وسط البلد" to "الجامعة الأردنية", "مرج الحمام" to "وسط البلد",
            "وسط البلد" to "الزرقاء", "وسط البلد" to "إربد", "وسط البلد" to "العقبة",
        )
        for ((from, to) in trips) {
            val request = RouteRequest(places.getValue(from), places.getValue(to))
            val begin = System.nanoTime()
            val calm = assertIs<RouteResult.Success>(router.route(request)).route
            val elapsed = (System.nanoTime() - begin) / 1_000_000
            val plain = AvoidOptions(highways = false, mainRoads = false, tunnels = false)
            val usual = assertIs<RouteResult.Success>(router.route(request.copy(avoid = plain))).route
            val hazards = calm.exposures.groupBy { it.hazard }.mapValues { e -> e.value.sumOf { it.meters }.toInt() }
            println(
                "$from -> $to: calm ${(calm.meters / 1000).toInt()} km ${(calm.seconds / 60).toInt()} min " +
                    "exposed $hazards | usual ${(usual.meters / 1000).toInt()} km | $elapsed ms",
            )
            assertTrue(calm.exposedMeters < calm.meters * 0.25, "$from -> $to mostly on unwanted roads")
            assertTrue(calm.exposures.none { it.hazard == Hazard.TUNNEL })
        }
    }

    @Test
    fun `every kind of resting place exists in the data`() {
        val places = File("../data/places.srp").inputStream().use(PlaceIndex::load)
        val downtown = LatLng(31.9516, 35.9340)
        val kinds = places.restStops(downtown, limit = 2000, radius = 8000.0).map { it.kind }.toSet()
        assertTrue(kinds.containsAll(listOf("mosque", "pharmacy", "cafe", "fuel", "park", "hospital")), "only $kinds")
        val stops = Router(graph).restStops(places, downtown, AvoidOptions())
        assertEquals(3, stops.size)
    }

    /** Fixed random trips: numbers that must not get worse when the router or data change. */
    @Test
    fun `quality does not regress on a sample of trips`() {
        val router = Router(graph)
        val random = java.util.Random(42)
        fun point() = LatLng(31.88 + random.nextDouble() * 0.17, 35.83 + random.nextDouble() * 0.15)
        val routes = ArrayList<Route>()
        var asked = 0
        while (asked < 150) {
            val from = point()
            val to = point()
            if (graph.snap(from, 300.0) == null || graph.snap(to, 300.0) == null) continue
            asked++
            (router.route(RouteRequest(from, to)) as? RouteResult.Success)?.let { routes.add(it.route) }
        }
        val exposed = routes.map { it.exposedMeters / it.meters }.sorted()
        val uTurns = routes.sumOf { r -> r.steps.count { it.maneuver == Maneuver.U_TURN } }.toDouble() / routes.size
        val tunnels = routes.count { r -> r.exposures.any { it.hazard == Hazard.TUNNEL } }
        println("sample: routed ${routes.size}/150, exposure p50 ${exposed[75]} p90 ${exposed[135]}, u-turns $uTurns, tunnels $tunnels")
        assertEquals(150, routes.size)
        assertTrue(exposed[exposed.size / 2] < 0.01)
        assertTrue(exposed[exposed.size * 9 / 10] < 0.05)
        assertTrue(uTurns < 0.6, "too many U-turns: $uTurns")
        assertTrue(tunnels <= 2)
    }
}
