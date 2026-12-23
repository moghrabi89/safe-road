package jo.saferoad.core

import kotlinx.serialization.Serializable
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
data class LatLng(val lat: Double, val lon: Double)

object Geo {
    private const val EARTH_RADIUS = 6_371_000.0
    const val METERS_PER_DEGREE = 111_195.0

    fun distance(a: LatLng, b: LatLng): Double = distance(a.lat, a.lon, b.lat, b.lon)

    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = sin((p2 - p1) / 2)
        val dl = sin(Math.toRadians(lon2 - lon1) / 2)
        val h = dp * dp + cos(p1) * cos(p2) * dl * dl
        return 2 * EARTH_RADIUS * asin(min(1.0, sqrt(h)))
    }

    /** Compass bearing in degrees, 0 = north. */
    fun bearing(a: LatLng, b: LatLng): Double {
        val dx = (b.lon - a.lon) * cos(Math.toRadians(a.lat))
        val dy = b.lat - a.lat
        return (Math.toDegrees(atan2(dx, dy)) + 360) % 360
    }

    /** Position (0..1) along segment a-b of the point closest to p. */
    fun projectFraction(p: LatLng, a: LatLng, b: LatLng): Double {
        val scale = cos(Math.toRadians(a.lat))
        val dx = (b.lon - a.lon) * scale
        val dy = b.lat - a.lat
        val length = dx * dx + dy * dy
        if (length == 0.0) return 0.0
        val t = ((p.lon - a.lon) * scale * dx + (p.lat - a.lat) * dy) / length
        return t.coerceIn(0.0, 1.0)
    }

    fun interpolate(a: LatLng, b: LatLng, t: Double) =
        LatLng(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
}
