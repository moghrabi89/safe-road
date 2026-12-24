package jo.saferoad.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import jo.saferoad.core.LatLng
import jo.saferoad.core.Navigator
import jo.saferoad.core.Place
import jo.saferoad.core.Progress
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.VoiceGuide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AppViewModel(
    private val engine: Engine,
    private val store: SettingsStore,
    private val speak: (String) -> Unit,
) : ViewModel() {
    private val mutableState = MutableStateFlow(UiState(settings = store.load()))
    val state = mutableState.asStateFlow()

    private var navigator: Navigator? = null
    private var guide = VoiceGuide()
    private var searchJob: Job? = null
    private var routeJob: Job? = null
    private var offRouteFixes = 0
    private var arrived = false
    private var heading: Double? = null

    init {
        viewModelScope.launch {
            runCatching { engine.load() }
                .onSuccess { mutableState.update { it.copy(loading = false) } }
                .onFailure { mutableState.update { it.copy(loading = false, message = "تعذّر تحميل بيانات الخريطة") } }
        }
    }

    suspend fun mapPlaces(): List<Place> = runCatching { engine.allPlaces() }.getOrDefault(emptyList())

    fun onQuery(query: String) {
        mutableState.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(250)
            val results = engine.search(query, state.value.position)
            mutableState.update { it.copy(results = results) }
        }
    }

    fun onMapLongPress(point: LatLng) {
        if (state.value.screen != Screen.NAVIGATING) mutableState.update { it.copy(pressed = point) }
    }

    fun dismissPressed() = mutableState.update { it.copy(pressed = null) }

    fun startFromPressed() {
        mutableState.update { it.copy(customStart = it.pressed, pressed = null) }
        if (state.value.destination != null) plan()
    }

    fun goToPressed() {
        val point = state.value.pressed ?: return
        choose(Place("نقطة على الخريطة", "point", point))
    }

    fun choose(place: Place) {
        searchJob?.cancel()
        val stopping = state.value.resting
        mutableState.update {
            it.copy(
                destination = place,
                // Keep the first real destination even when the driver changes rest stop.
                afterStop = if (stopping) it.afterStop ?: it.destination else null,
                pressed = null, query = "", results = emptyList(), resting = false,
            )
        }
        plan(keepNavigating = state.value.screen == Screen.NAVIGATING)
    }

    fun continueTrip() {
        val destination = state.value.afterStop ?: return
        mutableState.update { it.copy(destination = destination, afterStop = null) }
        plan(keepNavigating = state.value.screen == Screen.NAVIGATING)
    }

    fun clearStart() {
        mutableState.update { it.copy(customStart = null) }
        if (state.value.destination != null) plan()
    }

    /** Computes the route; with [keepNavigating] it silently replaces the one being driven. */
    fun plan(keepNavigating: Boolean = false) {
        val current = state.value
        val destination = current.destination ?: return
        val start = if (keepNavigating) current.position else current.customStart ?: current.position
        if (start == null) {
            mutableState.update { it.copy(message = "فعّل الموقع، أو اضغط مطولاً على الخريطة واختر «ابدأ من هنا»") }
            return
        }
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, message = null) }
            val result = try {
                val moving = heading.takeIf { keepNavigating }
                engine.route(RouteRequest(start, destination.location, current.settings.avoid, moving))
            } catch (cancelled: CancellationException) {
                throw cancelled // the driver closed the screen: that is not a failed search
            } catch (error: Exception) {
                RouteResult.NoRoute
            }
            when (result) {
                is RouteResult.Success -> {
                    if (keepNavigating) follow(result.route)
                    mutableState.update {
                        it.copy(
                            busy = false,
                            route = result.route,
                            screen = if (keepNavigating) Screen.NAVIGATING else Screen.PREVIEW,
                        )
                    }
                }
                is RouteResult.OffNetwork -> fail(
                    if (result.isOrigin) "نقطة البداية بعيدة عن أي شارع" else "الوجهة بعيدة عن أي شارع",
                )
                RouteResult.NoRoute -> fail("لم أجد طريقاً إلى هذه الوجهة")
            }
        }
    }

    private fun fail(message: String) = mutableState.update { it.copy(busy = false, message = message) }

    fun startNavigation() {
        val current = state.value
        val route = current.route ?: return
        if (current.position == null) {
            mutableState.update { it.copy(message = "التوجيه يحتاج إلى تفعيل الموقع") }
            return
        }
        follow(route)
        mutableState.update { it.copy(screen = Screen.NAVIGATING, customStart = null, message = null) }
        say("سنسير معاً بهدوء. يمكنك التوقف متى شئت.")
    }

    private fun follow(route: jo.saferoad.core.Route) {
        navigator = Navigator(route)
        guide = VoiceGuide()
        offRouteFixes = 0
        arrived = false
        mutableState.update { it.copy(progress = null) }
    }

    fun onPosition(position: LatLng, heading: Double? = null) {
        this.heading = heading
        mutableState.update { it.copy(position = position) }
        if (state.value.screen != Screen.NAVIGATING) return
        val progress: Progress = navigator?.update(position) ?: return
        mutableState.update { it.copy(progress = progress) }
        guide.announce(progress, hazardsOnly = state.value.resting)?.let(::say)
        // A few consecutive fixes, so that GPS noise does not trigger a new route.
        arrived = arrived || progress.arrived // leaving the car park afterwards is not a detour
        offRouteFixes = if (progress.offRoute && !arrived) offRouteFixes + 1 else 0
        if (offRouteFixes >= 4 && !state.value.busy) {
            offRouteFixes = 0
            plan(keepNavigating = true)
        }
    }

    fun rest() {
        val position = state.value.position ?: return
        mutableState.update { it.copy(resting = true, restStops = emptyList()) }
        say("لا بأس. توقف في أول مكان آمن، ثم تنفّس معي.")
        viewModelScope.launch {
            val stops = engine.restStops(position, state.value.settings.avoid)
            mutableState.update { it.copy(restStops = stops) }
        }
    }

    fun resume() {
        guide.repeatHazards()
        mutableState.update { it.copy(resting = false) }
    }

    /** Remembers that the street at [point] is distressing, so later routes keep off it. */
    fun avoidStreet(point: LatLng) {
        mutableState.update { it.copy(pressed = null) }
        viewModelScope.launch {
            if (!engine.hasStreet(point)) {
                mutableState.update { it.copy(message = "لا يوجد شارع عند هذه النقطة. اضغط على الشارع نفسه.") }
                return@launch
            }
            val settings = state.value.settings
            val blocked = (settings.avoid.blocked + point).takeLast(100)
            updateSettings(settings.copy(avoid = settings.avoid.copy(blocked = blocked)))
            mutableState.update { it.copy(message = "تم. سأبتعد عن هذا الشارع قدر الإمكان.") }
        }
    }

    /** Ends guidance, for example from the notification. */
    fun endTrip() {
        if (state.value.screen != Screen.NAVIGATING) return
        routeJob?.cancel()
        mutableState.update { it.copy(screen = Screen.PREVIEW, progress = null, busy = false, resting = false) }
    }

    /** Back button and close button. Returns false when there is nothing left to close. */
    fun back(): Boolean {
        val current = state.value
        when {
            current.pressed != null -> dismissPressed()
            current.resting -> resume()
            current.screen == Screen.NAVIGATING -> endTrip()
            current.screen == Screen.PREVIEW || current.destination != null -> {
                routeJob?.cancel()
                mutableState.update {
                    it.copy(
                        screen = Screen.EXPLORE, route = null, destination = null, afterStop = null,
                        busy = false, message = null,
                    )
                }
            }
            current.query.isNotEmpty() -> mutableState.update { it.copy(query = "", results = emptyList()) }
            else -> return false
        }
        return true
    }

    fun updateSettings(settings: Settings) {
        val replan = settings.avoid != state.value.settings.avoid && state.value.destination != null
        store.save(settings)
        mutableState.update { it.copy(settings = settings) }
        if (replan) plan(keepNavigating = state.value.screen == Screen.NAVIGATING)
    }

    private fun say(text: String) {
        if (state.value.settings.voice) speak(text)
    }
}
