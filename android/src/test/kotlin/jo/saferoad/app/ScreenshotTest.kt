package jo.saferoad.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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

    private fun capture(name: String, prepare: (AppViewModel) -> Unit) {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val model = AppViewModel(FakeEngine(), MemoryStore(), {})
        prepare(model)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SafeRoadTheme {
                val state by model.state.collectAsState()
                MainScreen(state, model) { FakeMap() }
            }
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("../docs/screenshots/$name.png")
    }

    @Composable
    private fun FakeMap() {
        Canvas(Modifier.fillMaxSize().background(Color(0xFFF1EFEA))) {
            val step = size.width / 5
            var x = step / 2
            while (x < size.width) {
                drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 18f, StrokeCap.Round)
                x += step
            }
            var y = step / 2
            while (y < size.height) {
                drawLine(Color.White, Offset(0f, y), Offset(size.width, y), 18f, StrokeCap.Round)
                y += step
            }
        }
    }

    @Test
    fun preview() = capture("preview") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
    }

    @Test
    fun navigation() = capture("navigation") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
    }

    @Test
    fun rest() = capture("rest") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
        it.rest()
    }

    @Test
    fun welcome() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val model = AppViewModel(FakeEngine(), MemoryStore(Settings()), {})
        compose.setContent {
            SafeRoadTheme {
                val state by model.state.collectAsState()
                MainScreen(state, model) { FakeMap() }
            }
        }
        compose.onNode(androidx.compose.ui.test.isDialog()).captureRoboImage("../docs/screenshots/welcome.png")
    }

    @Test
    fun settings() {
        compose.setContent { SafeRoadTheme { androidx.compose.material3.Surface { SettingsContent(Settings()) {} } } }
        compose.onRoot().captureRoboImage("../docs/screenshots/settings.png")
    }
}
