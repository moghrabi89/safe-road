package jo.saferoad.core

import kotlin.math.abs

/** Edge based A* (so that turn bans can be honoured) over a [Graph]. */
class Router(private val graph: Graph) {

    /** One way of the given [kind]. Warnings always follow what the driver asked to avoid. */
    fun route(request: RouteRequest, kind: RouteKind = RouteKind.CALM): RouteResult {
        val marked = markedEdges(request.avoid)
        return if (kind == RouteKind.ALTERNATIVE) {
            val calm = find(request, request.avoid, marked)
            val used = calm.path?.map { it shr 1 }?.toHashSet() ?: return calm.result
            find(request, request.avoid, marked, used).result
        } else {
            find(request, choices(request.avoid, kind), marked).result
        }
    }

    /** Every way worth offering: the calm one first, then those that really differ from it. */
    fun options(request: RouteRequest): RouteOptions {
        val marked = markedEdges(request.avoid)
        val calm = find(request, request.avoid, marked)
        val calmRoute = (calm.result as? RouteResult.Success)?.route ?: return RouteOptions(emptyList(), calm.result)
        val calmEdges = calm.path!!.map { it shr 1 }.toHashSet()
        val options = arrayListOf(RouteOption(RouteKind.CALM, calmRoute))
        val kept = arrayListOf(calmEdges)

        fun offer(kind: RouteKind, found: Found, sharedAtMost: Double, worthIt: (Route) -> Boolean) {
            val route = (found.result as? RouteResult.Success)?.route ?: return
            val edges = found.path!!.map { it shr 1 }.toHashSet()
            val length = edges.sumOf { graph.length[it].toDouble() }
            val tooAlike = kept.any { other ->
                edges.sumOf { if (it in other) graph.length[it].toDouble() else 0.0 } > length * sharedAtMost
            }
            if (!tooAlike && worthIt(route)) {
                options.add(RouteOption(kind, route))
                kept.add(edges)
            }
        }
        offer(RouteKind.ALTERNATIVE, find(request, request.avoid, marked, calmEdges), 0.75) {
            it.seconds <= calmRoute.seconds * 1.4 && it.exposedMeters <= calmRoute.exposedMeters + 300
        }
        // The other two are only worth their unwanted roads if they save real time.
        for (kind in listOf(RouteKind.BALANCED, RouteKind.DIRECT)) {
            offer(kind, find(request, choices(request.avoid, kind), marked), 0.9) {
                it.seconds < calmRoute.seconds * 0.92
            }
        }
        return RouteOptions(options)
    }

    private fun choices(avoid: AvoidOptions, kind: RouteKind) = when (kind) {
        RouteKind.CALM, RouteKind.ALTERNATIVE -> avoid
        RouteKind.BALANCED -> avoid.copy(strict = false)
        RouteKind.DIRECT -> avoid.copy(
            highways = false, mainRoads = false, secondaryRoads = false,
            bridges = false, roundabouts = false, strict = false,
        )
    }

    private class Found(val result: RouteResult, val path: IntArray? = null)

    private fun find(
        request: RouteRequest,
        choices: AvoidOptions,
        marked: Set<Int>,
        penalised: Set<Int> = emptySet(),
    ): Found {
        val strict = CostModel(graph, choices, banTunnels = choices.tunnels, marked, penalised)
        val start = snap(request.from, strict) ?: return Found(RouteResult.OffNetwork(isOrigin = true))
        val end = snap(request.to, strict) ?: return Found(RouteResult.OffNetwork(isOrigin = false))

        var path = search(start, end, strict, request.heading)
        if (path == null && choices.tunnels) {
            // Only reachable through a tunnel: route anyway and report it.
            val relaxed = CostModel(graph, choices, banTunnels = false, marked, penalised)
            path = search(start, end, relaxed, request.heading)
        }
        if (path == null) return Found(RouteResult.NoRoute)
        // Judged by the driver's own choices, whatever was used to search.
        val judge = CostModel(graph, request.avoid, banTunnels = false, marked)
        return Found(RouteResult.Success(RouteBuilder(graph, judge).build(path, start, end)), path)
    }

    /**
     * Places to pull over that are themselves calm: a road passes close by, and none of the
     * roads around the place is one the driver avoids.
     */
    fun restStops(places: PlaceIndex, near: LatLng, avoid: AvoidOptions, limit: Int = 3): List<Place> {
        val model = CostModel(graph, avoid, banTunnels = avoid.tunnels, markedEdges(avoid))
        return places.restStops(near, limit = REST_CANDIDATES).asSequence()
            .filter { graph.snap(it.location, REST_ACCESS) != null }
            .filter { graph.snap(it.location, REST_CLEARANCE) { edge -> model.hazard(edge) != null } == null }
            .take(limit)
            .toList()
    }

    fun hasStreet(point: LatLng): Boolean = graph.streetAround(point).isNotEmpty()

    private fun markedEdges(avoid: AvoidOptions): Set<Int> =
        avoid.blocked.flatMapTo(HashSet()) { graph.streetAround(it) }

    /** Prefers a calm road when one is about as close as the absolute nearest road. */
    private fun snap(position: LatLng, model: CostModel): Snap? {
        val nearest = graph.snap(position) ?: return null
        if (model.hazard(nearest.edge) == null) return nearest
        val calm = graph.snap(position, nearest.distance + CALM_SNAP_SLACK) { model.hazard(it) == null }
        return calm ?: nearest
    }

    /** Returns the directed edges from [start] to [end], or null. */
    private fun search(start: Snap, end: Snap, model: CostModel, heading: Double?): IntArray? {
        val states = graph.edgeCount * 2
        val best = DoubleArray(states) { Double.POSITIVE_INFINITY }
        val previous = IntArray(states) { -1 }
        val queue = MinHeap()
        val target = end.point

        fun heuristic(node: Int) = Geo.distance(graph.node(node), target) / TOP_SPEED

        var bestGoal = Double.POSITIVE_INFINITY
        var goalState = -1
        var goalPrevious = -1

        for (directed in intArrayOf(start.edge * 2, start.edge * 2 + 1)) {
            if (!graph.allows(directed)) continue
            val forward = directed and 1 == 0
            val here = if (forward) start.fraction else 1 - start.fraction
            // A moving car cannot simply set off the other way.
            val backwards = heading != null && abs(angle(heading, graph.entryBearing(directed))) > 120
            val penalty = if (backwards) U_TURN_SECONDS else 0.0
            // The driver is already on this edge, so it is allowed even if it is a banned tunnel.
            val full = model.cost(start.edge).takeIf { it.isFinite() } ?: (model.seconds(start.edge) * 500)
            if (start.edge == end.edge) {
                val there = if (forward) end.fraction else 1 - end.fraction
                if (there >= here && full * (there - here) + penalty < bestGoal) {
                    bestGoal = full * (there - here) + penalty
                    goalState = directed
                    goalPrevious = -1
                }
            }
            best[directed] = full * (1 - here) + penalty
            queue.add(best[directed] + heuristic(graph.head(directed)), directed)
        }

        val closed = BooleanArray(states)
        while (!queue.isEmpty()) {
            if (queue.peekPriority() >= bestGoal) break
            val state = queue.poll()
            if (closed[state]) continue
            closed[state] = true
            val node = graph.head(state)
            val deadEnd = graph.outDegree(node) == 1
            graph.forEachOutgoing(node) { next ->
                if (next == state xor 1 && !deadEnd) return@forEachOutgoing
                if (!graph.turnAllowed(state, next) { previous[it] }) return@forEachOutgoing
                val edge = next shr 1
                val cost = model.cost(edge)
                if (!cost.isFinite()) return@forEachOutgoing
                // Any contact with an unwanted road counts, however short the stretch.
                val entering = model.hazard(edge) != null && model.hazard(state shr 1) == null
                val turn = turnSeconds(previous[state], state, next) + if (entering) model.entrySeconds else 0.0
                if (edge == end.edge) {
                    val part = if (next and 1 == 0) end.fraction else 1 - end.fraction
                    val total = best[state] + turn + cost * part
                    if (total < bestGoal) {
                        bestGoal = total
                        goalState = next
                        goalPrevious = state
                    }
                }
                // Settled states stay put, so the history that multi edge bans read cannot change.
                if (closed[next]) return@forEachOutgoing
                val total = best[state] + turn + cost
                if (total < best[next]) {
                    best[next] = total
                    previous[next] = state
                    queue.add(total + heuristic(graph.head(next)), next)
                }
            }
        }

        if (goalState < 0) return null
        val path = ArrayList<Int>()
        path.add(goalState)
        var state = goalPrevious
        while (state >= 0) {
            path.add(state)
            state = previous[state]
        }
        path.reverse()
        return path.toIntArray()
    }

    /** Extra cost of a manoeuvre: fewer turns, and above all fewer turn-arounds, are calmer. */
    private fun turnSeconds(before: Int, state: Int, next: Int): Double {
        if (next == state xor 1) return U_TURN_SECONDS
        val entry = graph.entryBearing(next)
        val turn = angle(graph.exitBearing(state), entry)
        if (abs(turn) > 150) return U_TURN_SECONDS
        // Turning back through a gap in a median is two turns around a very short edge.
        if (before >= 0 && graph.length[state shr 1] < MEDIAN_GAP &&
            abs(angle(graph.exitBearing(before), entry)) > 150
        ) return U_TURN_SECONDS
        return when {
            abs(turn) < 45 || graph.outDegree(graph.head(state)) < 3 -> 0.0
            turn < 0 -> LEFT_TURN_SECONDS // crosses oncoming traffic
            else -> RIGHT_TURN_SECONDS
        }
    }

    private fun angle(from: Double, to: Double) = (to - from + 540) % 360 - 180

    private companion object {
        const val U_TURN_SECONDS = 60.0
        const val LEFT_TURN_SECONDS = 8.0
        const val RIGHT_TURN_SECONDS = 3.0
        const val MEDIAN_GAP = 30.0
        const val REST_CANDIDATES = 60
        const val REST_ACCESS = 100.0
        const val REST_CLEARANCE = 50.0
        const val TOP_SPEED = 120 / 3.6
        const val CALM_SNAP_SLACK = 35.0
    }
}
