package jo.saferoad.app.ui

import jo.saferoad.core.RouteOption
import androidx.compose.ui.draw.alpha
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import jo.saferoad.core.RouteKind
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import jo.saferoad.core.Progress
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.TurnLeft
import androidx.compose.material.icons.rounded.TurnRight
import androidx.compose.material.icons.rounded.TurnSlightLeft
import androidx.compose.material.icons.rounded.TurnSlightRight
import androidx.compose.material.icons.rounded.UTurnLeft
import androidx.compose.material.icons.rounded.Straight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.UiState
import jo.saferoad.core.ArabicText
import jo.saferoad.core.Maneuver

// Left and right are physical directions: these icons must not mirror in the RTL layout.
internal fun icon(maneuver: Maneuver): ImageVector = when (maneuver) {
    Maneuver.LEFT, Maneuver.SHARP_LEFT -> Icons.Rounded.TurnLeft
    Maneuver.RIGHT, Maneuver.SHARP_RIGHT -> Icons.Rounded.TurnRight
    Maneuver.SLIGHT_LEFT -> Icons.Rounded.TurnSlightLeft
    Maneuver.SLIGHT_RIGHT -> Icons.Rounded.TurnSlightRight
    Maneuver.U_TURN -> Icons.Rounded.UTurnLeft
    Maneuver.ROUNDABOUT -> Icons.Rounded.RoundaboutRight
    Maneuver.ARRIVE -> Icons.Rounded.Flag
    Maneuver.DEPART, Maneuver.STRAIGHT -> Icons.Rounded.Straight
}

@Composable
fun BoxScope.NavigationOverlay(state: UiState, viewModel: AppViewModel, openSettings: () -> Unit) {
    val progress = state.progress
    Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        InstructionCard(progress)
        progress?.hazardAhead?.takeIf { it.second < 600 }?.let { (exposure, distance) ->
            val where = if (distance < 20) "الآن" else "بعد ${ArabicText.distance(distance)}"
            SoftCard(padding = 6.dp) { Notice("${ArabicText.hazard(exposure.hazard)} $where", warning = true) }
        }
        if (progress?.offRoute == true && !progress.arrived) {
            SoftCard(padding = 6.dp) { Notice("خرجت عن المسار، لا بأس. أبحث عن طريق جديد…") }
        }
        state.message?.let { SoftCard(padding = 6.dp) { Notice(it, warning = true) } }
        state.afterStop?.let {
            SoftCard(padding = 4.dp) { TextButton(viewModel::continueTrip) { Text("أكمل إلى ${it.name}") } }
        }
    }

    if (state.choosing) {
        SoftCard(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 440.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("خيارات الطريق", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "اختر والسيارة متوقفة",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Warning,
                        )
                    }
                    SoftIconButton(Icons.Rounded.Tune, "ما الذي تتجنبه", openSettings)
                    Spacer(Modifier.width(8.dp))
                    SoftIconButton(Icons.Rounded.Close, "إبقاء الطريق الحالي", viewModel::closeOptions)
                }
                RouteChoices(state.options, state.kind, viewModel::select)
            }
        }
    } else {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (!state.following) {
            SoftIconButton(Icons.Rounded.MyLocation, "ارجع إلى موقعي", viewModel::recenter)
        }
        if (state.confirm != null) {
            ConfirmWay(state.confirm, viewModel::dismissConfirm, viewModel::confirmSelect)
        } else if (state.settings.alternatives && state.options.size > 1) {
            AlternativesBar(state, viewModel::select)
        }
        SoftCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val left = remainingSeconds(state)
                    Text(
                        left?.let { "${ArabicText.duration(it)} · تصل ${clock(it)}" } ?: "المتبقي",
                        style = MaterialTheme.typography.bodySmall, color = Palette.Muted,
                    )
                    Text(
                        progress?.let { ArabicText.distance(it.remainingMeters) } ?: "…",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                SoftIconButton(Icons.Rounded.AltRoute, "خيارات الطريق", viewModel::showOptions)
                Spacer(Modifier.width(10.dp))
                SoftIconButton(Icons.Rounded.Close, "إنهاء الرحلة", { viewModel.back() })
            }
            Spacer(Modifier.height(12.dp))
            RaisedButton("أريد أن أتوقف", viewModel::panic, Modifier.fillMaxWidth(), Icons.Rounded.PauseCircle)
        }
        }
    }
}

/** What is left of the chosen route, in proportion to the distance still to drive. */
private fun remainingSeconds(state: UiState): Double? {
    val route = state.route ?: return null
    val progress = state.progress ?: return null
    if (route.meters <= 0) return null
    return route.seconds * (progress.remainingMeters / route.meters).coerceIn(0.0, 1.0)
}

private fun clock(secondsFromNow: Double): String =
    SimpleDateFormat("H:mm", Locale.US).format(Date(System.currentTimeMillis() + (secondsFromNow * 1000).toLong()))

/** Asked in place of the bar, with keeping the calm way as the large button. */
@Composable
private fun ConfirmWay(option: RouteOption, onKeep: () -> Unit, onTake: () -> Unit) {
    SoftCard(Modifier.fillMaxWidth()) {
        Text(
            "هذا الطريق يمر بـ${ArabicText.distance(option.route.exposedMeters)} مما تتجنبه.",
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(10.dp))
        RaisedButton("ابقَ على طريقي", onKeep, Modifier.fillMaxWidth())
        TextButton(onTake, Modifier.align(Alignment.CenterHorizontally)) { Text("خذ هذا الطريق") }
    }
}

/** The other ways from here, fastest first, each in its own colour: one touch takes one. */
@Composable
private fun AlternativesBar(state: UiState, onSelect: (RouteKind) -> Unit) {
    // The order is settled when the ways are looked up, so that no button moves by itself.
    val timed = state.options.map { option ->
        val seconds = if (option.kind == state.kind) remainingSeconds(state) else null
        option to (seconds ?: option.route.seconds)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        timed.take(4).forEach { (option, seconds) ->
            val look = option.kind.look
            val chosen = option.kind == state.kind
            val gone = !chosen && option.kind in state.passed
            Column(
                Modifier.weight(1f).alpha(if (gone) 0.4f else 1f).softShadow(18.dp, blur = 10.dp, dy = 4.dp).clip(RoundedCornerShape(18.dp))
                    .background(if (chosen) look.deep else Color.White)
                    .selectable(chosen, enabled = !gone, role = Role.RadioButton) { onSelect(option.kind) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    ArabicText.duration(seconds), fontWeight = FontWeight.Bold, maxLines = 1,
                    color = if (chosen) Color.White else look.deep,
                )
                Text(
                    if (gone) "فات مفرقه" else (if (option.route.exposedMeters >= 1) "⚠ " else "") + look.label,
                    style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    color = if (chosen) Color.White else Palette.Muted,
                )
            }
        }
    }
}

/** The next manoeuvre on a solid coloured block, readable at a glance. */
@Composable
private fun InstructionCard(progress: Progress?) {
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier.fillMaxWidth()
            .softShadow(32.dp, Palette.Brand.copy(alpha = 0.55f), 24.dp, 12.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Palette.BrandLight, Palette.Brand, Palette.BrandDeep)))
            .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color.Transparent)), shape)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (progress == null) {
            Text("بانتظار إشارة الموقع…", color = Color.White, style = MaterialTheme.typography.titleLarge)
        } else {
            Box(
                Modifier.size(72.dp).softShadow(24.dp, Color(0x55002A26), 12.dp, 6.dp)
                    .clip(RoundedCornerShape(24.dp)).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon(progress.next.maneuver), null, Modifier.size(48.dp), tint = Palette.Brand)
            }
            Column {
                Text(
                    if (progress.arrived) "وصلت إلى وجهتك" else ArabicText.distance(progress.metersToNext),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!progress.arrived) {
                    Text(
                        ArabicText.instruction(progress.next),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}
