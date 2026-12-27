package jo.saferoad.app.ui

import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.foundation.layout.offset
import jo.saferoad.core.LatLng
import jo.saferoad.app.platform.PhoneActions
import androidx.compose.foundation.background
import jo.saferoad.app.SavedSlot
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.LocalPharmacy
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.SavedTrip
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState
import jo.saferoad.core.Place

/** The map with the controls of the current screen floating above it. */
@Composable
fun MainScreen(
    state: UiState,
    viewModel: AppViewModel,
    offline: OfflineMapsUi? = null,
    actions: PhoneActions = PhoneActions.NONE,
    /** The point under the middle of the map. */
    centre: () -> LatLng? = { null },
    /** Asked for the driver's position: permission and the phone's setting are checked first. */
    locate: () -> Unit = viewModel::locate,
    map: @Composable () -> Unit,
) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var mapsOpen by rememberSaveable { mutableStateOf(false) }
    var placesOpen by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        map()
        // The tip of the pin marks the middle of the map.
        if (state.picking) {
            Icon(
                Icons.Rounded.LocationOn, "المكان المختار",
                Modifier.align(Alignment.Center).offset(y = (-26).dp).size(52.dp),
                tint = Palette.Brand,
            )
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp)) {
            when (state.screen) {
                Screen.EXPLORE -> if (!state.picking) {
                    SearchPanel(state, viewModel, { settingsOpen = true }, Modifier.align(Alignment.TopCenter))
                }
                Screen.PREVIEW -> {
                    Column(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(10.dp)) {
                        LocateButton(locate)
                        when {
                            state.review != null -> ReviewCard(state, viewModel, Modifier)
                            state.tour != null -> TourCard(state, viewModel, Modifier)
                            else -> PreviewCard(state, viewModel, { settingsOpen = true }, Modifier)
                        }
                    }
                }
                Screen.NAVIGATING -> NavigationOverlay(state, viewModel, locate) { settingsOpen = true }
            }
            val bottom = Modifier.align(Alignment.BottomCenter)
            // The button rides above whichever card is showing.
            val results = state.results.isNotEmpty() && !state.picking
            if (state.screen == Screen.EXPLORE && state.pressed == null && !results) {
                Column(bottom, Arrangement.spacedBy(10.dp)) {
                    LocateButton(locate)
                    if (!state.picking) {
                        when {
                            state.loading -> Working("أجهّز خريطة الأردن…", Modifier)
                            state.busy -> Working("أبحث عن طريق هادئ…", Modifier)
                            state.resumable != null -> ResumeCard(state.resumable, viewModel, Modifier)
                            state.saving != null -> PickCard(state.saving, viewModel, Modifier)
                            else ->
                                HomeCard(
                                    state, viewModel, { settingsOpen = true }, offline?.let { { mapsOpen = true } },
                                    { placesOpen = true }, Modifier,
                                )
                        }
                    }
                    if (state.picking) {
                        SoftCard(Modifier.fillMaxWidth()) {
                            Text("حرّك الخريطة حتى يصير الدبوس فوق المكان", fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(10.dp))
                            RaisedButton(
                                "اختر هذا المكان", { centre()?.let(viewModel::pickAt) }, Modifier.fillMaxWidth(),
                                Icons.Rounded.Navigation,
                            )
                            TextButton(viewModel::cancelPicking, Modifier.align(Alignment.CenterHorizontally)) {
                                Text("إلغاء")
                            }
                        }
                    }
                }
            }
            if (state.pressed != null) PointActions(viewModel, state, bottom)
        }
    }

    if (settingsOpen) {
        SettingsSheet(state.settings, viewModel::updateSettings, actions.share) { settingsOpen = false }
    }
    if (mapsOpen && offline != null) OfflineMapsSheet(offline) { mapsOpen = false }
    if (placesOpen) PlacesSheet(state.settings, viewModel) { placesOpen = false }
    if (state.panic) PanicScreen(state, viewModel, actions)
    if (!state.settings.welcomed) {
        WelcomeScreen(state.settings.avoid) {
            viewModel.updateSettings(state.settings.copy(avoid = it, welcomed = true))
        }
    }
}

/** Offers the trip that was cut short; it starts only if the driver says so. */
@Composable
private fun ResumeCard(trip: SavedTrip, viewModel: AppViewModel, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth()) {
        Text("كانت لديك رحلة إلى", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        Text(trip.destination.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        RaisedButton("متابعة الرحلة", viewModel::resumeTrip, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
        TextButton(viewModel::dismissResume, Modifier.align(Alignment.CenterHorizontally)) { Text("لا، انتهت") }
    }
}

/** Always within reach: take the map back to where the driver is. */
@Composable
internal fun LocateButton(onClick: () -> Unit) {
    SoftIconButton(Icons.Rounded.MyLocation, "موقعي الحالي", onClick)
}

/** Saved places first, then what is being avoided, readable at a glance. */
@Composable
private fun HomeCard(
    state: UiState,
    viewModel: AppViewModel,
    openSettings: () -> Unit,
    openMaps: (() -> Unit)?,
    openPlaces: () -> Unit,
    modifier: Modifier,
) {
    SoftCard(modifier.fillMaxWidth()) {
        state.message?.let {
            Notice(it, warning = state.destination != null)
            Spacer(Modifier.height(10.dp))
        }
        SavedPlaces(state.settings, viewModel, openPlaces)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.clickable(onClickLabel = "ما الذي تتجنبه", onClick = openSettings).horizontalScroll(rememberScrollState()),
            Arrangement.spacedBy(8.dp),
        ) {
            CHOICES.filter { it.selected(state.settings.avoid) }.forEach { Chip("بلا ${it.label}", color = it.color) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            PanicButton(viewModel)
            if (openMaps != null) {
                TextButton(openMaps) {
                    Icon(Icons.Rounded.CloudDownload, null, Modifier.size(20.dp))
                    Text("  دون إنترنت")
                }
            }
        }
    }
}

/** Shown while the driver is picking where home or work is. */
@Composable
private fun PickCard(slot: SavedSlot, viewModel: AppViewModel, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(slot.icon, slot.color)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("أين ${slot.label}؟", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "ابحث عنه، أو اضغط مطولاً على الخريطة",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
            SoftIconButton(Icons.Rounded.Close, "إلغاء", { viewModel.pickFor(null) })
        }
        TextButton(viewModel::startPicking, Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Rounded.PinDrop, null, Modifier.size(18.dp))
            Text("  اختر من الخريطة")
        }
    }
}

@Composable
private fun PointActions(viewModel: AppViewModel, state: UiState, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("هذه النقطة", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            SoftIconButton(Icons.Rounded.Close, "إغلاق", viewModel::dismissPressed)
        }
        Spacer(Modifier.height(14.dp))
        state.saving?.let { slot ->
            RaisedButton("هنا ${slot.label}", { viewModel.savePressed(slot) }, Modifier.fillMaxWidth(), slot.icon)
            return@SoftCard
        }
        RaisedButton("اذهب إلى هنا", viewModel::goToPressed, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(viewModel::startFromPressed) {
                Icon(Icons.Rounded.MyLocation, null, Modifier.size(18.dp))
                Text("  ابدأ من هنا")
            }
            TextButton({ state.pressed?.let(viewModel::avoidStreet) }) {
                Icon(Icons.Rounded.DoNotDisturbOn, null, Modifier.size(18.dp), tint = Palette.Warning)
                Text("  تجنّب هذا الشارع", color = Palette.Warning)
            }
        }
        TextButton(viewModel::favoritePressed) {
            Icon(Icons.Rounded.Star, null, Modifier.size(18.dp))
            Text("  أضف إلى المفضلة")
        }
        TextButton({ state.pressed?.let(viewModel::avoidPlace) }) {
            Icon(Icons.Rounded.DoNotDisturbOn, null, Modifier.size(18.dp), tint = Palette.Warning)
            Text("  هنا وقع الحادث: ابتعد عن المكان", color = Palette.Warning)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            SavedSlot.entries.forEach { slot ->
                TextButton({ viewModel.savePressed(slot) }) {
                    Icon(slot.icon, null, Modifier.size(18.dp))
                    Text("  احفظه ${slot.label}")
                }
            }
        }
    }
}

@Composable
private fun Working(text: String, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 4.dp)
            Text(text, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun SearchPanel(state: UiState, viewModel: AppViewModel, openSettings: () -> Unit, modifier: Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().softShadow(32.dp).clip(CircleShape).background(Color.White).padding(6.dp)) {
            TextField(
                value = state.query,
                onValueChange = viewModel::onQuery,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("إلى أين تريد أن تذهب؟", color = Palette.Muted) },
                leadingIcon = { IconBadge(Icons.Rounded.Search, Palette.Brand, Modifier.padding(start = 2.dp), 40.dp) },
                trailingIcon = {
                    if (state.query.isEmpty()) {
                        IconButton(openSettings) { Icon(Icons.Rounded.Tune, "ما الذي تتجنبه", tint = Palette.Ink) }
                    } else {
                        IconButton({ viewModel.onQuery("") }) { Icon(Icons.Rounded.Close, "مسح") }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        if (state.customStart != null) {
            SoftCard(padding = 4.dp) {
                TextButton(viewModel::clearStart) { Text("البداية: نقطة على الخريطة (اضغط للعودة إلى موقعك)") }
            }
        }
        if (state.results.isNotEmpty()) {
            SoftCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(state.results) { place -> PlaceRow(place) { viewModel.choose(place) } }
                }
            }
        }
    }
}

private class Kind(val name: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color)

private val KINDS = mapOf(
    "locality" to Kind("منطقة", Icons.Rounded.Place, Color(0xFF0E9C8B)),
    "street" to Kind("شارع", Icons.Rounded.Navigation, Color(0xFF3F8FD6)),
    "parking" to Kind("موقف سيارات", Icons.Rounded.LocalParking, Color(0xFF3F8FD6)),
    "fuel" to Kind("محطة وقود", Icons.Rounded.LocalGasStation, Color(0xFFEE9A2E)),
    "cafe" to Kind("مقهى", Icons.Rounded.Coffee, Color(0xFFA9775A)),
    "mosque" to Kind("مسجد", Icons.Rounded.Mosque, Color(0xFF2FA86F)),
    "park" to Kind("حديقة", Icons.Rounded.Park, Color(0xFF4CA64C)),
    "pharmacy" to Kind("صيدلية", Icons.Rounded.LocalPharmacy, Color(0xFF7C6BD6)),
    "hospital" to Kind("مستشفى", Icons.Rounded.LocalHospital, Color(0xFFE8664F)),
    "restaurant" to Kind("مطعم", Icons.Rounded.Place, Color(0xFFEE9A2E)),
    "shop" to Kind("متجر", Icons.Rounded.Place, Color(0xFF3F8FD6)),
    "school" to Kind("مدرسة", Icons.Rounded.Place, Color(0xFFA9775A)),
    "college" to Kind("جامعة", Icons.Rounded.Place, Color(0xFFA9775A)),
    "hotel" to Kind("فندق", Icons.Rounded.Place, Color(0xFF7C6BD6)),
    "bank" to Kind("بنك", Icons.Rounded.Place, Color(0xFF3F8FD6)),
    "government" to Kind("دائرة حكومية", Icons.Rounded.Place, Color(0xFFA9775A)),
    "clinic" to Kind("عيادة", Icons.Rounded.LocalHospital, Color(0xFFE8664F)),
    "church" to Kind("كنيسة", Icons.Rounded.Place, Color(0xFFA9775A)),
    "library" to Kind("مكتبة", Icons.Rounded.Place, Color(0xFFA9775A)),
)

fun describe(place: Place): String =
    listOfNotNull(KINDS[place.kind]?.name, place.area.ifEmpty { null }).joinToString(" · ")

@Composable
fun PlaceRow(place: Place, onClick: () -> Unit) {
    val kind = KINDS[place.kind]
    Row(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(10.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(kind?.icon ?: Icons.Rounded.Place, kind?.color ?: Palette.Brand, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(place.name, fontWeight = FontWeight.Bold, maxLines = 1)
            describe(place).takeIf { it.isNotEmpty() }?.let {
                Text(it, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
        }
    }
}
