package jo.saferoad.app.platform

import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** What another app handed over: a geo address, a map link or a shared message. */
fun incomingText(intent: Intent?): String? {
    // Reopening from the recent apps list must not bring an old place back.
    if (intent == null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    val text = when (intent.action) {
        Intent.ACTION_VIEW -> intent.dataString
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        else -> null
    }
    return text?.take(2000)?.takeIf { it.isNotBlank() }
}

/** Hosts a shortened map link may lead to; anything else is not followed. */
internal val MAP_HOSTS = Regex("""^https://([a-z0-9-]+\.)*(google\.com|google\.jo|goo\.gl)/""")

/**
 * Asks where a shortened link points, without loading the page it points to. This is the
 * only time the app contacts Google, and only for a link the user opened.
 */
suspend fun expandMapLink(link: String): String? = withContext(Dispatchers.IO) {
    var url = link
    runCatching {
        repeat(3) {
            if (!MAP_HOSTS.containsMatchIn(url)) return@runCatching url
            val connection = URL(url).openConnection() as HttpURLConnection
            val next = try {
                connection.instanceFollowRedirects = false
                connection.requestMethod = "HEAD"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.getHeaderField("Location")
            } finally {
                connection.disconnect()
            }
            url = next ?: return@runCatching url
        }
        url
    }.getOrNull()
}
