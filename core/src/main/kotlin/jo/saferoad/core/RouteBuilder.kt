package jo.saferoad.core

import kotlin.math.abs
import kotlin.math.sin

/** Converts the edges found by the router into geometry, warnings and instructions. */
internal class RouteBuilder(private val graph: Graph, private val model: CostModel) {

    fun build(path: IntArray, start: Snap, end: Snap): Route {
        val points = ArrayList<LatLng>()
        val exposures = ArrayList<Exposure>()
        val turns = ArrayList<Step>()
        var seconds = 0.0
        var meters = 0.0
        val turnDistances = ArrayList<Double>()
        var roundaboutStep = -1
        var exits = 0
        val spots = ArrayList<Spot>()
        var steepBefore = false
        var bridgeBefore = false

        /** A divided road is crossed in two halves; that is one crossing to the driver. */
        fun crossing(kind: SpotKind, point: Int) {
            val last = spots.lastOrNull { it.kind == SpotKind.CROSSING || it.kind == SpotKind.SIGNAL_CROSSING }
            if (last != null && meters - last.meters < SAME_CROSSING) {
                if (kind == SpotKind.SIGNAL_CROSSING) spots[spots.indexOf(last)] = last.copy(kind = kind)
            } else {
                spots.add(Spot(kind, point, meters))
            }
        }

        path.forEachIndexed { index, directed ->
            val edge = directed shr 1
            val shape = shapeOf(directed, index == 0, index == path.lastIndex, start, end)
            val length = shape.zipWithNext { a, b -> Geo.distance(a, b) }.sum()
            val first = maxOf(points.size - 1, 0)

            if (index == 0) {
                turns.add(Step(Maneuver.DEPART, graph.name(edge), 0, 0.0))
                turnDistances.add(0.0)
                points.addAll(shape)
            } else {
                val before = path[index - 1]
                val node = graph.head(before)
                if (graph.crosses(node, before shr 1, edge, model.crossingLimit)) {
                    val lights = graph.isSignalled(node)
                    crossing(if (lights) SpotKind.SIGNAL_CROSSING else SpotKind.CROSSING, points.size - 1)
                }
                val wasRound = graph.has(before shr 1, EdgeFlag.ROUNDABOUT)
                val isRound = graph.has(edge, EdgeFlag.ROUNDABOUT)
                // Each way out that is passed counts as an exit.
                if (wasRound) graph.forEachOutgoing(graph.head(before)) {
                    if (it != before xor 1 && !graph.has(it shr 1, EdgeFlag.ROUNDABOUT)) exits++
                }
                when {
                    isRound && !wasRound -> {
                        roundaboutStep = turns.size
                        spots.add(Spot(SpotKind.ROUNDABOUT, points.size - 1, meters))
                        exits = 0
                        turns.add(Step(Maneuver.ROUNDABOUT, "", points.size - 1, 0.0))
                        turnDistances.add(meters)
                    }
                    // One instruction covers the whole roundabout, completed on the way out.
                    wasRound && roundaboutStep >= 0 -> if (!isRound) {
                        turns[roundaboutStep] = turns[roundaboutStep].copy(street = graph.name(edge), exit = exits)
                        roundaboutStep = -1
                    }
                    !wasRound -> maneuver(before, directed, points, shape)?.let {
                        turns.add(Step(it, graph.name(edge), points.size - 1, 0.0))
                        turnDistances.add(meters)
                    }
                }
                points.addAll(shape.drop(1))
            }

            val steep = graph.has(edge, EdgeFlag.STEEP)
            if (steep && !steepBefore) spots.add(Spot(SpotKind.STEEP, first, meters))
            steepBefore = steep
            val bridge = graph.has(edge, EdgeFlag.BRIDGE)
            if (bridge && !bridgeBefore) spots.add(Spot(SpotKind.BRIDGE, first, meters))
            bridgeBefore = bridge

            val hazard = model.hazard(edge)
            if (hazard != null && length > 0) {
                val last = exposures.lastOrNull()
                if (last != null && last.hazard == hazard && last.endPoint == first) {
                    exposures[exposures.lastIndex] =
                        last.copy(endPoint = points.lastIndex, meters = last.meters + length)
                } else {
                    exposures.add(Exposure(hazard, first, points.lastIndex, length))
                }
            }
            meters += length
            seconds += length / (graph.speed[edge].toInt() / 3.6)
        }

        turns.add(Step(Maneuver.ARRIVE, "", points.lastIndex, 0.0))
        turnDistances.add(meters)
        mergeTurnArounds(points, turns, turnDistances)
        val steps = turns.mapIndexed { i, step ->
            step.copy(meters = if (i < turns.lastIndex) turnDistances[i + 1] - turnDistances[i] else 0.0)
        }
        return Route(points, meters, seconds, exposures, steps, spots)
    }

    /**
     * Turning back on a divided road is two quick turns through a gap in the median.
     * Saying "turn left" there would mislead, so it becomes a single U-turn.
     */
    private fun mergeTurnArounds(points: List<LatLng>, turns: MutableList<Step>, distances: MutableList<Double>) {
        val along = DoubleArray(points.size)
        for (i in 1 until points.size) along[i] = along[i - 1] + Geo.distance(points[i - 1], points[i])

        /** Direction of travel at [distance] metres from the start. */
        fun headingAt(distance: Double): Double {
            var i = 0
            while (i < points.size - 2 && along[i + 1] < distance) i++
            return Geo.bearing(points[i], points[i + 1])
        }

        fun pointAt(distance: Double): LatLng {
            val d = distance.coerceIn(0.0, along.last())
            var i = 0
            while (i < points.size - 2 && along[i + 1] < d) i++
            val span = along[i + 1] - along[i]
            return Geo.interpolate(points[i], points[i + 1], if (span == 0.0) 0.0 else (d - along[i]) / span)
        }

        /** How far apart the road driven in and the road driven out lie, sideways. */
        fun sideways(distance: Double): Double {
            val into = pointAt(distance - TURN_BEFORE)
            val out = pointAt(distance + TURN_AFTER)
            val off = Math.toRadians(Geo.bearing(into, out) - headingAt(distance - TURN_BEFORE))
            return abs(Geo.distance(into, out) * sin(off))
        }

        var index = 1
        while (index < turns.lastIndex) {
            val at = distances[index]
            val change = (headingAt(at + TURN_AFTER) - headingAt(at - TURN_BEFORE) + 540) % 360 - 180
            // Far apart legs are two ordinary turns around a block, not a U-turn.
            if (turns[index].maneuver != Maneuver.ROUNDABOUT && abs(change) > 150 && sideways(at) <= MEDIAN_WIDTH) {
                turns[index] = turns[index].copy(maneuver = Maneuver.U_TURN)
                while (index + 1 < turns.lastIndex && distances[index + 1] - at < TURN_AFTER &&
                    turns[index + 1].maneuver != Maneuver.ROUNDABOUT
                ) {
                    turns[index] = turns[index].copy(street = turns[index + 1].street)
                    turns.removeAt(index + 1)
                    distances.removeAt(index + 1)
                }
            }
            index++
        }
    }

    /** Geometry of a directed edge, trimmed to the snapped start and end. */
    private fun shapeOf(directed: Int, isFirst: Boolean, isLast: Boolean, start: Snap, end: Snap): List<LatLng> {
        val edge = directed shr 1
        var shape = graph.points(edge)
        // Trim in storage direction, then orient.
        var lowSegment = 0
        var lowPoint: LatLng? = null
        var highSegment = shape.size - 2
        var highPoint: LatLng? = null
        val forward = directed and 1 == 0
        if (isFirst) {
            if (forward) { lowSegment = start.segment; lowPoint = start.point }
            else { highSegment = start.segment; highPoint = start.point }
        }
        if (isLast) {
            if (forward) { highSegment = end.segment; highPoint = end.point }
            else { lowSegment = end.segment; lowPoint = end.point }
        }
        if (lowPoint != null || highPoint != null) {
            val trimmed = ArrayList<LatLng>()
            trimmed.add(lowPoint ?: shape[0])
            for (i in lowSegment + 1..highSegment) trimmed.add(shape[i])
            trimmed.add(highPoint ?: shape.last())
            shape = trimmed
        }
        return if (forward) shape else shape.asReversed()
    }

    private fun maneuver(before: Int, after: Int, done: List<LatLng>, next: List<LatLng>): Maneuver? {
        if (after == before xor 1) return Maneuver.U_TURN
        val node = graph.head(before)
        if (done.size < 2 || next.size < 2) return null
        val incoming = Geo.bearing(done[done.size - 2], done.last())
        val outgoing = Geo.bearing(next[0], next[1])
        val angle = (outgoing - incoming + 540) % 360 - 180
        // A junction offers more than one way onwards, not counting the way we came.
        var choices = 0
        graph.forEachOutgoing(node) { if (it != before xor 1) choices++ }
        val junction = choices > 1
        val newName = graph.name(after shr 1).let { it.isNotEmpty() && it != graph.name(before shr 1) }
        val turn = when {
            abs(angle) < 25 -> Maneuver.STRAIGHT
            abs(angle) > 165 -> Maneuver.U_TURN
            angle < 0 -> if (angle > -50) Maneuver.SLIGHT_LEFT else if (angle > -125) Maneuver.LEFT else Maneuver.SHARP_LEFT
            else -> if (angle < 50) Maneuver.SLIGHT_RIGHT else if (angle < 125) Maneuver.RIGHT else Maneuver.SHARP_RIGHT
        }
        return when {
            turn == Maneuver.STRAIGHT -> turn.takeIf { newName }
            junction || newName -> turn
            else -> null // a bend in the same road needs no instruction
        }
    }

    private companion object {
        const val TURN_BEFORE = 20.0
        const val TURN_AFTER = 45.0
        const val MEDIAN_WIDTH = 30.0
        const val SAME_CROSSING = 45.0
    }
}
