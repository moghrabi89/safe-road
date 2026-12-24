package jo.saferoad.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import jo.saferoad.app.platform.NavigationHost
import jo.saferoad.app.platform.NavigationService
import jo.saferoad.core.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TrackingApplication : android.app.Application(), NavigationHost {
    override val navigation by lazy { AppViewModel(FakeEngine(), MemoryStore(), {}) }
    var stopped = false
    override fun trackingStopped() {
        stopped = true
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TrackingApplication::class)
class NavigationServiceTest {
    private val app get() = RuntimeEnvironment.getApplication() as TrackingApplication

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun driving() = app.navigation.apply {
        onPosition(LatLng(31.95, 35.91))
        choose(cafe)
        startNavigation()
    }

    private fun text() = shadowOf(app.getSystemService(NotificationManager::class.java))
        .getNotification(NavigationService.ID).extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test
    fun `shows the next instruction and stops itself when the trip ends`() {
        val model = driving()
        val service = Robolectric.buildService(NavigationService::class.java).create().startCommand(0, 1).get()
        assertNotNull(shadowOf(service).lastForegroundNotification)
        model.onPosition(LatLng(31.953, 35.91))
        assertContains(text(), "انعطف يميناً")
        model.back()
        assertTrue(shadowOf(service).isStoppedBySelf)
    }

    @Test
    fun `the notification button ends the trip`() {
        val model = driving()
        val end = Intent(app, NavigationService::class.java).setAction(NavigationService.ACTION_END)
        val controller = Robolectric.buildService(NavigationService::class.java, end).create().startCommand(0, 1)
        assertEquals(Screen.PREVIEW, model.state.value.screen)
        controller.destroy()
        assertTrue(app.stopped)
    }
}
