package jo.saferoad.core

import jo.saferoad.core.TestGraphs.Companion.at
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigatorTest {
    private val route = Route(
        points = listOf(at(0.0, 0.0), at(5.0, 0.0), at(5.0, 5.0)),
        meters = 1000.0,
        seconds = 120.0,
        exposures = listOf(Exposure(Hazard.MAIN_ROAD, 1, 2, 500.0)),
        steps = listOf(
            Step(Maneuver.DEPART, "", 0, 500.0),
            Step(Maneuver.LEFT, "", 1, 500.0),
            Step(Maneuver.ARRIVE, "", 2, 0.0),
        ),
    )

    @Test
    fun `announces the next turn and the hazard ahead`() {
        val progress = Navigator(route).update(at(2.0, 0.0))
        assertEquals(Maneuver.LEFT, progress.next.maneuver)
        assertEquals(300.0, progress.metersToNext, 10.0)
        assertEquals(300.0, progress.hazardAhead!!.second, 10.0)
        assertFalse(progress.offRoute)
    }

    @Test
    fun `detects leaving the route and arriving`() {
        val navigator = Navigator(route)
        assertTrue(navigator.update(at(2.0, 2.0)).offRoute)
        assertTrue(navigator.update(at(5.0, 5.0)).arrived)
    }
}
