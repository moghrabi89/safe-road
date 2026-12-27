package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.TripRole
import kotlinx.serialization.Serializable
import jo.saferoad.core.Practice
import jo.saferoad.core.Progress
import jo.saferoad.core.Route
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOption

enum class Screen { EXPLORE, PREVIEW, NAVIGATING }

/** A destination the driver chose, and when. */
@Serializable
data class Visit(val place: Place, val at: Long)

/** A trip under way, kept so that it can be taken up again if the app is closed. */
@Serializable
data class SavedTrip(
    val destination: Place,
    val afterStop: Place? = null,
    val kind: String,
    val record: TripRecord,
    val at: Long,
)

/** The two places a driver can keep under their own name. */
enum class SavedSlot(val label: String) { HOME("البيت"), WORK("العمل") }

data class Settings(
    val avoid: AvoidOptions = AvoidOptions(),
    val voice: Boolean = true,
    /** Optional self hosted routing server (https). Empty means everything stays on the phone. */
    val serverUrl: String = "",
    val welcomed: Boolean = false,
    val home: Place? = null,
    val work: Place? = null,
    /** Places the driver chose to keep, under names of their own. */
    val favorites: List<Place> = emptyList(),
    /** Every destination chosen, latest first. */
    val history: List<Visit> = emptyList(),
    /** Whether the map turns dark while driving after sunset. */
    val nightMap: Boolean = true,
    /** Whether other ways are shown on the map while driving. */
    val alternatives: Boolean = true,
    val role: TripRole = TripRole.DRIVER,
    /** Someone to call or message from the calm screen. */
    val contactName: String = "",
    val contactPhone: String = "",
    /** Whether the driver is asked how they feel before and after a trip. */
    val tracking: Boolean = true,
    /** Past trips, latest first. */
    val journal: List<TripRecord> = emptyList(),
    /** Null unless the driver switched practice on, having agreed it needs a therapist. */
    val practice: Practice? = null,
) {
    fun saved(slot: SavedSlot) = if (slot == SavedSlot.HOME) home else work

    fun save(slot: SavedSlot, place: Place?) =
        if (slot == SavedSlot.HOME) copy(home = place) else copy(work = place)
}

data class UiState(
    val screen: Screen = Screen.EXPLORE,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val settings: Settings = Settings(),
    val position: LatLng? = null,
    /** How far off the position may be, in metres. */
    val accuracy: Double? = null,
    /** Counts requests to show the driver's own position on the map. */
    val locate: Int = 0,
    /** Direction of travel, only while the car is clearly moving. */
    val heading: Double? = null,
    /** The map is drawn for night driving. */
    val night: Boolean = false,
    /** An interrupted trip the driver may take up again. */
    val resumable: SavedTrip? = null,
    /** The driver is choosing a place by moving the map under a pin. */
    val picking: Boolean = false,
    /** A way through what the driver avoids, waiting for a clear yes before it is taken. */
    val confirm: RouteOption? = null,
    /** Other ways whose turning the car has already driven past. */
    val passed: Set<RouteKind> = emptySet(),
    /** Whether the camera follows the car; off after the driver moves the map. */
    val following: Boolean = true,
    /** A start chosen on the map; null means the current position. */
    val customStart: LatLng? = null,
    val destination: Place? = null,
    /** The real destination while driving to a rest stop. */
    val afterStop: Place? = null,
    val pressed: LatLng? = null,
    val query: String = "",
    val results: List<Place> = emptyList(),
    val route: Route? = null,
    /** The ways on offer, and which of them [route] is. */
    val options: List<RouteOption> = emptyList(),
    val kind: RouteKind = RouteKind.CALM,
    /** The driver is comparing ways in the middle of a trip. */
    val choosing: Boolean = false,
    /** Set while the driver is picking the place for home or work. */
    val saving: SavedSlot? = null,
    val progress: Progress? = null,
    val resting: Boolean = false,
    val restStops: List<Place> = emptyList(),
    val message: String? = null,
    /** The calm screen is open. */
    val panic: Boolean = false,
    /** How tense the driver said they are before setting off, 1 to 10. */
    val before: Int? = null,
    /** A finished trip waiting to be rated. */
    val review: TripRecord? = null,
    /** Which point of "what is ahead" is being shown on the map; null when not touring. */
    val tour: Int? = null,
    /** The destination is expected to be reached after nightfall. */
    val dark: Boolean = false,
)
