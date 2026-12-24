package jo.saferoad.core

/** Decides what to say during navigation so that every warning is spoken once. */
class VoiceGuide {
    private val spoken = HashSet<String>()

    /** Returns the sentence to speak for this GPS fix, or null to stay quiet. */
    fun announce(progress: Progress, hazardsOnly: Boolean = false): String? {
        if (progress.offRoute) return null
        if (progress.arrived && !hazardsOnly) return once("arrived", "وصلت إلى وجهتك. أحسنت.")

        // Warn about an unwanted stretch before anything else, so it never comes as a surprise.
        progress.hazardAhead?.let { (exposure, distance) ->
            if (distance <= HAZARD_WARNING) {
                val what = ArabicText.hazard(exposure.hazard)
                val text = if (distance > 40) {
                    "تنبيه هادئ: بعد ${ArabicText.distance(distance)} يوجد $what، " +
                        "طوله ${ArabicText.distance(exposure.meters)}"
                } else {
                    "أنت الآن على $what لمسافة ${ArabicText.distance(exposure.meters)}. خذ نفساً بهدوء."
                }
                once("hazard-${exposure.startPoint}", text)?.let { return it }
            }
        }

        // While the driver is stopping, turn instructions wait; they are not used up.
        if (hazardsOnly) return null
        val step = progress.next
        if (step.maneuver == Maneuver.ARRIVE) return null
        val instruction = ArabicText.instruction(step)
        return when {
            progress.metersToNext <= NOW -> once("now-${step.point}", instruction)
                ?.also { spoken.add("soon-${step.point}") }
            progress.metersToNext <= SOON ->
                once("soon-${step.point}", "بعد ${ArabicText.distance(progress.metersToNext)} $instruction")
            else -> null
        }
    }

    /** Lets the warnings be spoken again, for a driver who was busy stopping. */
    fun repeatHazards() {
        spoken.removeAll { it.startsWith("hazard-") }
    }

    private fun once(key: String, text: String) = if (spoken.add(key)) text else null

    private companion object {
        const val NOW = 45.0
        const val SOON = 250.0
        const val HAZARD_WARNING = 400.0
    }
}
