package jo.saferoad.core

import kotlinx.serialization.Serializable

/** What the driver wants to stay away from. */
@Serializable
data class AvoidOptions(
    val highways: Boolean = true,
    val mainRoads: Boolean = true,
    val secondaryRoads: Boolean = false,
    val tunnels: Boolean = true,
    val bridges: Boolean = false,
    /** Strict accepts very long detours; otherwise short stretches are tolerated. */
    val strict: Boolean = true,
    val roundabouts: Boolean = false,
    /** Places whose street the driver marked as distressing. */
    val blocked: List<LatLng> = emptyList(),
)

@Serializable
enum class Hazard { HIGHWAY, MAIN_ROAD, SECONDARY_ROAD, TUNNEL, BRIDGE, MARKED, ROUNDABOUT }

/** A stretch of the route that the driver asked to avoid but could not be. */
@Serializable
data class Exposure(val hazard: Hazard, val startPoint: Int, val endPoint: Int, val meters: Double)

@Serializable
enum class Maneuver { DEPART, STRAIGHT, SLIGHT_LEFT, LEFT, SHARP_LEFT, SLIGHT_RIGHT, RIGHT, SHARP_RIGHT, U_TURN, ROUNDABOUT, ARRIVE }

@Serializable
data class Step(
    val maneuver: Maneuver,
    val street: String,
    /** Index in [Route.points] where the manoeuvre happens. */
    val point: Int,
    /** Metres driven after this manoeuvre until the next one. */
    val meters: Double,
    /** A nearby place to recognise the turn by, for streets without a name. */
    val landmark: String = "",
    /** Which exit to take from a roundabout, counting from 1; 0 when unknown. */
    val exit: Int = 0,
)

@Serializable
data class Route(
    val points: List<LatLng>,
    val meters: Double,
    val seconds: Double,
    val exposures: List<Exposure>,
    val steps: List<Step>,
) {
    val exposedMeters: Double get() = exposures.sumOf { it.meters }
}

@Serializable
data class RouteRequest(
    val from: LatLng,
    val to: LatLng,
    val avoid: AvoidOptions = AvoidOptions(),
    /** Compass direction the car is moving in, so that a new route does not start backwards. */
    val heading: Double? = null,
)

/** The kinds of way offered to a destination, calmest first. */
enum class RouteKind {
    /** Exactly what the driver asked to avoid, as strictly as they chose. */
    CALM,

    /** Another calm way over different streets. */
    ALTERNATIVE,

    /** Accepts short stretches of unwanted roads to save time. */
    BALANCED,

    /** The quick way. Tunnels and marked streets are still avoided. */
    DIRECT,
}

data class RouteOption(val kind: RouteKind, val route: Route)

/** The ways found, or why there are none. */
data class RouteOptions(val options: List<RouteOption>, val failure: RouteResult? = null)

sealed interface RouteResult {
    data class Success(val route: Route) : RouteResult

    /** The start or the destination is nowhere near a drivable road. */
    data class OffNetwork(val isOrigin: Boolean) : RouteResult

    data object NoRoute : RouteResult
}
