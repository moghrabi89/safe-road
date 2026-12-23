package jo.saferoad.app

import android.app.Application
import jo.saferoad.app.platform.OfflineEngine
import org.maplibre.android.MapLibre

class SafeRoadApplication : Application() {
    /** Shared so that the road network is loaded only once per process. */
    val engine by lazy { OfflineEngine(this) }

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
    }
}
