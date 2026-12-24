package jo.saferoad.app

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import jo.saferoad.app.platform.LocationSource
import jo.saferoad.app.platform.NavigationHost
import jo.saferoad.app.platform.NavigationService
import jo.saferoad.app.platform.OfflineEngine
import jo.saferoad.app.platform.Speaker
import org.maplibre.android.MapLibre

/**
 * Holds what has to outlive the screen: guidance, location and voice keep working while
 * the screen is off, kept alive by [NavigationService].
 */
class SafeRoadApplication : Application(), NavigationHost {
    private val speaker by lazy { Speaker(this) }
    val location by lazy { LocationSource(this) { position, heading -> navigation.onPosition(position, heading) } }

    override val navigation by lazy {
        AppViewModel(
            OfflineEngine(this),
            PreferencesStore(getSharedPreferences("settings", MODE_PRIVATE)),
            { speaker.speak(it) },
        )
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
