package jo.saferoad.app

import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult

/** Everything that needs map data. An interface so that screens can be tested without it. */
interface Engine {
    suspend fun load()
    suspend fun route(request: RouteRequest): RouteResult
    suspend fun search(query: String, near: LatLng?): List<Place>
    suspend fun restStops(near: LatLng): List<Place>
}
