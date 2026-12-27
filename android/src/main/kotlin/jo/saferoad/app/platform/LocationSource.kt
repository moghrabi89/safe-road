package jo.saferoad.app.platform

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import jo.saferoad.core.LatLng

/** GPS through the system service, so no Google Play Services are required. */
class LocationSource(context: Context, private val onPosition: (LatLng, Double?, Double?) -> Unit) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var lastGps = 0L
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // Network fixes are coarse: use them only while GPS is silent.
            val gps = location.provider == LocationManager.GPS_PROVIDER
            if (gps) lastGps = location.time else if (location.time - lastGps < 10_000) return
            // A direction is only trustworthy once the car is clearly moving.
            val heading = location.bearing.toDouble().takeIf { location.hasBearing() && location.speed > 2f }
            val accuracy = location.accuracy.toDouble().takeIf { location.hasAccuracy() }
            onPosition(LatLng(location.latitude, location.longitude), heading, accuracy)
        }

        // Required on Android 10 and older.
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    /** The caller must hold the fine or coarse location permission. */
    @SuppressLint("MissingPermission")
    fun start() {
        stop()
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            if (provider !in manager.allProviders) continue
            // GPS is refused when only the approximate location was granted.
            runCatching {
                manager.getLastKnownLocation(provider)
                    ?.takeIf { System.currentTimeMillis() - it.time < 120_000 }
                    ?.let(listener::onLocationChanged)
                manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper())
            }
        }
    }

    fun stop() = manager.removeUpdates(listener)
}
