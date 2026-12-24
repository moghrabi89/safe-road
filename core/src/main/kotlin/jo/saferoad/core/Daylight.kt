package jo.saferoad.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Whether it is dark at a place, from the position of the sun; no network or tables. */
object Daylight {
    fun isDark(epochMillis: Long, place: LatLng): Boolean = sunElevation(epochMillis, place) < -4

    /** Degrees of the sun above the horizon (low precision solar almanac formulae). */
    fun sunElevation(epochMillis: Long, place: LatLng): Double {
        val days = epochMillis / 86_400_000.0 + 2440587.5 - 2451545.0
        val anomaly = Math.toRadians((357.528 + 0.9856003 * days) % 360)
        val longitude = Math.toRadians(
            (280.460 + 0.9856474 * days) % 360 + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly),
        )
        val tilt = Math.toRadians(23.439 - 0.0000004 * days)
        val declination = asin(sin(tilt) * sin(longitude))
        val ascension = Math.toDegrees(atan2(cos(tilt) * sin(longitude), cos(longitude)))
        val siderealHours = (18.697374558 + 24.06570982441908 * days) % 24
        val hourAngle = Math.toRadians(siderealHours * 15 + place.lon - ascension)
        val latitude = Math.toRadians(place.lat)
        return Math.toDegrees(
            asin(sin(latitude) * sin(declination) + cos(latitude) * cos(declination) * cos(hourAngle)),
        )
    }
}
