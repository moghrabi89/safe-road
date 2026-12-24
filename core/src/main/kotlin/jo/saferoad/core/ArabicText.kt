package jo.saferoad.core

import kotlin.math.roundToInt

/** Arabic wording shared by the on screen guidance and the voice. */
object ArabicText {
    fun instruction(step: Step): String {
        val action = when (step.maneuver) {
            Maneuver.DEPART -> "انطلق بهدوء"
            Maneuver.STRAIGHT -> "تابع إلى الأمام"
            Maneuver.SLIGHT_LEFT -> "انحرف قليلاً إلى اليسار"
            Maneuver.LEFT -> "انعطف يساراً"
            Maneuver.SHARP_LEFT -> "انعطف يساراً بشكل حاد"
            Maneuver.SLIGHT_RIGHT -> "انحرف قليلاً إلى اليمين"
            Maneuver.RIGHT -> "انعطف يميناً"
            Maneuver.SHARP_RIGHT -> "انعطف يميناً بشكل حاد"
            Maneuver.U_TURN -> "استدر للخلف عندما يكون ذلك آمناً"
            Maneuver.ROUNDABOUT -> return roundabout(step)
            Maneuver.ARRIVE -> return "وصلت إلى وجهتك"
        }
        return when {
            step.street.isNotEmpty() -> "$action في ${step.street}"
            step.landmark.isNotEmpty() -> "$action عند ${step.landmark}"
            else -> action
        }
    }

    private val ORDINALS = listOf("الأول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس")

    private fun roundabout(step: Step): String {
        val exit = ORDINALS.getOrNull(step.exit - 1)
        val action = if (exit == null) "ادخل الدوار بهدوء" else "في الدوار، خذ المخرج $exit"
        return if (step.street.isEmpty()) action else "$action إلى ${step.street}"
    }

    fun distance(meters: Double): String = when {
        meters < 950 -> "${maxOf(10, (meters / 10).roundToInt() * 10)} متر"
        else -> "${"%.1f".format(java.util.Locale.ROOT, meters / 1000)} كم"
    }

    fun duration(seconds: Double): String {
        val minutes = maxOf(1, (seconds / 60).roundToInt())
        return if (minutes < 60) "$minutes دقيقة" else "${minutes / 60} ساعة و${minutes % 60} دقيقة"
    }

    fun hazard(hazard: Hazard): String = when (hazard) {
        Hazard.HIGHWAY -> "طريق سريع"
        Hazard.MAIN_ROAD -> "طريق رئيسي"
        Hazard.SECONDARY_ROAD -> "شارع عريض"
        Hazard.TUNNEL -> "نفق"
        Hazard.BRIDGE -> "جسر"
        Hazard.MARKED -> "شارع طلبت تجنبه"
        Hazard.ROUNDABOUT -> "دوار"
        Hazard.TRIGGER -> "مكان طلبت الابتعاد عنه"
        Hazard.STEEP -> "منحدر شديد"
    }

    fun spot(kind: SpotKind): String = when (kind) {
        SpotKind.ROUNDABOUT -> "دوار"
        SpotKind.CROSSING -> "قطع طريق رئيسي دون إشارة"
        SpotKind.SIGNAL_CROSSING -> "قطع طريق رئيسي عند إشارة ضوئية"
        SpotKind.BRIDGE -> "جسر"
        SpotKind.STEEP -> "منحدر شديد"
    }
}
