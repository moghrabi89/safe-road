package jo.saferoad.server

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.withLandmarks
import jo.saferoad.core.Graph
import jo.saferoad.core.LatLng
import jo.saferoad.core.PlaceIndex
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.time.Duration.Companion.minutes

@Serializable
data class ApiError(val error: String)

@Serializable
data class Health(val status: String, val roads: Int, val places: Int)

fun main() {
    val data = File(System.getenv("SAFE_ROAD_DATA") ?: "data")
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val graph = File(data, "jordan.srg").inputStream().use(Graph::load)
    val places = File(data, "places.srp").inputStream().use(PlaceIndex::load)
    embeddedServer(Netty, port = port) { safeRoadModule(graph, places) }.start(wait = true)
}

fun Application.safeRoadModule(graph: Graph, places: PlaceIndex) {
    val router = Router(graph)
    // Each search allocates arrays sized to the whole network, so bound the parallelism.
    val searches = Semaphore(Runtime.getRuntime().availableProcessors())

    install(ContentNegotiation) { json() }
    install(RateLimit) {
        global { rateLimiter(limit = 120, refillPeriod = 1.minutes) }
    }
    install(StatusPages) {
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ApiError("invalid_request"))
        }
    }

    routing {
        get("/health") { call.respond(Health("ok", graph.edgeCount, places.size)) }

        post("/v1/route") {
            val request = call.receive<RouteRequest>()
            val blocked = request.avoid.blocked + request.avoid.zones
            val valid = request.from.isValid() && request.to.isValid() &&
                blocked.size <= MAX_BLOCKED && blocked.all { it.isValid() }
            if (!valid) return@post badRequest()
            val result = searches.withPermit { withContext(Dispatchers.Default) { router.route(request) } }
            when (result) {
                is RouteResult.Success -> call.respond(result.route.withLandmarks(places))
                is RouteResult.OffNetwork -> call.respond(
                    HttpStatusCode.UnprocessableEntity,
                    ApiError(if (result.isOrigin) "origin_off_network" else "destination_off_network"),
                )
                RouteResult.NoRoute -> call.respond(HttpStatusCode.NotFound, ApiError("no_route"))
            }
        }

        get("/v1/search") {
            val query = call.request.queryParameters["q"]?.take(80) ?: return@get badRequest()
            call.respond(places.search(query, position()))
        }

        get("/v1/rest-stops") {
            val near = position() ?: return@get badRequest()
            call.respond(router.restStops(places, near, AvoidOptions(), limit = 5))
        }
    }
}

private const val MAX_BLOCKED = 100

private fun LatLng.isValid() = lat in -90.0..90.0 && lon in -180.0..180.0

private fun RoutingContext.position(): LatLng? {
    val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: return null
    val lon = call.request.queryParameters["lon"]?.toDoubleOrNull() ?: return null
    return LatLng(lat, lon).takeIf { it.isValid() }
}

private suspend fun RoutingContext.badRequest() =
    call.respond(HttpStatusCode.BadRequest, ApiError("invalid_request"))
