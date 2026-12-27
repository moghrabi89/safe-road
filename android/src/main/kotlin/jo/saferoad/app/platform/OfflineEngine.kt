package jo.saferoad.app.platform

import android.content.Context
import jo.saferoad.app.Engine
import jo.saferoad.app.PreferencesStore
import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.Graph
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.PlaceIndex
import jo.saferoad.core.Route
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOptions
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.Router
import jo.saferoad.core.withLandmarks
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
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

    override suspend fun route(request: RouteRequest, kind: RouteKind): RouteResult {
        // A server only knows the calm way.
        if (kind == RouteKind.CALM) {
            fromServer(request)?.let { return RouteResult.Success(it) }
        }
        val local = router().await()
        val index = places().await()
        return withContext(Dispatchers.Default) {
            when (val result = local.route(request, kind)) {
                is RouteResult.Success -> RouteResult.Success(result.route.withLandmarks(index))
                else -> result
            }
        }
    }

    override suspend fun routes(request: RouteRequest): RouteOptions {
        val local = router().await()
        val index = places().await()
        val found = withContext(Dispatchers.Default) {
            local.options(request) { isActive }.let { all ->
                all.copy(options = all.options.map { it.copy(route = it.route.withLandmarks(index)) })
            }
        }
        val remote = fromServer(request) ?: return found
        return found.copy(
            options = found.options.map { if (it.kind == RouteKind.CALM) it.copy(route = remote) else it },
        )
    }

    private suspend fun fromServer(request: RouteRequest): Route? {
        val server = PreferencesStore(context.getSharedPreferences("settings", Context.MODE_PRIVATE)).load().serverUrl
        if (!server.startsWith("https://")) return null
        return remoteRoute(server, request)?.withLandmarks(places().await())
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

    override suspend fun streetName(point: LatLng): String {
        val local = router().await()
        return withContext(Dispatchers.Default) { local.streetName(point) }
    }

    override suspend fun hasStreet(point: LatLng): Boolean {
        val local = router().await()
        return withContext(Dispatchers.Default) { local.hasStreet(point) }
    }

    override suspend fun search(query: String, near: LatLng?) = places().await().let { index ->
        withContext(Dispatchers.Default) { index.search(query, near) }
    }

    override suspend fun restStops(near: LatLng, avoid: AvoidOptions): List<Place> {
        val local = router().await()
        val index = places().await()
        return withContext(Dispatchers.Default) { local.restStops(index, near, avoid) }
    }
}
