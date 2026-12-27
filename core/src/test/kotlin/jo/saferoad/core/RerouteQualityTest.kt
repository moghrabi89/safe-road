package jo.saferoad.core
import java.io.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
/**
 * A simulated drive over the real map of Jordan, guarding how quickly and how rightly a
 * change of street is noticed.
 */
class RerouteQualityTest {
    @Test
    fun `follows a driver who takes another street`() {
        val g = File("../data/jordan.srg").inputStream().use(Graph::load)
        val r = Router(g); val rnd = Random(5)
        fun amman() = LatLng(31.93 + rnd.nextDouble() * 0.09, 35.85 + rnd.nextDouble() * 0.1)
        // 1. Where does a reroute begin for a car on a main road?
        val main = (0 until g.edgeCount).filter { g.roadClass[it].toInt() == RoadClass.PRIMARY && g.length[it] > 60 && g.from[it] >= 0 }
            .filter { g.points(it)[0].let { p -> p.lat in 31.9..32.05 && p.lon in 35.82..35.98 } }.shuffled(rnd).take(200)
        var moved = 0
        for (e in main) {
            val pts = g.points(e); val i = pts.size / 2 - 1
            val p = Geo.interpolate(pts[i], pts[i + 1], 0.5); val h = Geo.bearing(pts[i], pts[i + 1])
            val heading = if (g.allows(e * 2)) h else (h + 180) % 360
            val req = RouteRequest(p, amman())
            val b = (r.route(req.copy(heading = heading)) as? RouteResult.Success)?.route ?: continue
            if (Geo.distance(b.points.first(), p) > 10) moved++
        }
        assertEquals(0, moved, "a new route starts where the car is")
        // 2. Seconds to notice that the car took another way (10 m/s, 1 fix per second, 6 m noise).
        fun drive(route: Route): List<Pair<LatLng, Double>> {
            val out = ArrayList<Pair<LatLng, Double>>(); var carry = 0.0
            for (k in 0 until route.points.size - 1) {
                val a = route.points[k]; val b = route.points[k + 1]; val len = Geo.distance(a, b); var s = carry
                while (s < len) { out.add(Geo.interpolate(a, b, s / len) to Geo.bearing(a, b)); s += 10.0 }
                carry = s - len
            }
            return out
        }
        val delays = ArrayList<Int>(); var wrong = 0
        repeat(150) {
            val from = amman(); val to = amman()
            val o = r.options(RouteRequest(from, to)).options
            if (o.isEmpty()) return@repeat
            fun noisy(p: LatLng) = LatLng(p.lat + (rnd.nextDouble() - .5) * 1e-4, p.lon + (rnd.nextDouble() - .5) * 1e-4)
            // staying on the route must not look like leaving it
            val nav = Navigator(o[0].route); var streak = 0; var fired = false
            for ((p, h) in drive(o[0].route)) { val pr = nav.update(noisy(p), h, 8.0); streak = if (pr.offRoute && pr.remainingMeters > 30) streak + 1 else 0; if (streak >= 3) fired = true }
            if (fired) wrong++
            val other = o.firstOrNull { it.kind == RouteKind.DIRECT } ?: return@repeat
            val main2 = o[0].route
            val track = drive(other.route)
            val line = main2.points
            fun dist(p: LatLng) = (0 until line.size - 1).minOf { i -> Geo.distance(p, Geo.interpolate(line[i], line[i+1], Geo.projectFraction(p, line[i], line[i+1]))) }
            val left = track.indexOfFirst { dist(it.first) > 12 }
            if (left < 0) return@repeat
            val follower = Navigator(main2)
            var streak2 = 0
            for ((i, fix) in track.withIndex()) {
                val progress = follower.update(noisy(fix.first), fix.second, 8.0)
                streak2 = if (progress.offRoute) streak2 + 1 else 0
                if (i >= left && streak2 >= if (progress.strayed > 60) 2 else 3) {
                    delays.add(i - left)
                    break
                }
            }
        }
        delays.sort()
        assertTrue(delays.size > 80, "drives measured: ${delays.size}")
        assertTrue(delays[delays.size * 9 / 10] <= 6, "seconds to notice: ${delays[delays.size * 9 / 10]}")
        assertEquals(0, wrong, "reroutes while still on the route")
    }
}
