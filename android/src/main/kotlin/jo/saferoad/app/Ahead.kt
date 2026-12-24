package jo.saferoad.app

import jo.saferoad.core.ArabicText
import jo.saferoad.core.LatLng
import jo.saferoad.core.Route
import jo.saferoad.core.SpotKind

/** One thing to be ready for: a stretch that could not be avoided, or a spot on the way. */
data class AheadItem(val title: String, val meters: Double, val at: LatLng, val unwanted: Boolean)

/** Everything on [route] worth seeing before setting off, in the order it comes. */
fun ahead(route: Route): List<AheadItem> {
    val along = DoubleArray(route.points.size)
    for (i in 1 until along.size) along[i] = along[i - 1] + jo.saferoad.core.Geo.distance(route.points[i - 1], route.points[i])
    val unwanted = route.exposures.map {
        AheadItem(
            "${ArabicText.hazard(it.hazard)} لمسافة ${ArabicText.distance(it.meters)}",
            along[it.startPoint], route.points[it.startPoint], unwanted = true,
        )
    }
    val spots = route.spots.map { AheadItem(ArabicText.spot(it.kind), it.meters, route.points[it.point], unwanted = false) }
    return (unwanted + spots).sortedBy { it.meters }
}

/** "3 دوارات" style counts for the preview. */
fun counts(route: Route): String {
    val spots = route.spots.groupingBy { it.kind }.eachCount()
    val crossings = (spots[SpotKind.CROSSING] ?: 0) + (spots[SpotKind.SIGNAL_CROSSING] ?: 0)
    return listOfNotNull(
        spots[SpotKind.ROUNDABOUT]?.let { "دوارات: $it" },
        crossings.takeIf { it > 0 }?.let { "قطع طريق رئيسي: $it (منها بإشارة: ${spots[SpotKind.SIGNAL_CROSSING] ?: 0})" },
        spots[SpotKind.BRIDGE]?.let { "جسور: $it" },
        spots[SpotKind.STEEP]?.let { "منحدرات شديدة: $it" },
    ).joinToString(" · ").ifEmpty { "لا دوارات ولا تقاطعات رئيسية" }
}
