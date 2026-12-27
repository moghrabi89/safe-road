package jo.saferoad.core

import kotlin.math.abs

/** Where the driver is along a route. */
data class Progress(
    /** The next manoeuvre ahead. */
    val next: Step,
    val metersToNext: Double,
    val remainingMeters: Double,
    val offRoute: Boolean,
    val arrived: Boolean,
    /** The nearest unavoidable stretch ahead, with the distance to it (0 when inside). */
    val hazardAhead: Pair<Exposure, Double>?,
    /** The next roundabout, crossing, bridge or slope, with the distance to it. */
    val spotAhead: Pair<Spot, Double>? = null,
    /** The position drawn onto the route; null when the car has left it. */
    val onRoute: LatLng? = null,
    /** Which way the route runs where the car is. */
    val bearing: Double = 0.0,
    /** Metres between the car and the route. */
    val strayed: Double = 0.0,
)

/** Follows GPS fixes along a route. Not thread safe. */
class Navigator(val route: Route) {
    private val along = DoubleArray(route.points.size).also {
        for (i in 1 until it.size) it[i] = it[i - 1] + Geo.distance(route.points[i - 1], route.points[i])
    }
    private var travelled = 0.0

    /**
     * [heading] is the direction of travel when the car is clearly moving, and [accuracy]
     * the uncertainty of the fix in metres.
     */
    fun update(position: LatLng, heading: Double? = null, accuracy: Double? = null): Progress {
        var bestSegment = -1
        var bestPoint = route.points.first()
        var bestDistance = Double.MAX_VALUE
        var bestScore = Double.MAX_VALUE
        var bestAlong = travelled
        for (i in 0 until route.points.size - 1) {
            // Ignore road already driven, so that loops and U-turns do not jump backwards.
            if (along[i + 1] < travelled - BACKTRACK) continue
            val a = route.points[i]
            val b = route.points[i + 1]
            val t = Geo.projectFraction(position, a, b)
            val point = Geo.interpolate(a, b, t)
            val d = Geo.distance(position, point)
            // Where a route passes the same spot twice, take the part that is coming up and runs
            // the way the car is heading, not a later or an opposite pass.
            val against = heading != null && abs((heading - Geo.bearing(a, b) + 540) % 360 - 180) > 90
            val later = along[i] > travelled + LOOK_AHEAD
            val score = d + (if (against) OTHER_PASS else 0.0) + (if (later) OTHER_PASS else 0.0)
            if (score < bestScore - 1) {
                bestScore = score
                bestDistance = d
                bestSegment = i
                bestPoint = point
                bestAlong = along[i] + (along[i + 1] - along[i]) * t
            }
        }
        val bearing = if (bestSegment < 0) 0.0 else Geo.bearing(route.points[bestSegment], route.points[bestSegment + 1])
        // A rough fix proves little; a sharp one can tell the next street apart.
        val limit = ((accuracy ?: 20.0) * 1.5).coerceIn(MIN_OFF_ROUTE, MAX_OFF_ROUTE)
        val turned = heading?.let { abs((it - bearing + 540) % 360 - 180) } ?: 0.0
        val offRoute = bestDistance > limit ||
            (turned > TURNED_AWAY && bestDistance > NEAR) || turned > WRONG_WAY
        if (!offRoute) travelled = bestAlong

        val total = along.last()
        val next = route.steps.firstOrNull { it.maneuver != Maneuver.DEPART && along[it.point] > travelled + 5 }
            ?: route.steps.last()
        val hazard = route.exposures.firstOrNull { along[it.endPoint] > travelled }
        val spot = route.spots.firstOrNull { along[it.point] > travelled + 5 }
        return Progress(
            next = next,
            metersToNext = maxOf(0.0, along[next.point] - travelled),
            remainingMeters = total - travelled,
            offRoute = offRoute,
            arrived = !offRoute && total - travelled < ARRIVAL,
            hazardAhead = hazard?.let { it to maxOf(0.0, along[it.startPoint] - travelled) },
            spotAhead = spot?.let { it to along[it.point] - travelled },
            onRoute = bestPoint.takeIf { !offRoute },
            bearing = bearing,
            strayed = bestDistance,
        )
    }

    private companion object {
        const val MIN_OFF_ROUTE = 25.0
        const val MAX_OFF_ROUTE = 50.0
        const val TURNED_AWAY = 60.0
        const val WRONG_WAY = 135.0
        const val NEAR = 15.0
        const val BACKTRACK = 30.0
        const val ARRIVAL = 25.0
        const val LOOK_AHEAD = 250.0
        const val OTHER_PASS = 12.0
    }
}
