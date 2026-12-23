package jo.saferoad.core

import jo.saferoad.core.TestGraphs.Companion.at
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RouterTest {
    private fun Graph.drive(from: LatLng, to: LatLng, avoid: AvoidOptions = AvoidOptions()): Route =
        assertIs<RouteResult.Success>(Router(this).route(RouteRequest(from, to, avoid))).route

    /** A short straight road of [directClass] and a longer side street detour. */
    private fun twoWays(directClass: Int, directExtra: Int = 0): Graph = TestGraphs().run {
        val a = node(0.0, 0.0)
        val b = node(10.0, 0.0)
        val c = node(0.0, 4.0)
        val d = node(10.0, 4.0)
        road(a, b, directClass, directExtra)
        road(a, c)
        road(c, d)
        road(d, b)
        graph()
    }

    @Test
    fun `takes side streets instead of a main road, highway or tunnel`() {
        val cases = listOf(
            RoadClass.PRIMARY to 0,
            RoadClass.TRUNK to 0,
            RoadClass.MOTORWAY to 0,
            RoadClass.RESIDENTIAL to EdgeFlag.TUNNEL,
        )
        for ((roadClass, extra) in cases) {
            val route = twoWays(roadClass, extra).drive(at(0.0, 0.0), at(10.0, 0.0))
            assertTrue(route.meters > 1700, "class $roadClass flags $extra went ${route.meters} m")
            assertTrue(route.exposures.isEmpty())
        }
    }

    @Test
    fun `uses the direct road when the driver does not mind it`() {
        val options = AvoidOptions(mainRoads = false)
        val route = twoWays(RoadClass.PRIMARY).drive(at(0.0, 0.0), at(10.0, 0.0), options)
        assertEquals(1000.0, route.meters, 20.0)
    }

    @Test
    fun `avoids bridges only when asked`() {
        val graph = twoWays(RoadClass.RESIDENTIAL, EdgeFlag.BRIDGE)
        assertEquals(1000.0, graph.drive(at(0.0, 0.0), at(10.0, 0.0)).meters, 20.0)
        assertTrue(graph.drive(at(0.0, 0.0), at(10.0, 0.0), AvoidOptions(bridges = true)).meters > 1700)
    }

    @Test
    fun `reports the hazard when there is no other way`() {
        for ((roadClass, extra, hazard) in listOf(
            Triple(RoadClass.PRIMARY, 0, Hazard.MAIN_ROAD),
            Triple(RoadClass.RESIDENTIAL, EdgeFlag.TUNNEL, Hazard.TUNNEL),
        )) {
            val graph = TestGraphs().run {
                val a = node(0.0, 0.0)
                val b = node(2.0, 0.0)
                val c = node(6.0, 0.0)
                val d = node(8.0, 0.0)
                road(a, b)
                road(b, c, roadClass, extra)
                road(c, d)
                graph()
            }
            val route = graph.drive(at(0.0, 0.0), at(8.0, 0.0))
            val exposure = route.exposures.single()
            assertEquals(hazard, exposure.hazard)
            assertEquals(400.0, exposure.meters, 10.0)
        }
    }

    @Test
    fun `respects one way streets and turn bans`() {
        val builder = TestGraphs()
        val a = builder.node(0.0, 0.0)
        val b = builder.node(5.0, 0.0)
        val c = builder.node(5.0, 5.0)
        val d = builder.node(0.0, 5.0)
        val ab = builder.road(a, b)
        val bc = builder.road(b, c)
        builder.road(c, d)
        builder.road(a, d, oneWay = true) // only a -> d
        assertEquals(500.0, builder.graph().drive(at(0.0, 0.0), at(0.0, 5.0)).meters, 20.0)
        assertEquals(1500.0, builder.graph().drive(at(0.0, 5.0), at(0.0, 0.0)).meters, 40.0)

        val banned = TestGraphs()
        val e = banned.node(0.0, 0.0)
        val f = banned.node(5.0, 0.0)
        val g = banned.node(5.0, 5.0)
        val first = banned.road(e, f)
        val second = banned.road(f, g)
        banned.ban(first * 2, second * 2)
        val result = Router(banned.graph()).route(RouteRequest(at(1.0, 0.0), at(5.0, 4.0)))
        assertIs<RouteResult.NoRoute>(result)
        assertTrue(ab != bc)
    }

    @Test
    fun `routes within a single street and trims the geometry`() {
        val graph = TestGraphs().run {
            road(node(0.0, 0.0), node(10.0, 0.0))
            graph()
        }
        val route = graph.drive(at(8.0, 0.1), at(2.0, 0.1))
        assertEquals(600.0, route.meters, 10.0)
        assertTrue(route.points.first().lon > route.points.last().lon)
    }

    @Test
    fun `starts on the side street when a main road is about as close`() {
        val graph = TestGraphs().run {
            val a = node(0.0, 0.0)
            val b = node(10.0, 0.0)
            val c = node(0.0, 0.6)
            val d = node(10.0, 0.6)
            road(a, b, RoadClass.PRIMARY)
            road(c, d)
            road(b, d)
            graph()
        }
        val route = graph.drive(at(2.0, 0.25), at(8.0, 0.6))
        assertTrue(route.exposures.isEmpty())
    }

    @Test
    fun `refuses positions far from any road`() {
        val graph = twoWays(RoadClass.RESIDENTIAL)
        val result = Router(graph).route(RouteRequest(at(0.0, 0.0), at(500.0, 500.0)))
        assertEquals(false, assertIs<RouteResult.OffNetwork>(result).isOrigin)
    }

    @Test
    fun `calls a turn back through a median gap a U-turn`() {
        val graph = TestGraphs().run {
            val a = node(0.0, 0.0)
            val b = node(5.0, 0.0)
            val c = node(5.0, 0.2) // 20 m across the median
            val d = node(1.0, 0.2)
            road(a, b, oneWay = true)
            road(b, node(9.0, 0.0), oneWay = true)
            road(b, c)
            road(c, d, oneWay = true)
            road(node(9.0, 0.2), c, oneWay = true)
            graph()
        }
        val steps = graph.drive(at(0.5, 0.0), at(2.0, 0.2)).steps
        assertEquals(listOf(Maneuver.DEPART, Maneuver.U_TURN, Maneuver.ARRIVE), steps.map { it.maneuver })
    }

    @Test
    fun `gives turn instructions with street names`() {
        val graph = TestGraphs().run {
            val a = node(0.0, 0.0)
            val b = node(5.0, 0.0)
            val c = node(5.0, 5.0)
            road(a, b, name = "شارع الأول")
            road(b, c, name = "شارع الثاني")
            road(b, node(10.0, 0.0))
            graph()
        }
        val steps = graph.drive(at(0.0, 0.0), at(5.0, 5.0)).steps
        assertEquals(listOf(Maneuver.DEPART, Maneuver.LEFT, Maneuver.ARRIVE), steps.map { it.maneuver })
        assertEquals("انعطف يساراً في شارع الثاني", ArabicText.instruction(steps[1]))
        assertEquals(500.0, steps[0].meters, 10.0)
    }
}
