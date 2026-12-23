package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    FloatingCard(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.destination?.name.orEmpty(),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                )
                IconButton(openSettings) { Icon(Icons.Rounded.Tune, "ما الذي تتجنبه") }
                IconButton({ viewModel.back() }) { Icon(Icons.Rounded.Close, "إغلاق") }
            }
            Row(Modifier.fillMaxWidth()) {
                Stat(ArabicText.duration(route.seconds), "الوقت التقريبي", Modifier.weight(1f))
                Stat(ArabicText.distance(route.meters), "المسافة", Modifier.weight(1f))
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            val warnings = warnings(route)
            if (warnings.isEmpty()) {
                Notice("طريقك خالٍ مما اخترت تجنبه.")
            } else {
                warnings.forEach { Notice(it, warning = true) }
                Text(
                    "هذه المقاطع مظللة بالبرتقالي على الخريطة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
            state.message?.let { Notice(it, warning = true) }
            state.afterStop?.let {
                TextButton(viewModel::continueTrip) { Text("أكمل إلى ${it.name}") }
            }
            RaisedButton("ابدأ بهدوء", viewModel::startNavigation, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
        }
    }
}
