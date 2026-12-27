package jo.saferoad.app

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import jo.saferoad.app.offline.OfflineMaps
import jo.saferoad.app.offline.offlineStyle
import jo.saferoad.app.platform.Connectivity
import jo.saferoad.app.platform.LocationSource
import jo.saferoad.app.platform.NavigationHost
import jo.saferoad.app.platform.NavigationService
import jo.saferoad.app.platform.OfflineEngine
import jo.saferoad.app.platform.Speaker
import jo.saferoad.app.platform.expandMapLink
import kotlinx.coroutines.MainScope
import org.maplibre.android.MapLibre
import java.io.File

/**
 * Holds what has to outlive the screen: guidance, location and voice keep working while
 * the screen is off, kept alive by [NavigationService].
 */
class SafeRoadApplication : Application(), NavigationHost {
    private val speaker by lazy { Speaker(this) }
    val location by lazy { LocationSource(this, { at, heading, accuracy -> navigation.onPosition(at, heading, accuracy) }) }

    override val navigation by lazy {
        AppViewModel(
            OfflineEngine(this),
            PreferencesStore(getSharedPreferences("settings", MODE_PRIVATE)),
            { speaker.speak(it) },
            expand = ::expandMapLink,
        )
    }

    private val mapFolder by lazy { File(filesDir, "offline") }
    val offlineMaps by lazy { OfflineMaps(mapFolder, MainScope()) }
    val connectivity by lazy { Connectivity(this) }

    /** The map styles that read the downloaded files. */
    val downloadedStyle by lazy { downloaded("soft_style.json") }
    val downloadedNightStyle by lazy { downloaded("soft_style_night.json") }

    private fun downloaded(asset: String): String {
        val style = assets.open(asset).bufferedReader().use { it.readText() }
        return offlineStyle(style, "file://${mapFolder.absolutePath}")
    }

    /** Whether the activity is on screen. */
    var visible = false

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
    }

    fun startTracking() {
        ContextCompat.startForegroundService(this, Intent(this, NavigationService::class.java))
    }

    override fun trackingStopped() {
        if (!visible) location.stop()
    }
}
