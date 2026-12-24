package jo.saferoad.core

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SupportFeaturesTest {
    private fun at(x: Double, y: Double) = TestGraphs.at(x, y)

    private fun success(result: RouteResult) = (result as RouteResult.Success).route

    /** A main road runs east; two side streets cross it, only the farther one with lights. */
    private fun crossings(): Graph {
        val g = TestGraphs()
        val start = g.node(0.0, -2.0)
        val west = g.node(0.0, 0.0)
        val north = g.node(0.0, 2.0)
        val lightSouth = g.node(3.0, -2.0)
        val light = g.node(3.0, 0.0)
        val lightNorth = g.node(3.0, 2.0)
        val end = g.node(-3.0, 0.0)
        g.road(end, west, RoadClass.PRIMARY)
        g.road(west, light, RoadClass.PRIMARY)
        g.road(start, west)
        g.road(west, north)
        g.road(start, lightSouth)
        g.road(lightSouth, light)
        g.road(light, lightNorth)
        g.road(lightNorth, north)
        g.signal(light)
        return g.graph()
    }

    @Test
    fun `crosses a main road at the traffic light when the detour is small enough`() {
        val g = TestGraphs()
        val south = g.node(0.0, -1.0)
        val plain = g.node(0.0, 0.0)
        val north = g.node(0.0, 1.0)
        val lightSouth = g.node(0.6, -1.0)
        val light = g.node(0.6, 0.0)
        val lightNorth = g.node(0.6, 1.0)
        g.road(plain, light, RoadClass.PRIMARY)
        g.road(south, plain)
        g.road(plain, north)
        g.road(south, lightSouth)
        g.road(lightSouth, light)
        g.road(light, lightNorth)
        g.road(lightNorth, north)
        g.signal(light)
        val router = Router(g.graph())
        val request = RouteRequest(at(0.0, -0.9), at(0.0, 0.9))

        val calm = success(router.route(request))
        assertEquals(listOf(SpotKind.SIGNAL_CROSSING), calm.spots.map { it.kind })
        val straight = success(router.route(request.copy(avoid = AvoidOptions(crossings = false))))
        assertEquals(listOf(SpotKind.CROSSING), straight.spots.map { it.kind })
        assertTrue(straight.meters < calm.meters)
    }

    @Test
    fun `keeps away from the place of the accident and says when it cannot`() {
        val g = TestGraphs()
        val start = g.node(0.0, -10.0)
        val before = g.node(0.0, -5.0)
        val centre = g.node(0.0, 0.0)
        val after = g.node(0.0, 5.0)
        val end = g.node(0.0, 10.0)
        val farSouth = g.node(10.0, -5.0)
        val farNorth = g.node(10.0, 5.0)
        g.road(start, before)
        g.road(before, centre)
        g.road(centre, after)
        g.road(after, end)
        g.road(before, farSouth)
        g.road(farSouth, farNorth)
        g.road(farNorth, after)
        val router = Router(g.graph())
        val request = RouteRequest(at(0.0, -9.0), at(0.0, 9.0))
        val near = success(router.route(request))
        val zone = request.copy(avoid = AvoidOptions(zones = listOf(at(0.0, 0.0))))
        val away = success(router.route(zone))
        assertTrue(away.meters > near.meters, "goes round by the far street")
        assertTrue(away.exposures.isEmpty())
        val trapped = success(router.route(zone.copy(to = at(0.0, 1.0))))
        assertContains(trapped.exposures.map { it.hazard }, Hazard.TRIGGER)
    }

    @Test
    fun `offers a practice way only when asked and only within the chosen length`() {
        val g = TestGraphs()
        val a = g.node(0.0, 0.0)
        val b = g.node(2.0, 0.0)
        val c = g.node(1.0, 6.0)
        g.road(a, b, RoadClass.SECONDARY)
        g.road(a, c)
        g.road(c, b)
        val router = Router(g.graph())
        val request = RouteRequest(at(0.0, 0.0), at(2.0, 0.0), AvoidOptions(secondaryRoads = true))

        assertEquals(listOf(RouteKind.CALM), router.options(request).options.map { it.kind }.filter { it == RouteKind.CALM || it == RouteKind.PRACTICE })
        val long = router.options(request.copy(practice = Practice(Hazard.SECONDARY_ROAD, 300)))
        val practice = long.options.last()
        assertEquals(RouteKind.PRACTICE, practice.kind)
        assertEquals(RouteKind.CALM, long.options.first().kind)
        assertTrue(practice.route.exposedMeters in 100.0..300.0)
        val short = router.options(request.copy(practice = Practice(Hazard.SECONDARY_ROAD, 50)))
        assertFalse(short.options.any { it.kind == RouteKind.PRACTICE })
        val tunnel = router.options(request.copy(practice = Practice(Hazard.TUNNEL, 900)))
        assertFalse(tunnel.options.any { it.kind == RouteKind.PRACTICE })
    }

    @Test
    fun `tells a passenger what is coming instead of where to turn`() {
        val route = success(Router(crossings()).route(RouteRequest(at(0.0, -1.9), at(0.0, 1.9))))
        val spot = assertNotNull(route.spots.firstOrNull())
        val navigator = Navigator(route)
        val progress = navigator.update(route.points.first()).copy(spotAhead = spot.copy(kind = SpotKind.ROUNDABOUT) to 150.0)
        val passenger = assertNotNull(VoiceGuide(TripRole.PASSENGER).announce(progress))
        assertContains(passenger, "دوار")
        assertContains(passenger, "تنفّس")
        assertContains(assertNotNull(VoiceGuide(TripRole.COMPANION).announce(progress)), "للمرافق")
        val driver = VoiceGuide().announce(progress)
        assertTrue(driver == null || "دوار" !in driver)
        val quiet = VoiceGuide(TripRole.PASSENGER)
        quiet.announce(progress)
        assertNull(quiet.announce(progress))
    }

    @Test
    fun `knows night from day in Amman`() {
        val amman = LatLng(31.95, 35.91)
        fun dark(utc: String) = Daylight.isDark(Instant.parse(utc).toEpochMilli(), amman)
        assertFalse(dark("2026-12-24T09:00:00Z"))
        assertTrue(dark("2026-12-24T16:00:00Z"))
        assertFalse(dark("2026-06-21T16:00:00Z"))
        assertTrue(dark("2026-06-21T21:00:00Z"))
    }
}
