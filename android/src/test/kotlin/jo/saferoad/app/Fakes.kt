package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.Exposure
import jo.saferoad.core.Hazard
import jo.saferoad.core.LatLng
import jo.saferoad.core.Maneuver
import jo.saferoad.core.Place
import jo.saferoad.core.Route
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.Step

val sampleRoute = Route(
    points = listOf(LatLng(31.95, 35.91), LatLng(31.955, 35.91), LatLng(31.955, 35.916)),
    meters = 4200.0,
    seconds = 660.0,
    exposures = listOf(Exposure(Hazard.MAIN_ROAD, 1, 2, 80.0)),
    steps = listOf(
        Step(Maneuver.DEPART, "", 0, 556.0),
        Step(Maneuver.RIGHT, "شارع السلام", 1, 567.0),
        Step(Maneuver.ARRIVE, "", 2, 0.0),
    ),
)

val cafe = Place("مقهى الياسمين", "cafe", LatLng(31.955, 35.916), "جبل عمّان")

class FakeEngine(var result: RouteResult = RouteResult.Success(sampleRoute)) : Engine {
    val requests = mutableListOf<RouteRequest>()
    override suspend fun load() = Unit
    override suspend fun route(request: RouteRequest) = result.also { requests.add(request) }
    var street = true
    override suspend fun hasStreet(point: LatLng) = street
    override suspend fun allPlaces() = listOf(cafe)
    override suspend fun search(query: String, near: LatLng?) = listOf(cafe)
    override suspend fun restStops(near: LatLng, avoid: AvoidOptions) = listOf(cafe)
}

class MemoryStore(var settings: Settings = Settings(welcomed = true)) : SettingsStore {
    override fun load() = settings
    override fun save(settings: Settings) {
        this.settings = settings
    }
}
