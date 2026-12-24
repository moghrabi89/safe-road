package jo.saferoad.app

import androidx.compose.foundation.layout.fillMaxSize
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import jo.saferoad.app.ui.WelcomeScreen
import jo.saferoad.core.AvoidOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import jo.saferoad.app.ui.MainScreen
import jo.saferoad.app.ui.SafeRoadTheme
import jo.saferoad.app.ui.SettingsContent
import jo.saferoad.core.LatLng
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the screens on the JVM; the real map cannot run here, so a drawing stands in. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A plain Application: MapLibre needs native libraries that only exist on a phone.
@Config(sdk = [34], qualifiers = "ar-w400dp-h860dp-xhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun capture(name: String, background: String = "map_over", prepare: (AppViewModel) -> Unit) {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val model = AppViewModel(FakeEngine(), MemoryStore(), {})
        prepare(model)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SafeRoadTheme {
                val state by model.state.collectAsState()
                MainScreen(state, model) { FakeMap(background) }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("../docs/screenshots/$name.png")
    }

    /** A picture of the real map in the app's own style, rendered in a browser. */
    @Composable
    private fun FakeMap(name: String = "map_over") {
        val bitmap = remember(name) {
            javaClass.getResourceAsStream("/$name.png")!!.use(BitmapFactory::decodeStream).asImageBitmap()
        }
        Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }

    @Test
    fun explore() = capture("explore", "map_home") {}

    @Test
    fun preview() = capture("preview") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
    }

    @Test
    fun navigation() = capture("navigation", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
    }

    @Test
    fun rest() = capture("rest", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
        it.rest()
    }

    @Test
    fun welcome() {
        compose.setContent { SafeRoadTheme { WelcomeScreen(AvoidOptions()) {} } }
        compose.onRoot().captureRoboImage("../docs/screenshots/welcome.png")
    }

    @Test
    fun settings() {
        compose.setContent { SafeRoadTheme { androidx.compose.material3.Surface { SettingsContent(Settings()) {} } } }
        compose.onRoot().captureRoboImage("../docs/screenshots/settings.png")
    }
}
