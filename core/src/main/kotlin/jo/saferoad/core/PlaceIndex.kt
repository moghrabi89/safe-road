package jo.saferoad.core

import kotlinx.serialization.Serializable
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.abs

@Serializable
data class Place(
    val name: String,
    val kind: String,
    val location: LatLng,
    val area: String = "",
)

/** Offline Arabic and English search over localities, streets and points of interest. */
class PlaceIndex(entries: List<Pair<Place, String>>) {
    private val places = entries.map { it.first }
    private val keys = entries.map { (place, alternative) -> normalize("${place.name} $alternative ${place.area}") }
    private val names = places.map { normalize(it.name) }

    val size get() = places.size

    /** Every place, for drawing on the map. */
    val all: List<Place> get() = places

    fun search(query: String, near: LatLng? = null, limit: Int = 20): List<Place> {
        val normalized = normalize(query)
        val words = normalized.split(' ').filter { it.isNotEmpty() }
        if (normalized.length < 2) return emptyList()
        return places.indices.asSequence()
            .filter { i -> words.all { keys[i].contains(it) } }
            .map { i ->
                var score = when {
                    names[i] == normalized -> 0.0
                    names[i].startsWith(normalized) -> 1.0
                    names[i].contains(normalized) -> 2.0
                    else -> 3.0
                }
                if (places[i].kind == "locality") score -= 0.8
                if (near != null) score += Geo.distance(near, places[i].location) / 50_000
                i to score
            }
            .sortedBy { it.second }
            .map { places[it.first] }
            .distinctBy { Triple(it.name, it.area, it.kind) }
            .take(limit)
            .toList()
    }

    /** Closest places suitable for pulling over and resting. */
    fun restStops(near: LatLng, limit: Int = 5, radius: Double = 3000.0): List<Place> =
        places.asSequence()
            .filter { it.kind in REST_KINDS }
            .map { it to Geo.distance(near, it.location) }
            .filter { it.second <= radius }
            .sortedBy { it.second }
            .take(limit)
            .map { it.first }
            .toList()

    /** The name of a well known place right at [point], to recognise a turn by. */
    fun landmarkAt(point: LatLng, radius: Double = 35.0): String? {
        val latitudeReach = radius / Geo.METERS_PER_DEGREE
        return places.asSequence()
            .filter { it.kind in LANDMARK_KINDS && abs(it.location.lat - point.lat) <= latitudeReach }
            .map { it to Geo.distance(point, it.location) }
            .filter { it.second <= radius }
            .minByOrNull { it.second }
            ?.first?.name
    }

    companion object {
        val LANDMARK_KINDS = setOf("mosque", "fuel", "pharmacy", "hospital", "park")

        val REST_KINDS = setOf("parking", "fuel", "cafe", "mosque", "park", "pharmacy", "hospital")

        private val DIACRITICS = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
        private val SPACES = Regex("\\s+")

        /** Folds the spelling variants people mix when typing Arabic. */
        fun normalize(text: String): String = text.lowercase()
            .replace(DIACRITICS, "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ة', 'ه').replace('ى', 'ي')
            .replace('ؤ', 'و').replace('ئ', 'ي')
            .replace(SPACES, " ")
            .trim()

        fun load(source: InputStream): PlaceIndex =
            GZIPInputStream(source).bufferedReader().useLines { lines ->
                PlaceIndex(
                    lines.mapNotNull { line ->
                        val f = line.split('\t')
                        if (f.size < 6) return@mapNotNull null
                        Place(f[0], f[2], LatLng(f[3].toDouble(), f[4].toDouble()), f[5]) to f[1]
                    }.toList(),
                )
            }
    }
}

/** Gives turns into unnamed streets a landmark to recognise them by. */
fun Route.withLandmarks(places: PlaceIndex): Route = copy(
    steps = steps.map { step ->
        val needs = step.street.isEmpty() && step.maneuver !in setOf(Maneuver.DEPART, Maneuver.ROUNDABOUT, Maneuver.ARRIVE)
        if (needs) step.copy(landmark = places.landmarkAt(points[step.point]).orEmpty()) else step
    },
)
