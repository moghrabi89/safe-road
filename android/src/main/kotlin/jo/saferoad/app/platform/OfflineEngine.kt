package jo.saferoad.app.platform

import android.content.Context
import jo.saferoad.app.Engine
import jo.saferoad.app.PreferencesStore
import jo.saferoad.core.Graph
import jo.saferoad.core.LatLng
import jo.saferoad.core.PlaceIndex
import jo.saferoad.core.Route
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.Router
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL

/** Routes and searches on the phone using the bundled data; a server is strictly optional. */
class OfflineEngine(private val context: Context) : Engine {
    private val scope = MainScope()
    private var router: Deferred<Router>? = null
    private var places: Deferred<PlaceIndex>? = null

    private fun router() = router ?: scope.async(Dispatchers.IO) {
        Router(context.assets.open("jordan.srg").use(Graph::load))
    }.also { router = it }

    private fun places() = places ?: scope.async(Dispatchers.IO) {
        context.assets.open("places.srp").use(PlaceIndex::load)
    }.also { places = it }

    override suspend fun load() {
        router().await()
        places().await()
    }

    override suspend fun route(request: RouteRequest): RouteResult {
        val server = PreferencesStore(context.getSharedPreferences("settings", Context.MODE_PRIVATE)).load().serverUrl
        if (server.startsWith("https://")) {
            remoteRoute(server, request)?.let { return RouteResult.Success(it) }
        }
        val local = router().await()
        return withContext(Dispatchers.Default) { local.route(request) }
    }

    /** Null on any failure, so that the caller falls back to the phone. */
    private suspend fun remoteRoute(server: String, request: RouteRequest): Route? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL(server.trimEnd('/') + "/v1/route").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 4000
                connection.readTimeout = 10000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use {
                    it.write(Json.encodeToString(RouteRequest.serializer(), request).toByteArray())
                }
                if (connection.responseCode != 200) return@runCatching null
                Json.decodeFromString(Route.serializer(), connection.inputStream.bufferedReader().readText())
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    override suspend fun search(query: String, near: LatLng?) = places().await().let { index ->
        withContext(Dispatchers.Default) { index.search(query, near) }
    }

    override suspend fun restStops(near: LatLng) = places().await().let { index ->
        withContext(Dispatchers.Default) { index.restStops(near) }
    }
}
