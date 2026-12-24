package jo.saferoad.core

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream

/** Builds tiny synthetic networks in the real file format. */
class TestGraphs {
    private val nodes = ArrayList<LatLng>()
    private val edges = ArrayList<IntArray>()
    private val names = arrayListOf("")
    private val bans = ArrayList<IntArray>()
    private val signals = ArrayList<Int>()

    fun signal(node: Int) = signals.add(node)

    /** Node at (x, y) hundreds of metres east and north of the origin. */
    fun node(x: Double, y: Double): Int {
        nodes.add(at(x, y))
        return nodes.lastIndex
    }

    fun road(a: Int, b: Int, roadClass: Int = RoadClass.RESIDENTIAL, extra: Int = 0, oneWay: Boolean = false,
             name: String = ""): Int {
        if (name !in names) names.add(name)
        val direction = if (oneWay) EdgeFlag.FORWARD else EdgeFlag.FORWARD or EdgeFlag.BACKWARD
        edges.add(intArrayOf(a, b, roadClass, direction or extra, names.indexOf(name)))
        return edges.lastIndex
    }

    fun ban(vararg sequence: Int) = bans.add(sequence)

    fun bytes(): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(buffer)).use { out ->
            out.writeInt(0x53524733)
            out.writeInt(nodes.size)
            out.writeInt(edges.size)
            out.writeInt(names.size)
            out.writeInt(bans.size)
            for (name in names) {
                val encoded = name.toByteArray()
                out.writeShort(encoded.size)
                out.write(encoded)
            }
            for (n in nodes) {
                out.writeInt(Math.round(n.lat * 1e6).toInt())
                out.writeInt(Math.round(n.lon * 1e6).toInt())
            }
            for ((a, b, roadClass, flags, name) in edges) {
                out.writeInt(a)
                out.writeInt(b)
                out.writeFloat(Geo.distance(nodes[a], nodes[b]).toFloat())
                out.writeByte(roadClass)
                out.writeByte(flags)
                out.writeByte(30)
                out.writeInt(name)
                out.writeShort(0)
            }
            for (sequence in bans) {
                out.writeByte(sequence.size)
                sequence.forEach(out::writeInt)
            }
            out.writeInt(signals.size)
            signals.forEach(out::writeInt)
        }
        return buffer.toByteArray()
    }

    fun graph() = Graph.load(bytes().inputStream())

    companion object {
        fun at(x: Double, y: Double) = LatLng(31.95 + y * 0.0009, 35.91 + x * 0.00106)
    }
}
