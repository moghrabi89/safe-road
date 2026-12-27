package jo.saferoad.app

import jo.saferoad.core.Geo
import jo.saferoad.app.ui.accuracyRing
import jo.saferoad.app.platform.locateStep
import jo.saferoad.app.platform.LocateStep
import jo.saferoad.app.platform.FloatingWindow
import jo.saferoad.core.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The floating window, places sent from other apps, interrupted trips and night driving. */
@OptIn(ExperimentalCoroutinesApi::class)
class CompanionTest {
    private val engine = FakeEngine()
    private val store = MemoryStore(Settings(welcomed = true))
    private val here = LatLng(31.95, 35.91)
    private var time = amman(12)

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun amman(hour: Int) = Calendar.getInstance(TimeZone.getTimeZone("Asia/Amman")).apply {
        clear()
        set(2027, Calendar.JANUARY, 10, hour, 0)
    }.timeInMillis

    private fun model(expand: suspend (String) -> String? = { null }) =
        AppViewModel(engine, store, {}, now = { time }, expand = expand)

    private fun AppViewModel.drive() {
        onPosition(here)
        choose(cafe)
        startNavigation()
    }

    @Test
    fun `the locate button brings the map to the driver, or waits for the first fix`() {
        val model = model()
        model.locate()
        assertEquals(0, model.state.value.locate)
        assertContains(model.state.value.message!!, "بانتظار")
        model.onPosition(here, accuracy = 25.0)
        assertEquals(1, model.state.value.locate)
        assertEquals(25.0, model.state.value.accuracy)
        assertNull(model.state.value.message)
        model.locate()
        assertEquals(2, model.state.value.locate)

        model.choose(cafe)
        model.startNavigation()
        model.mapMovedByHand()
        model.locate()
        assertTrue(model.state.value.following)
    }

    @Test
    fun `asks for what is missing before showing the position`() {
        assertEquals(LocateStep.ASK_PERMISSION, locateStep(permitted = false, locationOn = true))
        assertEquals(LocateStep.TURN_ON_LOCATION, locateStep(permitted = true, locationOn = false))
        assertEquals(LocateStep.SHOW, locateStep(permitted = true, locationOn = true))
    }

    @Test
    fun `draws the accuracy circle only when it says something`() {
        assertNull(accuracyRing(here, 5.0, atLeast = 12.0))
        assertNull(accuracyRing(here, null, atLeast = 12.0))
        val ring = accuracyRing(here, 40.0, atLeast = 12.0)!!
        assertEquals(ring.first(), ring.last())
        ring.forEach { assertEquals(40.0, Geo.distance(here, it), 0.5) }
    }

    @Test
    fun `floats only over a trip that is under way`() {
        val model = model()
        assertFalse(FloatingWindow.wanted(model.state.value))
        model.drive()
        assertTrue(FloatingWindow.wanted(model.state.value))
        model.onPosition(cafe.location) // arrived
        model.onPosition(cafe.location)
        model.endTrip()
        assertFalse(FloatingWindow.wanted(model.state.value))
    }

    @Test
    fun `offers a sent place with its ways and never starts driving by itself`() {
        val model = model()
        model.onPosition(here)
        model.openShared("https://maps.google.com/?q=31.9600,35.9200")
        val state = model.state.value
        assertEquals(Screen.PREVIEW, state.screen)
        assertEquals(LatLng(31.96, 35.92), state.destination?.location)
        assertContains(state.destination!!.name, "شارع الرينبو")
    }

    @Test
    fun `waits for the position when the app was opened by the message`() {
        val model = model()
        model.openShared("geo:31.96,35.92")
        assertNull(model.state.value.route)
        model.onPosition(here)
        assertEquals(Screen.PREVIEW, model.state.value.screen)
    }

    @Test
    fun `follows a short link, and says so when a message holds no place`() {
        val model = model { "https://www.google.com/maps/search/31.96,+35.92" }
        model.onPosition(here)
        model.openShared("موقعي https://maps.app.goo.gl/abc")
        assertEquals(LatLng(31.96, 35.92), model.state.value.destination?.location)
        val other = model()
        other.openShared("مرحبا، كيف حالك؟")
        assertContains(other.state.value.message!!, "لم أجد موقعاً")
        other.openShared("geo:33.51,36.29")
        assertContains(other.state.value.message!!, "خارج الأردن")
    }

    @Test
    fun `a message does not disturb the trip and is offered after it`() {
        val model = model()
        model.drive()
        model.openShared("geo:31.96,35.92")
        assertEquals(Screen.NAVIGATING, model.state.value.screen)
        assertEquals(cafe, model.state.value.destination)
        model.endTrip()
        model.rateAfter(null)
        assertEquals(LatLng(31.96, 35.92), model.state.value.destination?.location)
        assertEquals(Screen.PREVIEW, model.state.value.screen)
    }

    @Test
    fun `an interrupted trip is offered again and taken up only on a yes`() {
        model().apply {
            drive()
            endTrip(interrupted = true)
            assertNotNull(state.value.resumable)
        }
        val again = model()
        assertEquals(cafe, again.state.value.resumable?.destination)
        again.onPosition(here)
        assertEquals(Screen.EXPLORE, again.state.value.screen)
        again.resumeTrip()
        assertEquals(Screen.NAVIGATING, again.state.value.screen)
        assertEquals(cafe, again.state.value.destination)
    }

    @Test
    fun `a trip that was ended, reached or is old is not offered`() {
        model().apply {
            drive()
            endTrip()
        }
        assertNull(model().state.value.resumable)

        model().apply {
            drive()
            onPosition(cafe.location)
        }
        assertNull(store.trip)

        model().drive()
        time += 7 * 60 * 60 * 1000L
        assertNull(model().state.value.resumable)
        assertNull(store.trip)
    }

    @Test
    fun `the map turns dark only while driving after sunset, unless switched off`() {
        val model = model()
        model.drive()
        assertFalse(model.state.value.night)
        time = amman(21)
        model.onPosition(here)
        assertTrue(model.state.value.night)
        model.updateSettings(model.state.value.settings.copy(nightMap = false))
        assertFalse(model.state.value.night)
        model.updateSettings(model.state.value.settings.copy(nightMap = true))
        model.endTrip()
        assertFalse(model.state.value.night)
    }
}
