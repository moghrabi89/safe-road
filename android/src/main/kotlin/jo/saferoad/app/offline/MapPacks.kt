package jo.saferoad.app.offline

import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** One vector map tile. */
data class Tile(val z: Int, val x: Int, val y: Int)

/**
 * A part of the map the driver can download. OpenFreeMap allows offline downloads of at
 * most [MAX_TILES] tiles and [MAX_BYTES] each, started by the user one at a time
 * (https://openfreemap.org/tos/), so the country is offered as separate packs.
 */
data class MapPack(
    val id: String,
    val name: String,
    val west: Double,
    val south: Double,
    val east: Double,
    val north: Double,
    val zooms: IntRange = 12..14,
) {
    fun tiles(): List<Tile> = zooms.flatMap { z ->
        val (left, top) = tileAt(north, west, z)
        val (right, bottom) = tileAt(south, east, z)
        (left..right).flatMap { x -> (top..bottom).map { y -> Tile(z, x, y) } }
    }
}

fun tileAt(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
    val n = 1 shl z
    val x = floor((lon + 180) / 360 * n).toInt()
    val y = floor((1 - asinh(tan(Math.toRadians(lat))) / PI) / 2 * n).toInt()
    return x to y
}

const val MAX_TILES = 3000
const val MAX_BYTES = 50L * 1024 * 1024

val PACKS = listOf(
    MapPack("jordan", "الأردن كاملاً (الطرق العامة)", 34.90, 29.18, 39.31, 33.38, 0..11),
    MapPack("amman-west", "عمّان الغربية", 35.72, 31.82, 35.93, 32.08),
    MapPack("amman-east", "عمّان الشرقية", 35.93, 31.82, 36.10, 32.08),
    MapPack("zarqa", "الزرقاء والرصيفة", 35.98, 31.98, 36.22, 32.15),
    MapPack("salt", "السلط والبلقاء", 35.55, 31.90, 35.80, 32.15),
    MapPack("irbid", "إربد والرمثا", 35.70, 32.42, 36.05, 32.65),
    MapPack("jerash", "جرش وعجلون", 35.65, 32.20, 36.00, 32.42),
    MapPack("mafraq", "المفرق", 36.10, 32.28, 36.32, 32.42),
    MapPack("madaba", "مادبا والبحر الميت", 35.53, 31.50, 35.85, 31.82),
    MapPack("karak", "الكرك", 35.55, 31.05, 35.85, 31.32),
    MapPack("petra", "وادي موسى والبترا", 35.35, 30.22, 35.62, 30.45),
    MapPack("maan", "معان", 35.65, 30.12, 35.85, 30.28),
    MapPack("aqaba", "العقبة", 34.95, 29.38, 35.10, 29.62),
)
