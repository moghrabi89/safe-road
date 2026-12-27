package jo.saferoad.app

import jo.saferoad.app.ui.otherWays
import jo.saferoad.core.LatLng
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What must never happen to someone who is already tense. */
@OptIn(ExperimentalCoroutinesApi::class)
class SafetyTest {
    private val engine = FakeEngine()
    private val said = ArrayList<String>()
    private val scheduler = TestCoroutineScheduler()
    private val here = LatLng(31.95, 35.91)
    private val carPark = LatLng(31.97, 35.95)
    private var time = 0L

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun driving() = AppViewModel(engine, MemoryStore(), { said.add(it) }, now = { time }).apply {
        onPosition(here)
        choose(cafe)
        startNavigation()
        said.clear()
    }

    /** One fix each second, as the phone delivers them. */
    private fun AppViewModel.stay(at: LatLng, seconds: Int) = repeat(seconds) {
        time += 1000
        onPosition(at, accuracy = 8.0)
    }

    private fun announcements() = said.count { "أحسب" in it }

    @Test
    fun `says once that it is working out a new way, however long the car stays off it`() {
        val model = driving()
        val before = engine.requests.size
        model.stay(carPark, 60)
        assertEquals(1, announcements())
        assertTrue(engine.requests.size - before <= 2, "one route and one look at the other ways")
    }

    @Test
    fun `a route that cannot be found is not asked for again from the same spot`() {
        val model = driving()
        engine.result = RouteResult.NoRoute
        val before = engine.requests.size
        model.stay(carPark, 60)
        assertEquals(1, announcements())
        assertEquals(1, engine.requests.size - before)
    }

    @Test
    fun `stays silent away from every known street`() {
        val model = driving()
        engine.street = false
        val before = engine.requests.size
        model.stay(carPark, 30)
        assertEquals(0, announcements())
        assertEquals(before, engine.requests.size)
        assertContains(model.state.value.message!!, "خارج الشوارع")
    }

    @Test
    fun `works out a new way again once the car has moved on`() {
        val model = driving()
        model.stay(carPark, 10)
        val before = engine.requests.size
        model.stay(LatLng(31.98, 35.96), 10)
        assertTrue(engine.requests.size > before)
    }

    @Test
    fun `a way through what is avoided is never taken with one touch`() {
        val model = driving()
        model.stay(carPark, 3)
        model.select(RouteKind.DIRECT)
        assertEquals(RouteKind.CALM, model.state.value.kind)
        assertNotNull(model.state.value.confirm)

        model.back() // the back button means no
        assertNull(model.state.value.confirm)
        assertEquals(RouteKind.CALM, model.state.value.kind)

        model.select(RouteKind.DIRECT)
        scheduler.advanceTimeBy(13_000) // and so does not answering
        assertNull(model.state.value.confirm)

        model.select(RouteKind.DIRECT)
        model.confirmSelect()
        assertEquals(RouteKind.DIRECT, model.state.value.kind)
        // Going back to the calm way asks nothing.
        model.select(RouteKind.CALM)
        assertNull(model.state.value.confirm)
    }

    @Test
    fun `the question is visible when the way is picked from the list`() {
        val model = driving()
        model.showOptions()
        model.select(RouteKind.DIRECT)
        assertEquals(false, model.state.value.choosing)
        assertNotNull(model.state.value.confirm)
    }

    @Test
    fun `a way whose turning is behind the car is greyed out and leaves the map`() {
        val model = AppViewModel(engine, MemoryStore(), { said.add(it) }, now = { time })
        model.onPosition(sampleRoute.points.first())
        model.choose(cafe)
        model.startNavigation()
        val other = model.state.value.options.first { it.kind == RouteKind.DIRECT }
        assertEquals(listOf(other), otherWays(model.state.value))

        engine.slow = true // the fresh list has not arrived yet
        model.stay(sampleRoute.points[1], 1) // past the point where the two part
        assertEquals(setOf(RouteKind.DIRECT), model.state.value.passed)
        assertEquals(emptyList(), otherWays(model.state.value))
        model.select(RouteKind.DIRECT)
        assertNull(model.state.value.confirm)
        assertEquals(RouteKind.CALM, model.state.value.kind)
    }
}
