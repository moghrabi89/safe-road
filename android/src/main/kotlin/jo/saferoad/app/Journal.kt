package jo.saferoad.app

import jo.saferoad.core.ArabicText
import jo.saferoad.core.TripRole
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One trip as the driver remembers it. Deliberately holds no places or coordinates, so that
 * sharing the report never gives away where anyone lives or goes.
 */
@Serializable
data class TripRecord(
    val at: Long,
    val meters: Int,
    /** Tension from 1 (calm) to 10, before and after; null when not answered. */
    val before: Int? = null,
    val after: Int? = null,
    val stops: Int = 0,
    val panics: Int = 0,
    val practice: Boolean = false,
    val role: TripRole = TripRole.DRIVER,
)

val TripRole.label: String
    get() = when (this) {
        TripRole.DRIVER -> "أنا السائق"
        TripRole.PASSENGER -> "أنا راكب"
        TripRole.COMPANION -> "أنا مرافق"
    }

private fun average(values: List<Int>) =
    if (values.isEmpty()) "—" else "%.1f".format(Locale.ROOT, values.average())

/** Averages over the trips that have both ratings. */
fun summary(records: List<TripRecord>): String {
    val rated = records.filter { it.before != null && it.after != null }
    return "الرحلات: ${records.size} · التوتر قبل ${average(rated.map { it.before!! })}" +
        " وبعد ${average(rated.map { it.after!! })}"
}

/** Plain text the driver can send to their therapist if they choose to. */
fun report(records: List<TripRecord>): String {
    val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    val lines = records.sortedBy { it.at }.map { trip ->
        buildString {
            append(date.format(Date(trip.at)))
            append(" | ${trip.role.label}")
            append(" | ${ArabicText.distance(trip.meters.toDouble())}")
            append(" | التوتر: ${trip.before ?: "—"} ← ${trip.after ?: "—"}")
            if (trip.stops > 0) append(" | توقفات: ${trip.stops}")
            if (trip.panics > 0) append(" | طلب تهدئة: ${trip.panics}")
            if (trip.practice) append(" | خطوة تدريب")
        }
    }
    return "تقرير رحلات من تطبيق «الطريق الآمن»\n" +
        "(تقييم ذاتي من 1 هادئ إلى 10 متوتر جداً، وليس قياساً طبياً)\n\n" +
        summary(records) + "\n\n" + lines.joinToString("\n")
}
