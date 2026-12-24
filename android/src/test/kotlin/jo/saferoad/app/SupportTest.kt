package jo.saferoad.app

import jo.saferoad.core.LatLng
import jo.saferoad.core.Practice
import jo.saferoad.core.Spot
import jo.saferoad.core.SpotKind
import jo.saferoad.core.TripRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SupportTest {
    private val engine = FakeEngine()
    private val store = MemoryStore()
    private val spoken = mutableListOf<String>()
    private val here = LatLng(31.95, 35.91)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun model() = AppViewModel(engine, store, spoken::add, now = { 1_700_000_000_000 })

    private fun AppViewModel.drive() {
        onPosition(here)
        choose(cafe)
        startNavigation()
    }

    @Test
    fun `the calm screen works before a trip and during one`() {
        val model = model()
        model.onPosition(here)
        model.panic()
        assertTrue(model.state.value.panic)
        assertEquals(listOf(cafe), model.state.value.restStops)
        assertTrue(model.back())
        assertFalse(model.state.value.panic)

        model.drive()
        model.panic()
        assertTrue(model.state.value.resting)
        model.closePanic()
        assertFalse(model.state.value.resting)
        assertFalse(model.state.value.panic)
    }

    @Test
    fun `keeps a journal of the trip with both ratings and no places`() {
        val model = model()
        model.onPosition(here)
        model.choose(cafe)
        model.rateBefore(7)
        model.startNavigation()
        model.panic()
        model.closePanic()
        model.endTrip()
        assertEquals(7, model.state.value.review?.before)
        model.rateAfter(3)

        val record = store.settings.journal.single()
        assertEquals(listOf(7, 3, 1, 1), listOf(record.before, record.after, record.stops, record.panics))
        assertNull(model.state.value.review)
        val text = report(store.settings.journal)
        assertContains(text, "7 ← 3")
        assertFalse(cafe.name in text || "31.9" in text)
    }

    @Test
    fun `asks nothing when the journal is switched off`() {
        store.settings = store.settings.copy(tracking = false)
        val model = model()
        model.drive()
        model.endTrip()
        assertNull(model.state.value.review)
    }

    @Test
    fun `marks the place of the accident and routes around it`() {
        val model = model()
        model.onPosition(here)
        model.choose(cafe)
        model.avoidPlace(LatLng(31.96, 35.92))
        assertEquals(listOf(LatLng(31.96, 35.92)), store.settings.avoid.zones)
        assertEquals(store.settings.avoid.zones, engine.requests.last().avoid.zones)
    }

    @Test
    fun `sends the practice step only once it is switched on`() {
        val model = model()
        model.onPosition(here)
        model.choose(cafe)
        assertNull(engine.requests.last().practice)
        val practice = Practice(jo.saferoad.core.Hazard.ROUNDABOUT, 100)
        model.updateSettings(model.state.value.settings.copy(practice = practice))
        assertEquals(practice, engine.requests.last().practice)
    }

    @Test
    fun `speaks to a passenger about what is coming rather than turns`() {
        store.settings = store.settings.copy(role = TripRole.PASSENGER)
        val route = sampleRoute.copy(exposures = emptyList(), spots = listOf(Spot(SpotKind.ROUNDABOUT, 1, 556.0)))
        engine.result = jo.saferoad.core.RouteResult.Success(route)
        val model = model()
        model.drive()
        model.onPosition(LatLng(31.9535, 35.91))
        assertTrue(spoken.any { "دوار" in it && "بأمان" in it })
        assertFalse(spoken.any { "انعطف" in it })
    }

    @Test
    fun `tours what is ahead in order`() {
        val route = sampleRoute.copy(spots = listOf(Spot(SpotKind.BRIDGE, 2, 1100.0)))
        val items = ahead(route)
        assertEquals(listOf(false, false), items.map { it.meters > 1200 })
        assertTrue(items.first().unwanted)
        val model = model()
        model.onPosition(here)
        model.choose(cafe)
        model.tour(0)
        assertTrue(model.back())
        assertNull(model.state.value.tour)
    }
}
