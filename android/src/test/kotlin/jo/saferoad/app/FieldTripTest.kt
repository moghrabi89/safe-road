package jo.saferoad.app

import jo.saferoad.core.LatLng
import jo.saferoad.core.RouteKind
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
import kotlin.test.assertTrue

/** What a first drive with the app showed to be wrong or missing. */
@OptIn(ExperimentalCoroutinesApi::class)
class FieldTripTest {
    private val engine = FakeEngine()
    private val store = MemoryStore()
    private val here = LatLng(31.95, 35.91)
    private var time = 1_000L

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun model() = AppViewModel(engine, store, {}, now = { time++ })

    private fun AppViewModel.drive() {
        onPosition(here)
        choose(cafe)
        startNavigation()
    }

    @Test
    fun `turning into another street is noticed within three fixes`() {
        val model = model()
        model.drive()
        val before = engine.requests.size
        repeat(2) { model.onPosition(LatLng(31.952, 35.9105), heading = 90.0, accuracy = 8.0) }
        assertEquals(before, engine.requests.size)
        model.onPosition(LatLng(31.952, 35.9105), heading = 90.0, accuracy = 8.0)
        assertTrue(engine.requests.size > before)
        assertEquals(90.0, engine.requests[before].heading)
    }

    @Test
    fun `a very rough fix never changes the route`() {
        val model = model()
        model.drive()
        val before = engine.requests.size
        repeat(6) { model.onPosition(LatLng(31.97, 35.95), accuracy = 200.0) }
        assertEquals(before, engine.requests.size)
    }

    @Test
    fun `other ways are on the map while driving and can be switched off`() {
        val model = model()
        model.drive()
        repeat(2) { model.onPosition(LatLng(31.97, 35.95)) }
        // Quickest first.
        assertEquals(listOf(RouteKind.DIRECT, RouteKind.CALM), model.state.value.options.map { it.kind })
        model.select(RouteKind.DIRECT)
        model.confirmSelect()
        assertEquals(RouteKind.DIRECT, model.state.value.kind)
        model.updateSettings(model.state.value.settings.copy(alternatives = false))
        val asked = engine.requests.size
        model.onPosition(LatLng(31.95, 35.913)) // on the chosen way
        assertEquals(asked, engine.requests.size)
    }

    @Test
    fun `the camera lets go when the map is moved and comes back on request`() {
        val model = model()
        model.mapMovedByHand()
        assertTrue(model.state.value.following, "only matters while driving")
        model.drive()
        model.mapMovedByHand()
        assertFalse(model.state.value.following)
        model.recenter()
        assertTrue(model.state.value.following)
    }

    @Test
    fun `every chosen destination is in the history, newest first and once`() {
        val model = model()
        model.onPosition(here)
        model.choose(cafe)
        model.back()
        model.onMapLongPress(LatLng(31.96, 35.92))
        model.goToPressed()
        model.back()
        model.choose(cafe)
        assertEquals(listOf(cafe.name, "قرب شارع الرينبو"), store.settings.history.map { it.place.name })
        model.forgetVisit(store.settings.history.first())
        assertEquals(1, store.settings.history.size)
        model.clearHistory()
        assertTrue(store.settings.history.isEmpty())
    }

    @Test
    fun `keeps favourites under the driver's own names`() {
        val model = model()
        model.toggleFavorite(cafe)
        model.renameFavorite(cafe, "قهوة أمي")
        assertEquals("قهوة أمي", store.settings.favorites.single().name)
        model.onMapLongPress(LatLng(31.96, 35.92))
        model.favoritePressed()
        assertEquals(2, store.settings.favorites.size)
        model.toggleFavorite(cafe)
        assertContains(store.settings.favorites.single().name, "الرينبو")
    }

    @Test
    fun `picks a destination or home by moving the map`() {
        val model = model()
        val there = LatLng(31.96, 35.92)
        model.startPicking()
        model.pickAt(there)
        assertFalse(model.state.value.picking)
        assertEquals(there, model.state.value.pressed)

        model.dismissPressed()
        model.pickFor(SavedSlot.HOME)
        model.startPicking()
        model.pickAt(there)
        assertEquals(there, store.settings.home?.location)
        assertEquals(null, model.state.value.saving)
    }
}
