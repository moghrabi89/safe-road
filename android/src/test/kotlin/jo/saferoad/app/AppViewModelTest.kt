package jo.saferoad.app

import jo.saferoad.core.LatLng
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    private val engine = FakeEngine()
    private val spoken = mutableListOf<String>()
    private val start = LatLng(31.95, 35.91)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(store: SettingsStore = MemoryStore()) = AppViewModel(engine, store, spoken::add)

    @Test
    fun `asks for a start point when there is no location`() {
        val model = viewModel()
        model.choose(cafe)
        assertContains(model.state.value.message!!, "الموقع")
        assertTrue(engine.requests.isEmpty())
    }

    @Test
    fun `previews then navigates and speaks`() {
        val model = viewModel()
        model.onPosition(start)
        model.choose(cafe)
        assertEquals(Screen.PREVIEW, model.state.value.screen)
        model.startNavigation()
        model.onPosition(LatLng(31.9535, 35.91))
        assertEquals(Screen.NAVIGATING, model.state.value.screen)
        assertTrue(spoken.any { "انعطف يميناً" in it || "طريق رئيسي" in it })
    }

    @Test
    fun `recalculates only after several fixes off the route`() {
        val model = viewModel()
        model.onPosition(start)
        model.choose(cafe)
        model.startNavigation()
        repeat(3) { model.onPosition(LatLng(31.97, 35.95)) }
        assertEquals(1, engine.requests.size)
        model.onPosition(LatLng(31.97, 35.95))
        assertEquals(2, engine.requests.size)
        assertEquals(LatLng(31.97, 35.95), engine.requests.last().from)
    }

    @Test
    fun `changing what to avoid recalculates and is remembered`() {
        val store = MemoryStore()
        val model = viewModel(store)
        model.onPosition(start)
        model.choose(cafe)
        val settings = store.settings.copy(avoid = store.settings.avoid.copy(bridges = true))
        model.updateSettings(settings)
        assertTrue(engine.requests.last().avoid.bridges)
        assertTrue(store.settings.avoid.bridges)
    }

    @Test
    fun `stopping to rest keeps the real destination`() {
        val model = viewModel()
        model.onPosition(start)
        model.choose(cafe.copy(name = "البيت"))
        model.startNavigation()
        model.rest()
        model.choose(cafe)
        assertEquals(Screen.NAVIGATING, model.state.value.screen)
        assertEquals("البيت", model.state.value.afterStop?.name)
        model.continueTrip()
        assertEquals("البيت", model.state.value.destination?.name)
        assertEquals(null, model.state.value.afterStop)
    }

    @Test
    fun `still warns about an unwanted road while the driver is stopping`() {
        val model = viewModel()
        model.onPosition(start)
        model.choose(cafe)
        model.startNavigation()
        model.rest()
        model.onPosition(LatLng(31.953, 35.91))
        assertTrue(spoken.any { "تنبيه" in it })
        val warned = spoken.count { "تنبيه" in it }
        model.resume()
        model.onPosition(LatLng(31.9531, 35.91))
        assertEquals(warned + 1, spoken.count { "تنبيه" in it })
    }

    @Test
    fun `closing while searching does not claim that there is no route`() {
        // A queueing dispatcher, like the Android main thread.
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val slow = object : Engine by engine {
            override suspend fun route(request: RouteRequest): RouteResult = awaitCancellation()
        }
        val model = AppViewModel(slow, MemoryStore(), spoken::add)
        model.onPosition(start)
        model.choose(cafe)
        dispatcher.scheduler.advanceUntilIdle()
        model.back()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(Screen.EXPLORE, model.state.value.screen)
        assertEquals(null, model.state.value.message)
    }

    @Test
    fun `remembers a street to avoid and recalculates`() {
        val store = MemoryStore()
        val model = viewModel(store)
        model.onPosition(start)
        model.choose(cafe)
        model.avoidStreet(start)
        assertEquals(listOf(start), store.settings.avoid.blocked)
        assertEquals(listOf(start), engine.requests.last().avoid.blocked)
    }

    @Test
    fun `says so when there is no street to avoid at that point`() {
        engine.street = false
        val store = MemoryStore()
        val model = viewModel(store)
        model.avoidStreet(start)
        assertTrue(store.settings.avoid.blocked.isEmpty())
        assertContains(model.state.value.message!!, "لا يوجد شارع")
    }

    @Test
    fun `tells the router which way a moving car points`() {
        val model = viewModel()
        model.onPosition(start)
        model.choose(cafe)
        model.startNavigation()
        repeat(4) { model.onPosition(LatLng(31.97, 35.95), heading = 90.0) }
        assertEquals(90.0, engine.requests.last().heading)
    }

    @Test
    fun `stays quiet when voice is off and explains failures`() {
        engine.result = RouteResult.NoRoute
        val model = viewModel(MemoryStore(Settings(voice = false, welcomed = true)))
        model.onPosition(start)
        model.choose(cafe)
        model.rest()
        assertTrue(spoken.isEmpty())
        assertContains(model.state.value.message!!, "لم أجد")
        assertFalse(model.state.value.busy)
    }
}
