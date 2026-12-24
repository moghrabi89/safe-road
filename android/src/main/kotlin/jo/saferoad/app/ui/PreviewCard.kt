package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.UiState
import jo.saferoad.core.ArabicText
import jo.saferoad.core.Route

/** One line per kind of unwanted road, so the driver knows before setting off. */
fun warnings(route: Route): List<String> = route.exposures.groupBy { it.hazard }.map { (hazard, parts) ->
    val places = if (parts.size > 1) " في ${parts.size} مواضع" else ""
    "${ArabicText.hazard(hazard)}: ${ArabicText.distance(parts.sumOf { it.meters })}$places لا يمكن تجنبه"
}

@Composable
fun PreviewCard(state: UiState, viewModel: AppViewModel, openSettings: () -> Unit, modifier: Modifier) {
    val route = state.route ?: return
    SoftCard(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("وجهتك", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                    Text(
                        state.destination?.name.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                }
                SoftIconButton(Icons.Rounded.Tune, "ما الذي تتجنبه", openSettings)
                SoftIconButton(Icons.Rounded.Close, "إغلاق", { viewModel.back() })
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Stat(
                    ArabicText.duration(route.seconds), "الوقت التقريبي",
                    Icons.Rounded.Schedule, Color(0xFF7C6BD6), Modifier.weight(1f),
                )
                Stat(
                    ArabicText.distance(route.meters), "المسافة",
                    Icons.Rounded.Route, Color(0xFF3F8FD6), Modifier.weight(1f),
                )
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val warnings = warnings(route)
            if (warnings.isEmpty()) {
                Notice("طريقك خالٍ مما اخترت تجنبه.")
            } else {
                warnings.forEach { Notice(it, warning = true) }
            }
            state.message?.let { Notice(it, warning = true) }
            state.afterStop?.let {
                TextButton(viewModel::continueTrip) { Text("أكمل إلى ${it.name}") }
            }
            RaisedButton("ابدأ بهدوء", viewModel::startNavigation, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
        }
    }
}
