package jo.saferoad.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import jo.saferoad.core.Daylight
import jo.saferoad.core.LatLng
import jo.saferoad.core.Navigator
import jo.saferoad.core.Place
import jo.saferoad.core.Progress
import jo.saferoad.core.RouteKind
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

/** How many past destinations are kept. */
private const val RECENTS = 5

/** How many trips the journal keeps. */
private const val JOURNAL = 200

class AppViewModel(
    private val engine: Engine,
    private val store: SettingsStore,
    private val speak: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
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
    /** The trip being driven, kept for the journal. */
    private var trip: TripRecord? = null

    init {
        viewModelScope.launch {
            runCatching { engine.load() }
                .onSuccess { mutableState.update { it.copy(loading = false) } }
                .onFailure { mutableState.update { it.copy(loading = false, message = "تعذّر تحميل بيانات الخريطة") } }
        }
    }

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
        state.value.saving?.let { return save(it, place) }
        val stopping = state.value.resting
        mutableState.update {
            it.copy(
                destination = place,
                // Keep the first real destination even when the driver changes rest stop.
                afterStop = if (stopping) it.afterStop ?: it.destination else null,
                pressed = null, query = "", results = emptyList(), resting = false, panic = false, tour = null,
            )
        }
        plan(keepNavigating = state.value.screen == Screen.NAVIGATING)
    }

    /** The next place picked, by search or on the map, becomes [slot] instead of a destination. */
    fun pickFor(slot: SavedSlot?) = mutableState.update { it.copy(saving = slot, message = null) }

    fun save(slot: SavedSlot, place: Place) {
        updateSettings(state.value.settings.save(slot, place))
        mutableState.update {
            it.copy(saving = null, pressed = null, query = "", results = emptyList(), message = "حُفظ ${slot.label}.")
        }
    }

    fun savePressed(slot: SavedSlot) {
        val point = state.value.pressed ?: return
        save(slot, Place("نقطة على الخريطة", "point", point))
    }

    fun forget(slot: SavedSlot) = updateSettings(state.value.settings.save(slot, null))

    fun clearRecents() = updateSettings(state.value.settings.copy(recents = emptyList()))

    /** Drives to home or work, or starts picking it when it is not set yet. */
    fun goTo(slot: SavedSlot) {
        val place = state.value.settings.saved(slot)
        if (place == null) pickFor(slot) else choose(place.copy(name = slot.label))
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

    /**
     * Computes the ways to the destination; with [keepNavigating] it silently replaces the
     * one being driven with a new one of the same kind.
     */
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
            mutableState.update { it.copy(busy = true, message = null, choosing = false) }
            val moving = heading.takeIf { keepNavigating }
            val request = RouteRequest(
                start, destination.location, current.settings.avoid, moving, current.settings.practice,
            )
            if (keepNavigating) replace(request, current.kind) else offer(request)
        }
    }

    private suspend fun offer(request: RouteRequest) {
        val found = guarded { engine.routes(request) }
        val best = found?.options?.firstOrNull() ?: return explain(found?.failure)
        mutableState.update {
            it.copy(
                busy = false, options = found.options, kind = best.kind, route = best.route,
                screen = Screen.PREVIEW, tour = null,
                dark = Daylight.isDark(now() + (best.route.seconds * 1000).toLong(), request.to),
            )
        }
    }

    private suspend fun replace(request: RouteRequest, kind: RouteKind) {
        var result = guarded { engine.route(request, kind) }
        var used = kind
        if (result !is RouteResult.Success && kind != RouteKind.CALM) {
            result = guarded { engine.route(request) }
            used = RouteKind.CALM
        }
        val route = (result as? RouteResult.Success)?.route ?: return explain(result)
        follow(route)
        mutableState.update {
            it.copy(busy = false, route = route, kind = used, options = emptyList(), screen = Screen.NAVIGATING)
        }
    }

    private suspend fun <T> guarded(work: suspend () -> T): T? = try {
        work()
    } catch (cancelled: CancellationException) {
        throw cancelled // the driver closed the screen: that is not a failed search
    } catch (error: Exception) {
        null
    }

    private fun explain(failure: RouteResult?) = fail(
        when {
            failure !is RouteResult.OffNetwork -> "لم أجد طريقاً إلى هذه الوجهة"
            failure.isOrigin -> "نقطة البداية بعيدة عن أي شارع"
            else -> "الوجهة بعيدة عن أي شارع"
        },
    )

    private fun fail(message: String) = mutableState.update { it.copy(busy = false, message = message) }

    /** Takes another of the ways on offer, before or during a trip. */
    fun select(kind: RouteKind) {
        val current = state.value
        val option = current.options.firstOrNull { it.kind == kind } ?: return
        val driving = current.screen == Screen.NAVIGATING
        if (driving) {
            follow(option.route)
            current.position?.let(::advance)
            say("تم تغيير الطريق.")
        }
        mutableState.update { it.copy(kind = kind, route = option.route, choosing = false) }
    }

    /** Offers the ways from where the car is now. */
    fun showOptions() {
        val current = state.value
        val position = current.position ?: return
        val destination = current.destination ?: return
        routeJob?.cancel()
        routeJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, message = null) }
            val found = guarded {
                engine.routes(
                    RouteRequest(
                        position, destination.location, current.settings.avoid, heading, current.settings.practice,
                    ),
                )
            }
            if (found == null || found.options.isEmpty()) return@launch explain(found?.failure)
            mutableState.update { it.copy(busy = false, choosing = true, options = found.options) }
        }
    }

    fun closeOptions() = mutableState.update { it.copy(choosing = false) }

    fun startNavigation() {
        val current = state.value
        val route = current.route ?: return
        if (current.position == null) {
            mutableState.update { it.copy(message = "التوجيه يحتاج إلى تفعيل الموقع") }
            return
        }
        follow(route)
        current.destination?.let(::remember)
        trip = TripRecord(
            at = now(), meters = route.meters.toInt(), before = current.before,
            practice = current.kind == RouteKind.PRACTICE, role = current.settings.role,
        )
        mutableState.update {
            it.copy(screen = Screen.NAVIGATING, customStart = null, message = null, tour = null, review = null)
        }
        say("سنسير معاً بهدوء. يمكنك التوقف متى شئت.")
    }

    /** Keeps the latest destinations; home, work and bare map points are not worth listing. */
    private fun remember(place: Place) {
        val settings = state.value.settings
        val named = place.kind != "point" &&
            listOfNotNull(settings.home, settings.work).none { it.location == place.location }
        if (!named) return
        val recents = (listOf(place) + settings.recents.filter { it.location != place.location }).take(RECENTS)
        updateSettings(settings.copy(recents = recents))
    }

    private fun follow(route: jo.saferoad.core.Route) {
        navigator = Navigator(route)
        guide = VoiceGuide(state.value.settings.role)
        offRouteFixes = 0
        arrived = false
        mutableState.update { it.copy(progress = null) }
    }

    fun onPosition(position: LatLng, heading: Double? = null) {
        this.heading = heading
        mutableState.update { it.copy(position = position) }
        if (state.value.screen != Screen.NAVIGATING) return
        advance(position)
    }

    private fun advance(position: LatLng) {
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
        trip = trip?.let { it.copy(stops = it.stops + 1) }
        mutableState.update { it.copy(resting = true, choosing = false, restStops = emptyList()) }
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

    /**
     * Opens the calm screen. During a trip this is also a stop: warnings wait and nearby
     * places to pull over are looked up.
     */
    fun panic() {
        val current = state.value
        if (current.screen == Screen.NAVIGATING) {
            trip = trip?.let { it.copy(panics = it.panics + 1) }
            if (!current.resting) rest()
        } else {
            current.position?.let { here ->
                viewModelScope.launch {
                    val stops = engine.restStops(here, current.settings.avoid)
                    mutableState.update { it.copy(restStops = stops) }
                }
            }
        }
        mutableState.update { it.copy(panic = true, choosing = false, pressed = null) }
    }

    fun closePanic() {
        if (state.value.resting) resume()
        mutableState.update { it.copy(panic = false) }
    }

    /** Marks where the accident happened, or another place to keep well away from. */
    fun avoidPlace(point: LatLng) {
        val settings = state.value.settings
        mutableState.update { it.copy(pressed = null) }
        updateSettings(settings.copy(avoid = settings.avoid.copy(zones = (settings.avoid.zones + point).takeLast(20))))
        mutableState.update { it.copy(message = "تم. سأبتعد عن هذا المكان وما حوله قدر الإمكان.") }
    }

    fun rateBefore(value: Int?) = mutableState.update { it.copy(before = value) }

    /** Stores the finished trip, with or without a rating. */
    fun rateAfter(value: Int?) {
        val record = state.value.review ?: return
        val settings = state.value.settings
        val journal = (listOf(record.copy(after = value)) + settings.journal).take(JOURNAL)
        mutableState.update { it.copy(review = null) }
        updateSettings(settings.copy(journal = journal))
    }

    /** Steps through what is ahead on the map; null closes the tour. */
    fun tour(index: Int?) = mutableState.update { it.copy(tour = index) }

    /** Ends guidance, for example from the notification. */
    fun endTrip() {
        if (state.value.screen != Screen.NAVIGATING) return
        routeJob?.cancel()
        val finished = trip.takeIf { state.value.settings.tracking }
        trip = null
        mutableState.update {
            it.copy(
                screen = Screen.PREVIEW, progress = null, busy = false, resting = false, choosing = false,
                panic = false, review = finished, before = null,
            )
        }
    }

    /** Back button and close button. Returns false when there is nothing left to close. */
    fun back(): Boolean {
        val current = state.value
        when {
            current.panic -> closePanic()
            current.review != null -> rateAfter(null)
            current.tour != null -> tour(null)
            current.pressed != null -> dismissPressed()
            current.choosing -> closeOptions()
            current.saving != null -> pickFor(null)
            current.resting -> resume()
            current.screen == Screen.NAVIGATING -> endTrip()
            current.screen == Screen.PREVIEW || current.destination != null -> {
                routeJob?.cancel()
                mutableState.update {
                    it.copy(
                        screen = Screen.EXPLORE, route = null, options = emptyList(), destination = null,
                        afterStop = null,
                        busy = false, message = null, tour = null, before = null, dark = false,
                    )
                }
            }
            current.query.isNotEmpty() -> mutableState.update { it.copy(query = "", results = emptyList()) }
            else -> return false
        }
        return true
    }

    fun updateSettings(settings: Settings) {
        val old = state.value.settings
        val replan = (settings.avoid != old.avoid || settings.practice != old.practice) &&
            state.value.destination != null
        if (settings.role != old.role) guide = VoiceGuide(settings.role)
        store.save(settings)
        mutableState.update { it.copy(settings = settings) }
        if (replan) plan(keepNavigating = state.value.screen == Screen.NAVIGATING)
    }

    private fun say(text: String) {
        if (state.value.settings.voice) speak(text)
    }
}
