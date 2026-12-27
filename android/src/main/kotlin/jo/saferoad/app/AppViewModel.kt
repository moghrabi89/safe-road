package jo.saferoad.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import jo.saferoad.core.Daylight
import jo.saferoad.core.Geo
import jo.saferoad.core.LatLng
import jo.saferoad.core.Navigator
import jo.saferoad.core.Place
import jo.saferoad.core.Progress
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOption
import jo.saferoad.core.RouteRequest
import jo.saferoad.core.RouteResult
import jo.saferoad.core.SharedLocation
import jo.saferoad.core.VoiceGuide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A trip older than this is over, however it ended. */
private const val RESUME_WITHIN = 6 * 60 * 60 * 1000L

private const val AWAITING_FIX = "بانتظار إشارة الموقع… قد تتأخر داخل المباني."

/** Shown when the car is where no road is known. */
private const val OFF_STREETS = "أنت خارج الشوارع المعروفة. سأكمل حين تعود إلى الشارع."

/** How many chosen destinations the history keeps. */
private const val HISTORY = 50
private const val FAVORITES = 100

/** Other ways are looked up again after driving this far, or further on long trips. */
private const val ALTERNATIVES_EVERY = 150.0
private const val ALTERNATIVES_SHARE = 0.02

/** A turning this far behind the car can no longer be taken. */
private const val FORK_SLACK = 25.0

/** A new route is not worked out again until the car has moved on and a moment has passed. */
private const val REROUTE_MOVED = 60.0
private const val REROUTE_WAIT = 6_000L

/** The spoken notice of a new route is not repeated within this. */
private const val REROUTE_SPEAK_EVERY = 30_000L

/** An unanswered question about a distressing way means no. */
private const val CONFIRM_FOR = 12_000L

/** A fix this rough says nothing about which street the car is on. */
private const val USELESS_ACCURACY = 80.0

/** How many trips the journal keeps. */
private const val JOURNAL = 200

/** Ways sharing this much of their points with the current one are not another way. */
private const val SAME_WAY = 0.9

class AppViewModel(
    private val engine: Engine,
    private val store: SettingsStore,
    private val speak: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    /** Follows a shortened map link to the full one; null when it cannot. */
    private val expand: suspend (String) -> String? = { null },
) : ViewModel() {
    private val mutableState = MutableStateFlow(UiState(settings = store.load()))
    val state = mutableState.asStateFlow()

    private var navigator: Navigator? = null
    private var guide = VoiceGuide()
    private var searchJob: Job? = null
    private var routeJob: Job? = null
    private var offRouteFixes = 0
    private var accuracy: Double? = null
    private var alternativesJob: Job? = null
    private var alternativesAt: LatLng? = null
    /** For each other way, the length of the current route left at the turning towards it. */
    private var forks: Map<RouteKind, Double> = emptyMap()
    private var reroutedFrom: LatLng? = null
    private var reroutedAt = 0L
    private var rerouteSaidAt: Long? = null
    private var confirmJob: Job? = null
    /** The trip being taken up again, until a route for it arrives. */
    private var resuming: SavedTrip? = null
    /** A destination is waiting for the first position before a route can be offered. */
    private var awaitingPosition = false
    /** The driver asked to see where they are before the first fix arrived. */
    private var awaitingLocate = false
    /** A place received during a trip, opened once it is over. */
    private var received: Place? = null
    private var arrived = false
    private var heading: Double? = null
    /** The trip being driven, kept for the journal. */
    private var trip: TripRecord? = null

    init {
        store.loadTrip()?.let { saved ->
            if (now() - saved.at < RESUME_WITHIN) mutableState.update { it.copy(resumable = saved) }
            else store.saveTrip(null)
        }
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
        atPoint(point, ::choose)
    }

    /** A bare point is named after its street, so that it can be told apart later. */
    private fun atPoint(point: LatLng, use: (Place) -> Unit) {
        viewModelScope.launch {
            val street = guarded { engine.streetName(point) }.orEmpty()
            val name = if (street.isEmpty()) "نقطة على الخريطة" else "قرب $street"
            use(Place(name, "point", point))
        }
    }

    fun choose(place: Place) {
        searchJob?.cancel()
        resuming = null
        if (state.value.resumable != null) dismissResume()
        state.value.saving?.let { return save(it, place) }
        val stopping = state.value.resting
        if (!stopping) record(place)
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

    /**
     * Opens a place someone sent. It is offered as a destination with its ways, never
     * driven by itself, and a trip under way is not disturbed.
     */
    fun openShared(text: String) {
        viewModelScope.launch {
            val found = SharedLocation.parse(text)
                ?: SharedLocation.shortLink(text)?.let { guarded { expand(it) } }?.let(SharedLocation::parse)
            if (found == null) {
                mutableState.update { it.copy(message = "لم أجد موقعاً في هذه الرسالة.") }
                return@launch
            }
            if (!SharedLocation.inJordan(found.point)) {
                mutableState.update { it.copy(message = "هذا الموقع خارج الأردن.") }
                return@launch
            }
            val name = found.label.ifEmpty {
                val street = guarded { engine.streetName(found.point) }.orEmpty()
                if (street.isEmpty()) "موقع مشترك" else "موقع مشترك قرب $street"
            }
            val place = Place(name, "point", found.point)
            if (state.value.screen == Screen.NAVIGATING) {
                received = place
                mutableState.update { it.copy(message = "وصلك موقع. سأعرضه بعد انتهاء الرحلة.") }
            } else {
                offerReceived(place)
            }
        }
    }

    private fun offerReceived(place: Place) {
        received = null
        mutableState.update { it.copy(saving = null, picking = false, customStart = null, review = null) }
        choose(place)
        awaitingPosition = state.value.position == null
    }

    fun resumeTrip() {
        val saved = state.value.resumable ?: return
        resuming = saved
        mutableState.update {
            it.copy(resumable = null, destination = saved.destination, afterStop = saved.afterStop, customStart = null)
        }
        awaitingPosition = state.value.position == null
        plan()
    }

    fun dismissResume() {
        store.saveTrip(null)
        mutableState.update { it.copy(resumable = null) }
    }

    private fun keepTrip() {
        val current = state.value
        val record = trip ?: return
        val destination = current.destination ?: return
        store.saveTrip(SavedTrip(destination, current.afterStop, current.kind.name, record, now()))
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
        atPoint(point) { save(slot, it) }
    }

    fun forget(slot: SavedSlot) = updateSettings(state.value.settings.save(slot, null))

    /** Adds [place] to the favourites, or takes it out when it is already there. */
    fun toggleFavorite(place: Place) {
        val settings = state.value.settings
        val others = settings.favorites.filter { it.location != place.location }
        val kept = others.size < settings.favorites.size
        updateSettings(settings.copy(favorites = if (kept) others else (listOf(place) + others).take(FAVORITES)))
        mutableState.update { it.copy(message = if (kept) "أزيل من المفضلة." else "أضيف إلى المفضلة.") }
    }

    fun favoritePressed() {
        val point = state.value.pressed ?: return
        mutableState.update { it.copy(pressed = null) }
        atPoint(point) { toggleFavorite(it) }
    }

    fun renameFavorite(place: Place, name: String) {
        if (name.isBlank()) return
        val settings = state.value.settings
        updateSettings(
            settings.copy(favorites = settings.favorites.map { if (it == place) it.copy(name = name.trim()) else it }),
        )
    }

    fun forgetVisit(visit: Visit) =
        updateSettings(state.value.settings.copy(history = state.value.settings.history - visit))

    fun clearHistory() = updateSettings(state.value.settings.copy(history = emptyList()))

    fun startPicking() = mutableState.update { it.copy(picking = true, pressed = null, query = "", results = emptyList()) }

    fun cancelPicking() = mutableState.update { it.copy(picking = false) }

    /** Takes the point under the pin: as home or work, or to ask what to do with it. */
    fun pickAt(point: LatLng) {
        mutableState.update { it.copy(picking = false) }
        val slot = state.value.saving
        if (slot != null) atPoint(point) { save(slot, it) } else mutableState.update { it.copy(pressed = point) }
    }

    fun mapMovedByHand() {
        if (state.value.screen == Screen.NAVIGATING) mutableState.update { it.copy(following = false) }
    }

    fun recenter() = mutableState.update { it.copy(following = true) }

    /** Brings the map to the driver, or says why it cannot yet. */
    fun locate() {
        if (state.value.position == null) {
            awaitingLocate = true
            mutableState.update { it.copy(message = AWAITING_FIX) }
            return
        }
        awaitingLocate = false
        mutableState.update { it.copy(following = true, locate = it.locate + 1) }
    }

    /** Keeps what the driver chose to go to; home and work have their own places. */
    private fun record(place: Place) {
        val settings = state.value.settings
        if (listOfNotNull(settings.home, settings.work).any { it.location == place.location }) return
        val history = listOf(Visit(place, now())) + settings.history.filter { it.place.location != place.location }
        updateSettings(settings.copy(history = history.take(HISTORY)))
    }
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
        val saved = resuming ?: return
        resuming = null
        RouteKind.entries.firstOrNull { it.name == saved.kind }?.let(::select)
        startNavigation()
        trip = saved.record
        keepTrip()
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
            it.copy(
                busy = false, route = route, kind = used, options = listOf(RouteOption(used, route)),
                screen = Screen.NAVIGATING,
            )
        }
        keepTrip()
        state.value.position?.let(::advance)
        refreshAlternatives()
    }

    /** Looks up the other ways from here, without disturbing the one being driven. */
    private fun refreshAlternatives() {
        val current = state.value
        val position = current.position ?: return
        val destination = current.destination ?: return
        alternativesAt = position
        alternativesJob?.cancel()
        if (current.screen != Screen.NAVIGATING || !current.settings.alternatives) return
        alternativesJob = viewModelScope.launch {
            val request = RouteRequest(
                position, destination.location, current.settings.avoid, heading, current.settings.practice,
            )
            val found = guarded { engine.routes(request) } ?: return@launch
            val latest = state.value
            val route = latest.route
            // Never move the choices under a finger that is about to answer.
            if (latest.screen != Screen.NAVIGATING || route == null || latest.choosing || latest.confirm != null) {
                return@launch
            }
            val driven = route.points.toHashSet()
            val others = found.options.filter { option ->
                option.kind != latest.kind &&
                    option.route.points.count { it in driven } < option.route.points.size * SAME_WAY
            }
            arrange(listOf(RouteOption(latest.kind, route)) + others)
        }
    }

    /**
     * Shows [options] quickest first, keeping each in the place it already had when the
     * same ways are still there, and notes where each leaves the current route.
     */
    private fun arrange(options: List<RouteOption>) {
        val current = state.value
        val route = current.route ?: return
        val before = current.options.map { it.kind }
        val sorted = if (before.toSet() == options.map { it.kind }.toSet()) {
            options.sortedBy { before.indexOf(it.kind) }
        } else {
            options.sortedBy { it.route.seconds }
        }
        val points = route.points
        val remaining = DoubleArray(points.size)
        for (i in points.size - 2 downTo 0) remaining[i] = remaining[i + 1] + Geo.distance(points[i], points[i + 1])
        val index = HashMap<LatLng, Int>()
        points.forEachIndexed { i, point -> index.putIfAbsent(point, i) }
        val here = current.progress?.remainingMeters ?: remaining[0]
        forks = sorted.filter { it.kind != current.kind }.associate { option ->
            val own = option.route.points
            var i = 1
            while (i < own.size && own[i] in index) i++
            val shared = if (i > 1) index[own[i - 1]] else null
            option.kind to minOf(here, shared?.let { remaining[it] } ?: here)
        }
        mutableState.update { it.copy(options = sorted, passed = emptySet()) }
    }

    /** Marks the ways whose turning is behind the car, and looks for new ones. */
    private fun followAlternatives(position: LatLng, progress: Progress) {
        val current = state.value
        if (current.choosing || current.confirm != null || progress.onRoute == null) return
        val passed = forks.filterValues { progress.remainingMeters < it - FORK_SLACK }.keys
        val newly = passed.size > current.passed.size
        if (newly) mutableState.update { it.copy(passed = passed) }
        val last = alternativesAt ?: return
        val every = maxOf(ALTERNATIVES_EVERY, progress.remainingMeters * ALTERNATIVES_SHARE)
        val moved = Geo.distance(last, position)
        // One search at a time: a slow one is left to finish.
        if (alternativesJob?.isActive == true) return
        if (moved > every || (newly && moved > REROUTE_MOVED)) refreshAlternatives()
    }

    /**
     * Works out a new way from where the car is, once: a car park or an unmapped lane,
     * where no new route can bring the car onto a road, stays quiet.
     */
    private fun reroute(position: LatLng) {
        val last = reroutedFrom
        if (last != null && (Geo.distance(last, position) < REROUTE_MOVED || now() - reroutedAt < REROUTE_WAIT)) return
        viewModelScope.launch {
            if (guarded { engine.hasStreet(position) } == false) {
                mutableState.update { it.copy(message = OFF_STREETS) }
                return@launch
            }
            offRouteFixes = 0
            reroutedFrom = position
            reroutedAt = now()
            if (rerouteSaidAt.let { it == null || reroutedAt - it >= REROUTE_SPEAK_EVERY }) {
                rerouteSaidAt = reroutedAt
                say("لا بأس، أحسب طريقاً من هنا.")
            }
            dismissConfirm()
            plan(keepNavigating = true)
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

    /**
     * Takes another of the ways on offer, before or during a trip. While driving, one that
     * passes more of what the driver avoids is only taken after [confirmSelect].
     */
    fun select(kind: RouteKind) {
        val current = state.value
        val option = current.options.firstOrNull { it.kind == kind } ?: return
        val driving = current.screen == Screen.NAVIGATING
        if (driving && kind != current.kind) {
            if (kind in current.passed) return
            val harsher = option.route.exposedMeters > (current.route?.exposedMeters ?: 0.0) + 1
            if (harsher) {
                // The question is asked on the trip card, so the list of ways gives way to it.
                mutableState.update { it.copy(confirm = option, choosing = false) }
                confirmJob?.cancel()
                confirmJob = viewModelScope.launch {
                    delay(CONFIRM_FOR)
                    mutableState.update { it.copy(confirm = null) }
                }
                return
            }
        }
        take(option)
    }

    fun confirmSelect() {
        val option = state.value.confirm ?: return
        dismissConfirm()
        take(option)
    }

    fun dismissConfirm() {
        confirmJob?.cancel()
        mutableState.update { it.copy(confirm = null) }
    }

    private fun take(option: RouteOption) {
        val current = state.value
        val driving = current.screen == Screen.NAVIGATING
        if (driving) {
            follow(option.route)
            say("تم تغيير الطريق.")
        }
        mutableState.update { it.copy(kind = option.kind, route = option.route, choosing = false, passed = emptySet()) }
        if (driving) {
            keepTrip()
            current.position?.let(::advance)
            refreshAlternatives()
        }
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

    fun closeOptions() {
        mutableState.update { it.copy(choosing = false) }
        refreshAlternatives()
    }

    fun startNavigation() {
        val current = state.value
        val route = current.route ?: return
        if (current.position == null) {
            mutableState.update { it.copy(message = "التوجيه يحتاج إلى تفعيل الموقع") }
            return
        }
        follow(route)
        alternativesAt = current.position
        trip = TripRecord(
            at = now(), meters = route.meters.toInt(), before = current.before,
            practice = current.kind == RouteKind.PRACTICE, role = current.settings.role,
        )
        mutableState.update {
            it.copy(
                screen = Screen.NAVIGATING, customStart = null, message = null, tour = null, review = null,
                following = true, picking = false,
            )
        }
        reroutedFrom = null
        rerouteSaidAt = null
        arrange(current.options)
        keepTrip()
        updateNight()
        say("سنسير معاً بهدوء. يمكنك التوقف متى شئت.")
    }

    private fun follow(route: jo.saferoad.core.Route) {
        navigator = Navigator(route)
        guide = VoiceGuide(state.value.settings.role)
        offRouteFixes = 0
        arrived = false
        forks = emptyMap() // they belonged to the route being left
        mutableState.update { it.copy(progress = null) }
    }

    fun onPosition(position: LatLng, heading: Double? = null, accuracy: Double? = null) {
        this.heading = heading
        this.accuracy = accuracy
        mutableState.update {
            it.copy(
                position = position, heading = heading, accuracy = accuracy,
                message = it.message.takeUnless { shown -> shown == AWAITING_FIX },
            )
        }
        if (awaitingLocate) locate()
        if (awaitingPosition && state.value.screen == Screen.EXPLORE && state.value.destination != null) {
            awaitingPosition = false
            plan()
        }
        if (state.value.screen != Screen.NAVIGATING) return
        updateNight()
        advance(position)
    }

    private fun updateNight() {
        val current = state.value
        val position = current.position
        val night = current.screen == Screen.NAVIGATING && current.settings.nightMap &&
            position != null && Daylight.isDark(now(), position)
        if (night != current.night) mutableState.update { it.copy(night = night) }
    }

    private fun advance(position: LatLng) {
        val progress: Progress = navigator?.update(position, heading, accuracy) ?: return
        mutableState.update { it.copy(progress = progress) }
        guide.announce(progress, hazardsOnly = state.value.resting)?.let(::say)
        // Reaching a rest stop is not the end: the journey goes on from there.
        if (progress.arrived && !arrived && state.value.afterStop == null) store.saveTrip(null)
        arrived = arrived || progress.arrived // leaving the car park afterwards is not a detour
        val trusted = (accuracy ?: 0.0) <= USELESS_ACCURACY
        offRouteFixes = if (progress.offRoute && !arrived && trusted) offRouteFixes + 1 else 0
        // Someone pulling over to calm down is not to be told about new routes.
        if (state.value.resting || state.value.busy) return
        // Far off is certain sooner than a few metres off.
        if (offRouteFixes >= if (progress.strayed > 60) 2 else 3) {
            reroute(position)
        } else if (!progress.offRoute) {
            if (state.value.message == OFF_STREETS) mutableState.update { it.copy(message = null) }
            followAlternatives(position, progress)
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
        dismissConfirm()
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
        received?.let(::offerReceived)
    }

    /** Steps through what is ahead on the map; null closes the tour. */
    fun tour(index: Int?) = mutableState.update { it.copy(tour = index) }

    /**
     * Ends guidance, for example from the notification. [interrupted] keeps the trip to
     * be offered again: the app was closed, nobody said the journey was over.
     */
    fun endTrip(interrupted: Boolean = false) {
        if (state.value.screen != Screen.NAVIGATING) return
        routeJob?.cancel()
        alternativesJob?.cancel()
        dismissConfirm()
        forks = emptyMap()
        val finished = trip.takeIf { state.value.settings.tracking && !interrupted }
        val kept = store.loadTrip().takeIf { interrupted }
        if (!interrupted) store.saveTrip(null)
        trip = null
        mutableState.update {
            it.copy(
                screen = Screen.PREVIEW, progress = null, busy = false, resting = false, choosing = false,
                panic = false, review = finished, before = null, following = true, night = false,
            )
        }
        if (kept != null) {
            mutableState.update {
                it.copy(
                    screen = Screen.EXPLORE, route = null, options = emptyList(), destination = null,
                    afterStop = null, resumable = kept,
                )
            }
        }
        if (finished == null) received?.let(::offerReceived)
    }

    /** Back button and close button. Returns false when there is nothing left to close. */
    fun back(): Boolean {
        val current = state.value
        when {
            current.confirm != null -> dismissConfirm()
            current.panic -> closePanic()
            current.review != null -> rateAfter(null)
            current.tour != null -> tour(null)
            current.pressed != null -> dismissPressed()
            current.picking -> cancelPicking()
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
        else if (settings.alternatives != old.alternatives) refreshAlternatives()
        updateNight()
    }

    private fun say(text: String) {
        if (state.value.settings.voice) speak(text)
    }
}
