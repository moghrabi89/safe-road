package jo.saferoad.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import jo.saferoad.app.platform.MAP_HOSTS
import jo.saferoad.app.platform.expandMapLink
import jo.saferoad.app.platform.incomingText
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class IncomingTest {
    @Test
    fun `takes geo addresses and shared text, but not an old launch`() {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:31.95,35.91"))
        assertEquals("geo:31.95,35.91", incomingText(geo))
        assertEquals("موقعي", incomingText(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "موقعي")))
        assertNull(incomingText(Intent(Intent.ACTION_MAIN)))
        assertNull(incomingText(geo.addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
    }

    @Test
    fun `follows redirects to map hosts only`() {
        for (url in listOf("https://maps.app.goo.gl/a", "https://www.google.com/maps", "https://maps.google.jo/x")) {
            assertTrue(MAP_HOSTS.containsMatchIn(url), url)
        }
        for (url in listOf("https://google.evil.com/", "https://evilgoogle.com/", "http://goo.gl/a")) {
            assertFalse(MAP_HOSTS.containsMatchIn(url), url)
        }
    }

    @Test
    fun `never contacts a host that is not a map`() = runTest {
        assertEquals("https://example.com/x", expandMapLink("https://example.com/x"))
    }
}
