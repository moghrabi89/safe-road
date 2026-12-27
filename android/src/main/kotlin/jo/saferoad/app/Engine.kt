package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOptions
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult

/** Everything that needs map data. An interface so that screens can be tested without it. */
interface Engine {
    suspend fun load()
    suspend fun route(request: RouteRequest, kind: RouteKind = RouteKind.CALM): RouteResult
    suspend fun routes(request: RouteRequest): RouteOptions
    /** The name of the street at [point], empty when it has none. */
    suspend fun streetName(point: LatLng): String

    /** Whether a road passes close enough to [point] to be marked. */
    suspend fun hasStreet(point: LatLng): Boolean
    suspend fun search(query: String, near: LatLng?): List<Place>
    suspend fun restStops(near: LatLng, avoid: AvoidOptions): List<Place>
}
