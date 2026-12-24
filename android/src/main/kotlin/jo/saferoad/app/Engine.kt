package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult

/** Everything that needs map data. An interface so that screens can be tested without it. */
interface Engine {
    suspend fun load()
    suspend fun route(request: RouteRequest): RouteResult
    /** Whether a road passes close enough to [point] to be marked. */
    suspend fun hasStreet(point: LatLng): Boolean
    /** Every known place, to be drawn on the map. */
    suspend fun allPlaces(): List<Place>
    suspend fun search(query: String, near: LatLng?): List<Place>
    suspend fun restStops(near: LatLng, avoid: AvoidOptions): List<Place>
}
