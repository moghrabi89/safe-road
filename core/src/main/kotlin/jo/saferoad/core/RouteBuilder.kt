package jo.saferoad.core

import kotlin.math.abs

/** Converts the edges found by the router into geometry, warnings and instructions. */
internal class RouteBuilder(private val graph: Graph, private val model: CostModel) {

    fun build(path: IntArray, start: Snap, end: Snap): Route {
        val points = ArrayList<LatLng>()
        val exposures = ArrayList<Exposure>()
        val turns = ArrayList<Step>()
        var seconds = 0.0
        var meters = 0.0
        val turnDistances = ArrayList<Double>()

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
                maneuver(path[index - 1], directed, points, shape)?.let {
                    turns.add(Step(it, graph.name(edge), points.size - 1, 0.0))
                    turnDistances.add(meters)
                }
                points.addAll(shape.drop(1))
            }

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
        val steps = turns.mapIndexed { i, step ->
            step.copy(meters = if (i < turns.lastIndex) turnDistances[i + 1] - turnDistances[i] else 0.0)
        }
        return Route(points, meters, seconds, exposures, steps)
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
        val junction = graph.outDegree(node) > 2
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
}
