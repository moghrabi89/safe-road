package jo.saferoad.core

/** Edge based A* (so that turn bans can be honoured) over a [Graph]. */
class Router(private val graph: Graph) {

    fun route(request: RouteRequest): RouteResult {
        val avoid = request.avoid
        val strict = CostModel(graph, avoid, banTunnels = avoid.tunnels)
        val start = snap(request.from, strict) ?: return RouteResult.OffNetwork(isOrigin = true)
        val end = snap(request.to, strict) ?: return RouteResult.OffNetwork(isOrigin = false)

        var model = strict
        var path = search(start, end, model)
        if (path == null && avoid.tunnels) {
            // Only reachable through a tunnel: route anyway and report it.
            model = CostModel(graph, avoid, banTunnels = false)
            path = search(start, end, model)
        }
        return path?.let { RouteResult.Success(RouteBuilder(graph, model).build(it, start, end)) }
            ?: RouteResult.NoRoute
    }

    /** Prefers a calm road when one is about as close as the absolute nearest road. */
    private fun snap(position: LatLng, model: CostModel): Snap? {
        val nearest = graph.snap(position) ?: return null
        if (model.hazard(nearest.edge) == null) return nearest
        val calm = graph.snap(position, nearest.distance + CALM_SNAP_SLACK) { model.hazard(it) == null }
        return calm ?: nearest
    }

    /** Returns the directed edges from [start] to [end], or null. */
    private fun search(start: Snap, end: Snap, model: CostModel): IntArray? {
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
            // The driver is already on this edge, so it is allowed even if it is a banned tunnel.
            val full = model.cost(start.edge).takeIf { it.isFinite() } ?: (model.seconds(start.edge) * 500)
            if (start.edge == end.edge) {
                val there = if (forward) end.fraction else 1 - end.fraction
                if (there >= here && full * (there - here) < bestGoal) {
                    bestGoal = full * (there - here)
                    goalState = directed
                    goalPrevious = -1
                }
            }
            best[directed] = full * (1 - here)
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
                if (!graph.turnAllowed(state, next)) return@forEachOutgoing
                val edge = next shr 1
                val cost = model.cost(edge)
                if (!cost.isFinite()) return@forEachOutgoing
                if (edge == end.edge) {
                    val part = if (next and 1 == 0) end.fraction else 1 - end.fraction
                    val total = best[state] + cost * part
                    if (total < bestGoal) {
                        bestGoal = total
                        goalState = next
                        goalPrevious = state
                    }
                }
                val total = best[state] + cost
                if (total < best[next]) {
                    best[next] = total
                    previous[next] = state
                    closed[next] = false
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

    private companion object {
        const val TOP_SPEED = 120 / 3.6
        const val CALM_SNAP_SLACK = 35.0
    }
}
