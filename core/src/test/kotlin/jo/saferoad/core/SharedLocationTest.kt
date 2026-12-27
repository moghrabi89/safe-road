package jo.saferoad.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedLocationTest {
    private val amman = LatLng(31.9539, 35.9106)

    @Test
    fun `reads the forms in which places are sent`() {
        for (text in listOf(
            "geo:31.9539,35.9106",
            "geo:31.9539,35.9106?z=17",
            "geo:0,0?q=31.9539,35.9106",
            "https://maps.google.com/?q=31.9539,35.9106",
            "https://maps.google.com/maps?q=loc:31.9539,35.9106",
            "https://www.google.com/maps/search/?api=1&query=31.9539%2C35.9106",
            "https://www.google.com/maps/search/31.9539,+35.9106",
            "https://www.google.com/maps/@31.9539,35.9106,17z",
            "تعال لعندي\n31.9539, 35.9106",
        )) {
            assertEquals(amman, SharedLocation.parse(text)?.point, text)
        }
    }

    @Test
    fun `takes the pin rather than the middle of the view, and keeps a name`() {
        val link = "https://www.google.com/maps/place/x/@32.0,36.0,15z/data=!3d31.9539!4d35.9106"
        assertEquals(amman, SharedLocation.parse(link)?.point)
        assertEquals("بيت خالي", SharedLocation.parse("geo:0,0?q=31.9539,35.9106(بيت+خالي)")?.label)
    }

    @Test
    fun `finds nothing in ordinary messages`() {
        for (text in listOf("نلتقي الساعة 5,30", "السعر 12.5, 13", "https://example.com/a", "geo:0,0?q=مطعم")) {
            assertNull(SharedLocation.parse(text), text)
        }
    }

    @Test
    fun `only shortened map links are worth opening`() {
        val short = "https://maps.app.goo.gl/abc123"
        assertEquals(short, SharedLocation.shortLink("موقعي $short"))
        assertNull(SharedLocation.shortLink("https://evil.example/maps.app.goo.gl"))
        assertNull(SharedLocation.shortLink("http://maps.app.goo.gl/abc"))
        assertTrue(SharedLocation.inJordan(amman))
        assertFalse(SharedLocation.inJordan(LatLng(33.5, 36.3)))
    }
}
