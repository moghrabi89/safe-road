package jo.saferoad.app

import jo.saferoad.core.AvoidOptions
import jo.saferoad.core.LatLng
import jo.saferoad.core.Place
import jo.saferoad.core.Progress
import jo.saferoad.core.Route

enum class Screen { EXPLORE, PREVIEW, NAVIGATING }

data class Settings(
    val avoid: AvoidOptions = AvoidOptions(),
    val voice: Boolean = true,
    /** Optional self hosted routing server (https). Empty means everything stays on the phone. */
    val serverUrl: String = "",
    val welcomed: Boolean = false,
)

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
    val progress: Progress? = null,
    val resting: Boolean = false,
    val restStops: List<Place> = emptyList(),
    val message: String? = null,
)
