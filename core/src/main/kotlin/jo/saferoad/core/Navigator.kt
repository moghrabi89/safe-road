package jo.saferoad.core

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
)

/** Follows GPS fixes along a route. Not thread safe. */
class Navigator(val route: Route) {
    private val along = DoubleArray(route.points.size).also {
        for (i in 1 until it.size) it[i] = it[i - 1] + Geo.distance(route.points[i - 1], route.points[i])
    }
    private var travelled = 0.0

    fun update(position: LatLng): Progress {
        var bestDistance = Double.MAX_VALUE
        var bestAlong = travelled
        for (i in 0 until route.points.size - 1) {
            // Ignore road already driven, so that loops and U-turns do not jump backwards.
            if (along[i + 1] < travelled - BACKTRACK) continue
            val a = route.points[i]
            val b = route.points[i + 1]
            val t = Geo.projectFraction(position, a, b)
            val d = Geo.distance(position, Geo.interpolate(a, b, t))
            if (d < bestDistance - 1) {
                bestDistance = d
                bestAlong = along[i] + (along[i + 1] - along[i]) * t
            }
        }
        val offRoute = bestDistance > OFF_ROUTE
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
        )
    }

    private companion object {
        const val OFF_ROUTE = 45.0
        const val BACKTRACK = 30.0
        const val ARRIVAL = 25.0
    }
}
