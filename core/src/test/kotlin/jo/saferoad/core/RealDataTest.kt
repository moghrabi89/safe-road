package jo.saferoad.core

import java.io.File
import kotlin.test.Test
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
}
