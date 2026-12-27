package jo.saferoad.core

/** A place someone sent: in a message, a map link or a geo address. */
data class SharedPoint(val point: LatLng, val label: String = "")

object SharedLocation {
    private const val NUMBER = """(-?\d{1,3}(?:\.\d+)?)"""
    private const val PAIR = """$NUMBER\s*(?:,|%2C)\s*\+?$NUMBER"""

    // Most exact first: a map link often carries both the pin and the middle of the view.
    private val patterns = listOf(
        Regex("""!3d$NUMBER!4d$NUMBER"""),
        Regex("""[?&](?:q|query|destination|daddr|ll)=(?:loc:)?$PAIR""", RegexOption.IGNORE_CASE),
        Regex("""/(?:search|place|dir)/(?:[^/]*/)?$PAIR"""),
        Regex("""^geo:$PAIR""", RegexOption.IGNORE_CASE),
        Regex("""@$PAIR"""),
        // Plain coordinates, precise enough not to be a price or a time.
        Regex("""(?<![\d.])(-?\d{1,2}\.\d{3,})\s*,\s*(-?\d{1,3}\.\d{3,})"""),
    )
    private val label = Regex("""\(([^()]{1,60})\)\s*$""")
    private val link = Regex("""https://[^\s"'<>]+""")
    private val shortHosts = listOf("maps.app.goo.gl", "goo.gl")

    fun parse(text: String): SharedPoint? {
        for (pattern in patterns) {
            for (match in pattern.findAll(text.trim())) {
                val lat = match.groupValues[1].toDouble()
                val lon = match.groupValues[2].toDouble()
                // 0,0 stands for "see the query" in geo addresses.
                if (lat == 0.0 && lon == 0.0) continue
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                val name = if (text.startsWith("geo:", ignoreCase = true)) {
                    label.find(text)?.groupValues?.get(1)?.replace('+', ' ').orEmpty()
                } else {
                    ""
                }
                return SharedPoint(LatLng(lat, lon), name)
            }
        }
        return null
    }

    /** A shortened map link in [text], which has to be opened to learn where it points. */
    fun shortLink(text: String): String? = link.findAll(text).map { it.value }.firstOrNull { url ->
        url.removePrefix("https://").substringBefore('/') in shortHosts
    }

    fun inJordan(point: LatLng) = point.lat in 29.1..33.4 && point.lon in 34.8..39.4
}
