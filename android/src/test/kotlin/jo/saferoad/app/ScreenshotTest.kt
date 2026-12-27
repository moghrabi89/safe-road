package jo.saferoad.app

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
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
import jo.saferoad.core.RouteResult
import jo.saferoad.core.Spot
import jo.saferoad.core.SpotKind
import jo.saferoad.core.RouteOption
import jo.saferoad.core.RouteKind
import jo.saferoad.core.Hazard
import jo.saferoad.core.Exposure
import jo.saferoad.app.ui.OfflineMapsUi
import jo.saferoad.app.ui.OfflineMapsContent
import jo.saferoad.app.offline.OfflineState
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

    /** The ways the router really finds from downtown to the university. */
    private fun engine() = FakeEngine().apply {
        fun way(kind: RouteKind, minutes: Int, meters: Int, exposed: Int) = RouteOption(
            kind,
            sampleRoute.copy(
                // Each way runs over its own streets, or the app would not show it as another.
                points = sampleRoute.points.map { LatLng(it.lat, it.lon + kind.ordinal * 0.001) },
                seconds = minutes * 60.0,
                meters = meters.toDouble(),
                exposures = if (exposed == 0) emptyList() else listOf(Exposure(Hazard.MAIN_ROAD, 1, 2, exposed.toDouble())),
            ),
        )
        result = RouteResult.Success(
            way(RouteKind.CALM, 20, 12200, 0).route.copy(
                spots = listOf(Spot(SpotKind.ROUNDABOUT, 1, 556.0), Spot(SpotKind.SIGNAL_CROSSING, 2, 1100.0)),
            ),
        )
        extra = listOf(
            way(RouteKind.ALTERNATIVE, 22, 14400, 0),
            way(RouteKind.BALANCED, 18, 12000, 31),
            way(RouteKind.DIRECT, 11, 10000, 7700),
        )
    }

    private val places = Settings(
        welcomed = true,
        home = cafe,
        favorites = listOf(cafe.copy(name = "بيت أمي", location = LatLng(31.96, 35.9))),
        history = listOf(Visit(cafe.copy(name = "مستشفى الأردن", location = LatLng(31.97, 35.9)), 1_700_000_000_000)),
    )

    private fun capture(name: String, background: String = "map_over", prepare: (AppViewModel) -> Unit) {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val model = AppViewModel(engine(), MemoryStore(places), {})
        prepare(model)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SafeRoadTheme {
                val state by model.state.collectAsState()
                MainScreen(state, model, OfflineMapsUi(OfflineState(), {}, {}, {})) { FakeMap(background) }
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
    fun preview() = capture("preview", "map_options") {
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
    fun confirming() = capture("confirming", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
        it.select(it.state.value.options.first { option -> option.route.exposedMeters > 1000 }.kind)
    }

    @Test
    fun floating() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val model = AppViewModel(engine(), MemoryStore(places), {})
        model.onPosition(LatLng(31.95, 35.91))
        model.choose(cafe)
        model.startNavigation()
        model.onPosition(LatLng(31.953, 35.91))
        val driving = model.state.value
        compose.setContent {
            SafeRoadTheme {
                androidx.compose.foundation.layout.Box(
                    androidx.compose.ui.Modifier.size(180.dp, 240.dp),
                ) { jo.saferoad.app.ui.FloatingTrip(driving) { FakeMap("map_nav") } }
            }
        }
        compose.onRoot().captureRoboImage("../docs/screenshots/floating.png")
    }

    @Test
    fun night() = capture("night", "map_night") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
    }

    @Test
    fun resume() = capture("resume", "map_home") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.endTrip(interrupted = true)
    }

    @Test
    fun choosing() = capture("choosing", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
        it.showOptions()
    }

    @Test
    fun offline() {
        compose.setContent {
            SafeRoadTheme {
                androidx.compose.material3.Surface {
                    OfflineMapsContent(OfflineMapsUi(OfflineState(setOf("jordan"), "amman-west", 0.45f), {}, {}, {}))
                }
            }
        }
        compose.mainClock.autoAdvance = false
        compose.onRoot().captureRoboImage("../docs/screenshots/offline.png")
    }

    @Test
    fun places() {
        val model = AppViewModel(engine(), MemoryStore(places), {})
        compose.setContent {
            SafeRoadTheme {
                androidx.compose.material3.Surface { jo.saferoad.app.ui.PlacesContent(places, model) {} }
            }
        }
        compose.onRoot().captureRoboImage("../docs/screenshots/places.png")
    }

    @Test
    fun picking() = capture("picking", "map_home") { it.startPicking() }

    @Test
    fun panic() = capture("panic", "map_nav") {
        it.updateSettings(places.copy(contactName = "أحمد", contactPhone = "0790000000"))
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.startNavigation()
        it.onPosition(LatLng(31.953, 35.91))
        it.panic()
    }

    @Test
    fun review() = capture("review", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.rateBefore(7)
        it.startNavigation()
        it.endTrip()
    }

    @Test
    fun tour() = capture("tour", "map_nav") {
        it.onPosition(LatLng(31.95, 35.91))
        it.choose(cafe)
        it.tour(0)
    }

    @Test
    fun support() {
        val settings = Settings(
            welcomed = true, contactName = "أحمد", contactPhone = "0790000000",
            practice = jo.saferoad.core.Practice(Hazard.ROUNDABOUT, 100),
            journal = listOf(TripRecord(0, 4200, before = 7, after = 4)),
        )
        compose.setContent {
            SafeRoadTheme {
                androidx.compose.material3.Surface { jo.saferoad.app.ui.SupportSettings(settings, {}, {}) }
            }
        }
        compose.onRoot().captureRoboImage("../docs/screenshots/support.png")
    }

    @Test
    fun welcome() {
        compose.setContent { SafeRoadTheme { WelcomeScreen(AvoidOptions()) {} } }
        compose.onRoot().captureRoboImage("../docs/screenshots/welcome.png")
    }

    @Test
    fun settings() {
        compose.setContent { SafeRoadTheme { androidx.compose.material3.Surface { SettingsContent(Settings(), {}) } } }
        compose.onRoot().captureRoboImage("../docs/screenshots/settings.png")
    }
}
