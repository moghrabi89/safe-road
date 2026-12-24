package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.TripRole
import jo.saferoad.core.Practice
import jo.saferoad.core.Progress
import jo.saferoad.core.Route
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOption

enum class Screen { EXPLORE, PREVIEW, NAVIGATING }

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
    /** Latest destinations first. */
    val recents: List<Place> = emptyList(),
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
