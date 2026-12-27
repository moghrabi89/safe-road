package jo.saferoad.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RerouteTest {
    private fun at(x: Double, y: Double) = TestGraphs.at(x, y)

    /** A main road with a side street 20 m to its north. */
    private fun parallel(): Graph {
        val g = TestGraphs()
        val a = g.node(0.0, 0.0)
        val b = g.node(10.0, 0.0)
        val c = g.node(0.0, 0.2)
        val d = g.node(10.0, 0.2)
        g.road(a, b, RoadClass.PRIMARY, name = "الرئيسي")
        g.road(c, d, name = "الفرعي")
        g.road(a, c)
        g.road(b, d)
        return g.graph()
    }

    @Test
    fun `a moving car is routed from the road it is on, not a calmer one beside it`() {
        val router = Router(parallel())
        val here = at(3.0, 0.02)
        val request = RouteRequest(here, at(9.0, 0.2))
        val still = (router.route(request) as RouteResult.Success).route
        val moving = (router.route(request.copy(heading = 90.0)) as RouteResult.Success).route
        assertTrue(Geo.distance(still.points.first(), here) > 15, "when parked the calm street is preferred")
        assertTrue(Geo.distance(moving.points.first(), here) < 5, "when driving the car stays where it is")
    }

    private val straight = Route(listOf(TestGraphs.at(0.0, 0.0), TestGraphs.at(10.0, 0.0)), 1000.0, 120.0, emptyList(),
        listOf(Step(Maneuver.DEPART, "", 0, 1000.0), Step(Maneuver.ARRIVE, "", 1, 0.0)))

    @Test
    fun `notices the next street over when the fix is sharp`() {
        assertTrue(Navigator(straight).update(at(3.0, 0.35), accuracy = 8.0).offRoute)
        assertFalse(Navigator(straight).update(at(3.0, 0.35), accuracy = 40.0).offRoute, "too rough to tell")
    }

    @Test
    fun `notices a turn away before the car is far`() {
        val turning = Navigator(straight).update(at(3.0, 0.18), heading = 0.0, accuracy = 20.0)
        assertTrue(turning.offRoute)
        assertNull(turning.onRoute)
        assertTrue(Navigator(straight).update(at(3.0, 0.0), heading = 270.0).offRoute, "driving back")
        val along = Navigator(straight).update(at(3.0, 0.05), heading = 92.0)
        assertFalse(along.offRoute)
        assertNotNull(along.onRoute)
        assertEquals(90.0, along.bearing, 1.0)
    }
}
