package jo.saferoad.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaceIndexTest {
    private val index = PlaceIndex(
        listOf(
            Place("الزرقاء", "locality", LatLng(32.07, 36.09)) to "Zarqa",
            Place("مقهى الزرقاء", "cafe", LatLng(31.95, 35.91)) to "",
            Place("موقف وسط البلد", "parking", LatLng(31.951, 35.933)) to "",
        ),
    )

    @Test
    fun `matches despite spelling variants and in English`() {
        assertEquals("الزرقاء", index.search("الزرقا").first().name)
        assertEquals("الزرقاء", index.search("zarqa").first().name)
        assertEquals("مقهي الزرقاء", PlaceIndex.normalize("مَقْهى الزرقاء"))
        assertTrue(index.search("ا").isEmpty())
    }

    @Test
    fun `lists nearby places to stop, closest first`() {
        val stops = index.restStops(LatLng(31.951, 35.932))
        assertEquals(listOf("موقف وسط البلد", "مقهى الزرقاء"), stops.map { it.name })
    }
}
