package jo.saferoad.core

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNull

class VoiceGuideTest {
    private fun progress(toNext: Double, hazard: Pair<Exposure, Double>? = null) = Progress(
        next = Step(Maneuver.RIGHT, "شارع السلام", 4, 100.0),
        metersToNext = toNext,
        remainingMeters = 2000.0,
        offRoute = false,
        arrived = false,
        hazardAhead = hazard,
    )

    @Test
    fun `speaks each turn when approaching and at the turn only once`() {
        val guide = VoiceGuide()
        assertNull(guide.announce(progress(900.0)))
        assertContains(guide.announce(progress(200.0))!!, "بعد 200 متر")
        assertNull(guide.announce(progress(150.0)))
        assertContains(guide.announce(progress(30.0))!!, "انعطف يميناً في شارع السلام")
        assertNull(guide.announce(progress(20.0)))
    }

    @Test
    fun `warns about an unwanted stretch before the turn`() {
        val exposure = Exposure(Hazard.TUNNEL, 2, 3, 120.0)
        assertContains(VoiceGuide().announce(progress(200.0, exposure to 300.0))!!, "نفق")
    }
}
