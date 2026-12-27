package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.Exposure
import jo.saferoad.core.Hazard
import jo.saferoad.core.LatLng
import jo.saferoad.core.Maneuver
import jo.saferoad.core.Place
import jo.saferoad.core.Route
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOption
import jo.saferoad.core.RouteOptions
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

val fastRoute = sampleRoute.copy(
    points = listOf(LatLng(31.95, 35.91), LatLng(31.95, 35.916), LatLng(31.955, 35.916)),
    meters = 3100.0,
    seconds = 420.0,
    exposures = listOf(Exposure(Hazard.MAIN_ROAD, 0, 1, 1900.0)),
)

val cafe = Place("مقهى الياسمين", "cafe", LatLng(31.955, 35.916), "جبل عمّان")

class FakeEngine(var result: RouteResult = RouteResult.Success(sampleRoute)) : Engine {
    val requests = mutableListOf<RouteRequest>()
    override suspend fun load() = Unit
    val kinds = mutableListOf<RouteKind>()
    var extra = listOf(RouteOption(RouteKind.DIRECT, fastRoute))
    var slow = false
    override suspend fun route(request: RouteRequest, kind: RouteKind) =
        result.also { requests.add(request); kinds.add(kind) }

    override suspend fun routes(request: RouteRequest): RouteOptions {
        requests.add(request)
        val found = result as? RouteResult.Success ?: return RouteOptions(emptyList(), result)
        if (slow) kotlinx.coroutines.awaitCancellation()
        return RouteOptions(listOf(RouteOption(RouteKind.CALM, found.route)) + extra)
    }
    var street = true
    var streetNamed = "شارع الرينبو"
    override suspend fun streetName(point: LatLng) = streetNamed
    override suspend fun hasStreet(point: LatLng) = street
    override suspend fun search(query: String, near: LatLng?) = listOf(cafe)
    override suspend fun restStops(near: LatLng, avoid: AvoidOptions) = listOf(cafe)
}

class MemoryStore(var settings: Settings = Settings(welcomed = true)) : SettingsStore {
    var trip: SavedTrip? = null
    override fun loadTrip() = trip
    override fun saveTrip(trip: SavedTrip?) {
        this.trip = trip
    }

    override fun load() = settings
    override fun save(settings: Settings) {
        this.settings = settings
    }
}
