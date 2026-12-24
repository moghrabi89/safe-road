package jo.saferoad.core

/**
 * Turns the driver's choices into edge costs. Unwanted roads are not removed but made
 * very expensive, so a destination that can only be reached through one is still
 * reachable, with the shortest possible exposure and an explicit warning.
 */
class CostModel(
    private val graph: Graph,
    private val options: AvoidOptions,
    /** When false tunnels are only penalised; used as a last resort. */
    val banTunnels: Boolean,
    /** Edges of the streets the driver marked. */
    private val marked: Set<Int> = emptySet(),
    /** Edges made a little dearer, to find a way over other streets. */
    private val penalised: Set<Int> = emptySet(),
    /** Edges around the places the driver keeps away from. */
    private val zoned: Set<Int> = emptySet(),
    /** A kind of road being practised: costs [easedFactor] instead of being shunned. */
    val eased: Hazard? = null,
    private val easedFactor: Double = 1.0,
) {
    private val strong = if (options.strict) 40.0 else 6.0

    /** Fixed cost of driving onto an unwanted road, so that brief crossings are not free. */
    val entrySeconds = if (options.strict) 180.0 else 20.0

    /** The hazard the driver wants to avoid on this edge, most distressing first. */
    fun hazard(edge: Int): Hazard? {
        val roadClass = graph.roadClass[edge].toInt()
        return when {
            options.tunnels && graph.has(edge, EdgeFlag.TUNNEL) -> Hazard.TUNNEL
            edge in marked -> Hazard.MARKED
            edge in zoned -> Hazard.TRIGGER
            options.highways && roadClass <= RoadClass.TRUNK -> Hazard.HIGHWAY
            options.mainRoads && roadClass == RoadClass.PRIMARY -> Hazard.MAIN_ROAD
            options.secondaryRoads && roadClass == RoadClass.SECONDARY -> Hazard.SECONDARY_ROAD
            options.bridges && graph.has(edge, EdgeFlag.BRIDGE) -> Hazard.BRIDGE
            options.roundabouts && graph.has(edge, EdgeFlag.ROUNDABOUT) -> Hazard.ROUNDABOUT
            options.steep && graph.has(edge, EdgeFlag.STEEP) -> Hazard.STEEP
            else -> null
        }
    }

    /** Cost in weighted seconds, or infinity when the edge must not be used. */
    fun cost(edge: Int): Double {
        val hazard = hazard(edge)
        if (hazard == Hazard.TUNNEL && banTunnels) return Double.POSITIVE_INFINITY
        val seconds = seconds(edge)
        var factor = when (hazard) {
            Hazard.TUNNEL -> 500.0
            Hazard.HIGHWAY -> strong * 1.5
            Hazard.MAIN_ROAD, Hazard.BRIDGE, Hazard.MARKED, Hazard.TRIGGER -> strong
            Hazard.STEEP -> strong / 4 // slopes are everywhere in Amman
            Hazard.ROUNDABOUT -> strong / 5
            Hazard.SECONDARY_ROAD -> strong / 2
            null -> 1.0
        }
        if (hazard == null) {
            // Even when allowed, wider roads are slightly less welcome than side streets.
            factor = when (graph.roadClass[edge].toInt()) {
                RoadClass.SECONDARY -> 1.6
                RoadClass.TERTIARY -> 1.15
                RoadClass.SERVICE -> 1.4 // do not cut through car parks and alleys
                RoadClass.TRACK, RoadClass.UNKNOWN -> 4.0
                else -> 1.0
            }
        }
        if (hazard != null && hazard == eased) factor = easedFactor
        if (graph.has(edge, EdgeFlag.UNPAVED)) factor *= 3.0
        if (edge in penalised) factor *= 1.8
        return seconds * factor
    }

    /** The widest road that counts as one to be crossed with care. */
    val crossingLimit =
        if (options.secondaryRoads) RoadClass.SECONDARY else RoadClass.PRIMARY

    /** What getting across a main road at [node] adds; lights make it far easier. */
    fun crossingSeconds(node: Int, arriving: Int, leaving: Int): Double = when {
        !options.crossings || !(options.mainRoads || options.highways) -> 0.0
        !graph.crosses(node, arriving, leaving, crossingLimit) -> 0.0
        graph.isSignalled(node) -> SIGNALLED_CROSSING_SECONDS
        else -> CROSSING_SECONDS
    }

    fun seconds(edge: Int): Double = graph.length[edge] / (graph.speed[edge].toInt() / 3.6)

    private companion object {
        const val CROSSING_SECONDS = 45.0
        const val SIGNALLED_CROSSING_SECONDS = 10.0
    }
}
