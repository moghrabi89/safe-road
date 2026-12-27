package jo.saferoad.core

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor

object RoadClass {
    const val MOTORWAY = 0
    const val TRUNK = 1
    const val PRIMARY = 2
    const val SECONDARY = 3
    const val TERTIARY = 4
    const val UNCLASSIFIED = 5
    const val RESIDENTIAL = 6
    const val LIVING_STREET = 7
    const val SERVICE = 8
    const val TRACK = 9
    const val UNKNOWN = 10
}

object EdgeFlag {
    const val FORWARD = 1
    const val BACKWARD = 2
    const val TUNNEL = 4
    const val BRIDGE = 8
    const val LINK = 16
    const val UNPAVED = 32
    const val ROUNDABOUT = 64
    const val STEEP = 128
}

/** The point of the road network closest to a requested position. */
data class Snap(val edge: Int, val fraction: Double, val point: LatLng, val distance: Double, val segment: Int)

/**
 * Immutable road network held in primitive arrays to stay small on a phone.
 * A "directed edge" is `edge * 2` (u to v) or `edge * 2 + 1` (v to u).
 */
class Graph(
    private val nodeLat: IntArray,
    private val nodeLon: IntArray,
    val from: IntArray,
    val to: IntArray,
    val length: FloatArray,
    val roadClass: ByteArray,
    val flags: ByteArray,
    val speed: ByteArray,
    private val nameIndex: IntArray,
    private val geomStart: IntArray,
    private val geomLat: IntArray,
    private val geomLon: IntArray,
    private val names: Array<String>,
    /** Keyed by the forbidden departure; each value is the path that must precede it. */
    private val bannedTurns: Map<Int, List<IntArray>>,
    /** Nodes where a traffic light controls the junction. */
    private val signals: IntArray = IntArray(0),
) {
    val nodeCount get() = nodeLat.size
    val edgeCount get() = from.size

    private val outStart = IntArray(nodeCount + 1)
    private val outEdges: IntArray
    private val grid = HashMap<Long, IntList>()
    private val signalled = BooleanArray(nodeCount).also { for (n in signals) it[n] = true }
    /** The widest road class meeting at each node, slip roads aside (lower is wider). */
    private val widest = ByteArray(nodeCount) { Byte.MAX_VALUE }

    init {
        for (e in 0 until edgeCount) {
            if (allows(e * 2)) outStart[from[e] + 1]++
            if (allows(e * 2 + 1)) outStart[to[e] + 1]++
        }
        for (i in 1..nodeCount) outStart[i] += outStart[i - 1]
        outEdges = IntArray(outStart[nodeCount])
        val next = outStart.copyOf()
        for (e in 0 until edgeCount) {
            if (allows(e * 2)) outEdges[next[from[e]]++] = e * 2
            if (allows(e * 2 + 1)) outEdges[next[to[e]]++] = e * 2 + 1
        }
        for (e in 0 until edgeCount) {
            if (has(e, EdgeFlag.LINK)) continue
            for (n in intArrayOf(from[e], to[e])) if (roadClass[e] < widest[n]) widest[n] = roadClass[e]
        }
        indexEdges()
    }

    fun isSignalled(node: Int) = signalled[node]

    /**
     * True when going from edge [arriving] to edge [leaving] through [node] means getting
     * across a road of class [limit] or wider that neither of them is.
     */
    fun crosses(node: Int, arriving: Int, leaving: Int, limit: Int) =
        widest[node] <= limit && roadClass[arriving] > limit && roadClass[leaving] > limit

    /** Every edge that comes within [radius] metres of [center]. */
    fun edgesWithin(center: LatLng, radius: Double): Set<Int> {
        val found = HashSet<Int>()
        visitNear(center, radius) { if (project(center, it).distance <= radius) found.add(it) }
        return found
    }

    fun name(edge: Int): String = names[nameIndex[edge]]
    fun has(edge: Int, flag: Int) = flags[edge].toInt() and flag != 0
    fun allows(directed: Int) =
        has(directed shr 1, if (directed and 1 == 0) EdgeFlag.FORWARD else EdgeFlag.BACKWARD)

    fun tail(directed: Int) = if (directed and 1 == 0) from[directed shr 1] else to[directed shr 1]
    fun head(directed: Int) = if (directed and 1 == 0) to[directed shr 1] else from[directed shr 1]
    fun node(n: Int) = LatLng(nodeLat[n] / 1e6, nodeLon[n] / 1e6)

    /**
     * False when driving onto [next] right after [from] is forbidden. [previous] gives the
     * directed edge driven before another one (negative when there is none), for bans that
     * span several edges.
     */
    fun turnAllowed(from: Int, next: Int, previous: (Int) -> Int = { -1 }): Boolean {
        val bans = bannedTurns[next] ?: return true
        return bans.none { ban ->
            var state = from
            var i = ban.lastIndex
            while (i >= 0 && state == ban[i]) {
                i--
                if (i >= 0) state = previous(state)
            }
            i < 0
        }
    }

    /** Compass direction of travel when entering a directed edge. */
    fun entryBearing(directed: Int): Double =
        if (directed and 1 == 0) storedBearing(directed shr 1, atEnd = false)
        else (storedBearing(directed shr 1, atEnd = true) + 180) % 360

    /** Compass direction of travel when leaving a directed edge. */
    fun exitBearing(directed: Int): Double =
        if (directed and 1 == 0) storedBearing(directed shr 1, atEnd = true)
        else (storedBearing(directed shr 1, atEnd = false) + 180) % 360

    private fun storedBearing(edge: Int, atEnd: Boolean): Double {
        val start = geomStart[edge]
        val end = geomStart[edge + 1]
        fun shape(i: Int) = LatLng(geomLat[i] / 1e6, geomLon[i] / 1e6)
        return if (atEnd) {
            Geo.bearing(if (end > start) shape(end - 1) else node(from[edge]), node(to[edge]))
        } else {
            Geo.bearing(node(from[edge]), if (end > start) shape(start) else node(to[edge]))
        }
    }

    /** Every edge touching a node, whatever its direction. Built only when first needed. */
    private val touching: Array<IntList> by lazy {
        Array(nodeCount) { IntList() }.also { lists ->
            for (e in 0 until edgeCount) {
                lists[from[e]].add(e)
                lists[to[e]].add(e)
            }
        }
    }

    /**
     * The street around [position]: the nearest edge plus, for a named street, the edges of
     * the same name up to [reach] metres either way. Empty when no road is close.
     */
    fun streetAround(position: LatLng, reach: Double = 300.0): Set<Int> {
        val seed = snap(position, radius = 60.0)?.edge ?: return emptySet()
        val found = hashSetOf(seed)
        if (name(seed).isEmpty()) return found
        val queue = ArrayDeque(listOf(seed to 0.0))
        while (queue.isNotEmpty()) {
            val (edge, travelled) = queue.removeFirst()
            if (travelled >= reach) continue
            for (node in intArrayOf(from[edge], to[edge])) {
                val list = touching[node]
                for (i in 0 until list.size) {
                    val next = list[i]
                    if (name(next) == name(seed) && found.add(next)) queue.add(next to travelled + length[next])
                }
            }
        }
        return found
    }

    fun forEachOutgoing(node: Int, action: (Int) -> Unit) {
        for (i in outStart[node] until outStart[node + 1]) action(outEdges[i])
    }

    fun outDegree(node: Int) = outStart[node + 1] - outStart[node]

    /** Shape of an edge in its stored (u to v) direction, end nodes included. */
    fun points(edge: Int): List<LatLng> {
        val result = ArrayList<LatLng>(geomStart[edge + 1] - geomStart[edge] + 2)
        result.add(node(from[edge]))
        for (i in geomStart[edge] until geomStart[edge + 1]) {
            result.add(LatLng(geomLat[i] / 1e6, geomLon[i] / 1e6))
        }
        result.add(node(to[edge]))
        return result
    }

    fun directedPoints(directed: Int): List<LatLng> =
        points(directed shr 1).let { if (directed and 1 == 0) it else it.asReversed() }

    /**
     * Nearest point of the network within [radius] metres.
     * [accept] lets the caller prefer roads, for example to start on a side street.
     */
    fun snap(position: LatLng, radius: Double = 600.0, accept: (Int) -> Boolean = { true }): Snap? {
        var best: Snap? = null
        visitNear(position, radius) { edge ->
            if (!accept(edge)) return@visitNear
            val candidate = project(position, edge)
            if (candidate.distance <= radius && candidate.distance < (best?.distance ?: Double.MAX_VALUE)) {
                best = candidate
            }
        }
        return best
    }

    /** Calls [action] once for every edge in the grid cells around [position]. */
    private fun visitNear(position: LatLng, radius: Double, action: (Int) -> Unit) {
        val latSteps = (radius / Geo.METERS_PER_DEGREE / CELL).toInt() + 1
        val lonSteps = (radius / (Geo.METERS_PER_DEGREE * cos(Math.toRadians(position.lat))) / CELL).toInt() + 1
        val row = floor(position.lat / CELL).toInt()
        val column = floor(position.lon / CELL).toInt()
        val seen = HashSet<Int>()
        for (r in row - latSteps..row + latSteps) {
            for (c in column - lonSteps..column + lonSteps) {
                val cell = grid[key(r, c)] ?: continue
                for (i in 0 until cell.size) if (seen.add(cell[i])) action(cell[i])
            }
        }
    }

    /**
     * The road a moving car is on: close by and running the way the car is heading. Without
     * this a car would be put on a neighbouring street that merely passes nearer.
     */
    fun snapMoving(position: LatLng, heading: Double, radius: Double = 40.0): Snap? {
        var best: Snap? = null
        var bestScore = Double.MAX_VALUE
        visitNear(position, radius) { edge ->
            val candidate = project(position, edge)
            if (candidate.distance > radius) return@visitNear
            val shape = points(edge)
            val along = Geo.bearing(shape[candidate.segment], shape[candidate.segment + 1])
            val forward = abs((heading - along + 540) % 360 - 180)
            val off = minOf(
                if (allows(edge * 2)) forward else 180.0,
                if (allows(edge * 2 + 1)) 180 - forward else 180.0,
            )
            if (off > ALIGNED) return@visitNear
            // A degree of disagreement weighs like a fifth of a metre.
            val score = candidate.distance + off / 5
            if (score < bestScore) {
                bestScore = score
                best = candidate
            }
        }
        return best
    }

    /** The name of the street at [position], empty when none is near or it has no name. */
    fun streetName(position: LatLng): String = snap(position, radius = 60.0)?.let { name(it.edge) }.orEmpty()

    private fun project(position: LatLng, edge: Int): Snap {
        val shape = points(edge)
        var total = 0.0
        var bestDistance = Double.MAX_VALUE
        var bestAlong = 0.0
        var bestPoint = shape[0]
        var bestSegment = 0
        for (i in 0 until shape.size - 1) {
            val step = Geo.distance(shape[i], shape[i + 1])
            val t = Geo.projectFraction(position, shape[i], shape[i + 1])
            val point = Geo.interpolate(shape[i], shape[i + 1], t)
            val d = Geo.distance(position, point)
            if (d < bestDistance) {
                bestDistance = d
                bestAlong = total + step * t
                bestPoint = point
                bestSegment = i
            }
            total += step
        }
        val fraction = if (total == 0.0) 0.0 else (bestAlong / total).coerceIn(0.0, 1.0)
        return Snap(edge, fraction, bestPoint, bestDistance, bestSegment)
    }

    private fun indexEdges() {
        for (e in 0 until edgeCount) {
            var previous = node(from[e])
            val end = geomStart[e + 1]
            var lastKey = Long.MIN_VALUE
            for (i in geomStart[e]..end) {
                val point = if (i < end) LatLng(geomLat[i] / 1e6, geomLon[i] / 1e6) else node(to[e])
                // Cover the bounding box of each straight piece.
                val rows = floor(minOf(previous.lat, point.lat) / CELL).toInt()..
                    floor(maxOf(previous.lat, point.lat) / CELL).toInt()
                val columns = floor(minOf(previous.lon, point.lon) / CELL).toInt()..
                    floor(maxOf(previous.lon, point.lon) / CELL).toInt()
                for (r in rows) for (c in columns) {
                    val k = key(r, c)
                    if (k != lastKey) {
                        grid.getOrPut(k) { IntList() }.addIfNotLast(e)
                        lastKey = k
                    }
                }
                previous = point
            }
        }
    }

    companion object {
        private const val CELL = 0.004
        private const val ALIGNED = 45.0
        private const val MAGIC = 0x53524733 // "SRG3"

        fun key(high: Int, low: Int): Long = (high.toLong() shl 32) or (low.toLong() and 0xffffffffL)

        /** Reads the gzipped format described in docs/DATA_FORMAT.md. */
        fun load(source: InputStream): Graph {
            DataInputStream(BufferedInputStream(GZIPInputStream(source, 1 shl 16), 1 shl 16)).use { input ->
                require(input.readInt() == MAGIC) { "Not a Safe Road graph file" }
                val nodeCount = input.readInt()
                val edgeCount = input.readInt()
                val nameCount = input.readInt()
                val banCount = input.readInt()
                val names = Array(nameCount) {
                    val bytes = ByteArray(input.readUnsignedShort())
                    input.readFully(bytes)
                    String(bytes, Charsets.UTF_8)
                }
                val nodeLat = IntArray(nodeCount)
                val nodeLon = IntArray(nodeCount)
                for (i in 0 until nodeCount) {
                    nodeLat[i] = input.readInt()
                    nodeLon[i] = input.readInt()
                }
                val from = IntArray(edgeCount)
                val to = IntArray(edgeCount)
                val length = FloatArray(edgeCount)
                val roadClass = ByteArray(edgeCount)
                val flags = ByteArray(edgeCount)
                val speed = ByteArray(edgeCount)
                val nameIndex = IntArray(edgeCount)
                val geomStart = IntArray(edgeCount + 1)
                val geomLat = IntList()
                val geomLon = IntList()
                for (e in 0 until edgeCount) {
                    from[e] = input.readInt()
                    to[e] = input.readInt()
                    length[e] = input.readFloat()
                    roadClass[e] = input.readByte()
                    flags[e] = input.readByte()
                    speed[e] = input.readByte()
                    nameIndex[e] = input.readInt()
                    repeat(input.readUnsignedShort()) {
                        geomLat.add(input.readInt())
                        geomLon.add(input.readInt())
                    }
                    geomStart[e + 1] = geomLat.size
                }
                val bans = HashMap<Int, MutableList<IntArray>>()
                repeat(banCount) {
                    val sequence = IntArray(input.readUnsignedByte()) { input.readInt() }
                    bans.getOrPut(sequence.last()) { ArrayList(1) }.add(sequence.copyOf(sequence.size - 1))
                }
                val signals = IntArray(input.readInt()) { input.readInt() }
                return Graph(
                    nodeLat, nodeLon, from, to, length, roadClass, flags, speed, nameIndex,
                    geomStart, geomLat.toArray(), geomLon.toArray(), names, bans, signals,
                )
            }
        }
    }
}

/** Minimal growable int array, avoids boxing millions of values. */
internal class IntList {
    private var data = IntArray(4)
    var size = 0
        private set

    operator fun get(index: Int) = data[index]

    fun add(value: Int) {
        if (size == data.size) data = data.copyOf(size + (size shr 1) + 4)
        data[size++] = value
    }

    fun addIfNotLast(value: Int) {
        if (size == 0 || data[size - 1] != value) add(value)
    }

    fun toArray() = data.copyOf(size)
}
