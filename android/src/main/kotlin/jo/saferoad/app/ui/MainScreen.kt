package jo.saferoad.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import jo.saferoad.core.AvoidOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState
import jo.saferoad.core.Place

/** The map with the controls of the current screen floating above it. */
@Composable
fun MainScreen(state: UiState, viewModel: AppViewModel, map: @Composable () -> Unit) {
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        map()
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(14.dp)) {
            when (state.screen) {
                Screen.EXPLORE -> SearchPanel(state, viewModel, { settingsOpen = true }, Modifier.align(Alignment.TopCenter))
                Screen.PREVIEW -> PreviewCard(state, viewModel, { settingsOpen = true }, Modifier.align(Alignment.BottomCenter))
                Screen.NAVIGATING -> NavigationOverlay(state, viewModel)
            }
            val bottom = Modifier.align(Alignment.BottomCenter)
            if (state.screen == Screen.EXPLORE) {
                when {
                    state.loading -> Working("أجهّز خريطة الأردن…", bottom)
                    state.busy -> Working("أبحث عن طريق هادئ…", bottom)
                    state.message != null -> FloatingCard(bottom) { Notice(state.message, warning = true) }
                    state.results.isEmpty() -> FloatingCard(bottom) {
                        Text("ابحث عن وجهتك، أو اضغط مطولاً على الخريطة.", color = Palette.Muted)
                    }
                }
            }
        }
    }

    if (state.pressed != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPressed,
            title = { Text("هذه النقطة") },
            text = {
                Column {
                    Text("ماذا تريد أن تفعل بها؟")
                    TextButton({ state.pressed?.let(viewModel::avoidStreet) }) { Text("تجنّب هذا الشارع دائماً") }
                }
            },
            confirmButton = { TextButton(viewModel::goToPressed) { Text("اذهب إلى هنا") } },
            dismissButton = { TextButton(viewModel::startFromPressed) { Text("ابدأ من هنا") } },
        )
    }
    if (settingsOpen) {
        SettingsSheet(state.settings, viewModel::updateSettings) { settingsOpen = false }
    }
    if (!state.settings.welcomed) {
        WelcomeDialog(state.settings.avoid) {
            viewModel.updateSettings(state.settings.copy(avoid = it, welcomed = true))
        }
    }
}

@Composable
private fun Working(text: String, modifier: Modifier) {
    FloatingCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(Modifier.size(26.dp))
            Text(text)
        }
    }
}

@Composable
private fun SearchPanel(state: UiState, viewModel: AppViewModel, openSettings: () -> Unit, modifier: Modifier) {
    FloatingCard(modifier.fillMaxWidth()) {
        TextField(
            value = state.query,
            onValueChange = viewModel::onQuery,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("إلى أين تريد أن تذهب؟") },
            leadingIcon = { Icon(Icons.Rounded.Search, "بحث") },
            trailingIcon = {
                if (state.query.isEmpty()) {
                    IconButton(openSettings) { Icon(Icons.Rounded.Tune, "ما الذي تتجنبه") }
                } else {
                    IconButton({ viewModel.onQuery("") }) { Icon(Icons.Rounded.Close, "مسح") }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Palette.BrandSoft,
                unfocusedContainerColor = Palette.BrandSoft,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            shape = MaterialTheme.shapes.large,
        )
        if (state.customStart != null) {
            TextButton(viewModel::clearStart) { Text("البداية: نقطة على الخريطة (اضغط للعودة إلى موقعك)") }
        }
        if (state.results.isNotEmpty()) {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(state.results) { place ->
                    PlaceRow(place) { viewModel.choose(place) }
                    HorizontalDivider(color = Palette.BrandSoft)
                }
            }
        }
    }
}

private val KIND_NAMES = mapOf(
    "locality" to "منطقة", "street" to "شارع", "parking" to "موقف سيارات", "fuel" to "محطة وقود",
    "cafe" to "مقهى", "mosque" to "مسجد", "park" to "حديقة", "pharmacy" to "صيدلية", "hospital" to "مستشفى",
)

fun describe(place: Place): String =
    listOfNotNull(KIND_NAMES[place.kind], place.area.ifEmpty { null }).joinToString(" · ")

@Composable
fun PlaceRow(place: Place, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(place.name) },
        supportingContent = describe(place).takeIf { it.isNotEmpty() }?.let { { Text(it, color = Palette.Muted) } },
        leadingContent = { Icon(Icons.Rounded.Place, null, tint = Palette.Brand) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun WelcomeDialog(initial: AvoidOptions, onAccept: (AvoidOptions) -> Unit) {
    var avoid by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("أهلاً بك في الطريق الآمن") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Text("ما الذي يقلقك على الطريق؟ سنبعدك عنه قدر الإمكان.", fontWeight = FontWeight.Bold)
                Worry("الأنفاق", avoid.tunnels) { avoid = avoid.copy(tunnels = it) }
                Worry("الطرق السريعة", avoid.highways) { avoid = avoid.copy(highways = it) }
                Worry("الطرق الرئيسية", avoid.mainRoads) { avoid = avoid.copy(mainRoads = it) }
                Worry("الشوارع العريضة", avoid.secondaryRoads) { avoid = avoid.copy(secondaryRoads = it) }
                Worry("الجسور", avoid.bridges) { avoid = avoid.copy(bridges = it) }
                Worry("الدوارات", avoid.roundabouts) { avoid = avoid.copy(roundabouts = it) }
                Text("بيانات الخرائط قد تكون ناقصة أو قديمة. انتبه دائماً للطريق واللافتات، وجهّز رحلتك قبل أن تتحرك.")
                Text("التطبيق يساعدك على الطريق، ولا يغني عن دعم مختص نفسي إن احتجت إليه.")
            }
        },
        confirmButton = { TextButton({ onAccept(avoid) }) { Text("فهمت، لنبدأ") } },
    )
}

@Composable
private fun Worry(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = 10.dp))
    }
}
