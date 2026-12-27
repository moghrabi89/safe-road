package jo.saferoad.app

import android.Manifest
import android.app.Application
import android.location.Location
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import jo.saferoad.app.platform.LocationSource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LocationSourceTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(LocationManager::class.java)
    private val fixes = ArrayList<Triple<Double, Double?, Double?>>()

    private fun send(provider: String, lat: Double, time: Long, speed: Float = 10f) {
        val fix = Location(provider).apply {
            latitude = lat
            longitude = 35.9
            this.time = time
            elapsedRealtimeNanos = time * 1_000_000
            this.speed = speed
            bearing = 90f
            accuracy = 7f
        }
        shadowOf(manager).simulateLocation(fix)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun `passes on direction only when moving, and prefers the satellites`() {
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        shadowOf(manager).setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        LocationSource(context) { at, heading, accuracy -> fixes.add(Triple(at.lat, heading, accuracy)) }.start()
        fixes.clear()

        send(LocationManager.GPS_PROVIDER, 31.1, 100_000)
        assertEquals(Triple<Double, Double?, Double?>(31.1, 90.0, 7.0), fixes.last())
        send(LocationManager.GPS_PROVIDER, 31.2, 101_000, speed = 0.5f)
        assertNull(fixes.last().second)
        send(LocationManager.NETWORK_PROVIDER, 31.3, 102_000) // satellites were heard a moment ago
        assertEquals(31.2, fixes.last().first)
        send(LocationManager.NETWORK_PROVIDER, 31.4, 120_000)
        assertEquals(31.4, fixes.last().first)
    }
}
