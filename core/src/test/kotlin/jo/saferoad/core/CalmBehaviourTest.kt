package jo.saferoad.core

import jo.saferoad.core.TestGraphs.Companion.at
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Turn costs, roundabouts, marked streets and places to stop. */
class CalmBehaviourTest {
    private fun Graph.drive(request: RouteRequest): Route =
        assertIs<RouteResult.Success>(Router(this).route(request)).route

    /** Two parallel streets between a and b; the lower one is shorter and named. */
    private fun twoStreets(): Graph = TestGraphs().run {
        val a = node(0.0, 0.0)
        val m = node(5.0, 0.0)
        val b = node(10.0, 0.0)
        road(a, m, name = "شارع الصخب")
        road(m, b, name = "شارع الصخب")
        val c = node(0.0, 3.0)
        val d = node(10.0, 3.0)
        road(a, c)
        road(c, d)
        road(d, b)
        graph()
    }

    @Test
    fun `keeps off a street the driver marked, along its whole length`() {
        val graph = twoStreets()
        val request = RouteRequest(at(0.0, 0.0), at(10.0, 0.0))
        assertEquals(1000.0, graph.drive(request).meters, 20.0)
        val marked = AvoidOptions(blocked = listOf(at(2.0, 0.0)))
        assertEquals(2, graph.streetAround(at(2.0, 0.0)).size)
        val route = graph.drive(request.copy(avoid = marked))
        assertTrue(route.meters > 1500)
        assertTrue(route.exposures.isEmpty())
    }

    @Test
    fun `does not set off backwards in a moving car`() {
        val graph = TestGraphs().run {
            val a = node(0.0, 0.0)
            val b = node(10.0, 0.0)
            val c = node(10.0, 1.0)
            val d = node(0.0, 1.0)
            road(a, b)
            road(b, c)
            road(c, d)
            road(d, a)
            graph()
        }
        val west = RouteRequest(at(5.0, 0.0), at(8.0, 0.0))
        assertEquals(300.0, graph.drive(west).meters, 10.0)
        // Heading west, the destination 300 m behind is worth reaching by going on, not by turning.
        val moving = graph.drive(west.copy(to = at(5.0, 1.0), heading = 270.0))
        assertTrue(moving.points[1].lon < moving.points[0].lon)
    }

    @Test
    fun `honours a turn ban that spans several edges`() {
        val builder = TestGraphs()
        val a = builder.node(0.0, 0.0)
        val b = builder.node(3.0, 0.0)
        val c = builder.node(3.0, 3.0)
        val d = builder.node(0.0, 3.0)
        val ab = builder.road(a, b)
        val bc = builder.road(b, c)
        val cd = builder.road(c, d)
        builder.road(a, builder.node(0.0, -8.0)).let { }
        builder.ban(ab * 2, bc * 2, cd * 2)
        val graph = builder.graph()
        assertFalse(graph.turnAllowed(bc * 2, cd * 2) { ab * 2 })
        assertTrue(graph.turnAllowed(bc * 2, cd * 2) { -1 })
        val result = Router(graph).route(RouteRequest(at(1.0, 0.0), at(1.0, 3.0)))
        assertIs<RouteResult.NoRoute>(result)
    }

    private fun roundabout(): Graph = TestGraphs().run {
        // A one way square standing in for a roundabout, entered from the west.
        val w = node(4.0, 0.0)
        val s = node(5.0, -1.0)
        val e = node(6.0, 0.0)
        val n = node(5.0, 1.0)
        for ((from, to) in listOf(w to s, s to e, e to n, n to w)) {
            road(from, to, extra = EdgeFlag.ROUNDABOUT, oneWay = true)
        }
        road(node(0.0, 0.0), w)
        road(s, node(5.0, -5.0), name = "المخرج الجنوبي")
        road(e, node(10.0, 0.0), name = "المخرج الشرقي")
        graph()
    }

    @Test
    fun `gives one instruction for a roundabout with the exit number`() {
        val steps = roundabout().drive(RouteRequest(at(0.0, 0.0), at(10.0, 0.0))).steps
        assertEquals(listOf(Maneuver.DEPART, Maneuver.ROUNDABOUT, Maneuver.ARRIVE), steps.map { it.maneuver })
        assertEquals(2, steps[1].exit)
        assertEquals("في الدوار، خذ المخرج الثاني إلى المخرج الشرقي", ArabicText.instruction(steps[1]))
    }

    @Test
    fun `reports a roundabout when the driver wants to avoid them`() {
        val request = RouteRequest(at(0.0, 0.0), at(10.0, 0.0), AvoidOptions(roundabouts = true))
        assertEquals(Hazard.ROUNDABOUT, roundabout().drive(request).exposures.single().hazard)
    }

    @Test
    fun `suggests only calm places to stop`() {
        val graph = TestGraphs().run {
            road(node(0.0, 0.0), node(10.0, 0.0))
            road(node(0.0, 3.0), node(10.0, 3.0), RoadClass.PRIMARY)
            road(node(0.0, 6.0), node(10.0, 6.0))
            graph()
        }
        fun stop(name: String, y: Double) = Place(name, "fuel", at(5.0, y)) to ""
        val places = PlaceIndex(
            listOf(stop("على الرئيسي", 2.8), stop("هادئ", 0.2), stop("بلا طريق", 1.5), stop("هادئ أيضاً", 6.1)),
        )
        val names = Router(graph).restStops(places, at(5.0, 0.0), AvoidOptions()).map { it.name }
        assertEquals(listOf("هادئ", "هادئ أيضاً"), names)
    }

    @Test
    fun `names a nearby landmark for a turn into an unnamed street`() {
        val places = PlaceIndex(listOf(Place("مسجد النور", "mosque", at(5.0, 0.1)) to ""))
        val route = Route(
            listOf(at(0.0, 0.0), at(5.0, 0.0), at(5.0, 5.0)), 1000.0, 100.0, emptyList(),
            listOf(Step(Maneuver.DEPART, "", 0, 500.0), Step(Maneuver.LEFT, "", 1, 500.0), Step(Maneuver.ARRIVE, "", 2, 0.0)),
        ).withLandmarks(places)
        assertEquals("انعطف يساراً عند مسجد النور", ArabicText.instruction(route.steps[1]))
        assertNull(places.landmarkAt(at(8.0, 0.0)))
    }

    @Test
    fun `keeps a turn for later while stopping and repeats the warning afterwards`() {
        val guide = VoiceGuide()
        val exposure = Exposure(Hazard.MAIN_ROAD, 2, 3, 120.0)
        val progress = Progress(
            Step(Maneuver.RIGHT, "", 4, 100.0), 200.0, 2000.0,
            offRoute = false, arrived = false, hazardAhead = exposure to 300.0,
        )
        assertContains(assertNotNull(guide.announce(progress, hazardsOnly = true)), "طريق رئيسي")
        assertNull(guide.announce(progress, hazardsOnly = true))
        guide.repeatHazards()
        assertContains(guide.announce(progress)!!, "طريق رئيسي")
        assertContains(guide.announce(progress)!!, "انعطف يميناً")
    }
}
