package jo.saferoad.app.ui

import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import jo.saferoad.app.counts
import jo.saferoad.app.ahead
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Tune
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
    var rating by rememberSaveable { mutableStateOf(false) }
    SoftCard(modifier.fillMaxWidth().heightIn(max = 580.dp)) {
        // The details scroll; the way to set off never leaves the screen.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                state.destination?.let { place ->
                    val kept = state.settings.favorites.any { it.location == place.location }
                    SoftIconButton(
                        if (kept) Icons.Rounded.Star else Icons.Rounded.StarBorder, "المفضلة",
                        { viewModel.toggleFavorite(place) },
                    )
                }
                SoftIconButton(Icons.Rounded.Tune, "ما الذي تتجنبه", openSettings)
                SoftIconButton(Icons.Rounded.Close, "إغلاق", { viewModel.back() })
            }
            val warnings = warnings(route)
            if (warnings.isEmpty()) {
                Notice("طريقك خالٍ مما اخترت تجنبه.")
            } else {
                warnings.forEach { Notice(it, warning = true) }
            }
            RouteChoices(state.options, state.kind, viewModel::select)
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(counts(route), style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            if (ahead(route).isNotEmpty()) {
                TextButton({ viewModel.tour(0) }) { Text("ماذا ينتظرني؟ استعرضه على الخريطة") }
            }
            if (state.dark) Notice("ستصل بعد حلول الظلام.", warning = true)
            state.message?.let { Notice(it, warning = true) }
            state.afterStop?.let {
                TextButton(viewModel::continueTrip) { Text("أكمل إلى ${it.name}") }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (rating) {
            Text("كيف تشعر الآن؟ 1 هادئ، 10 متوتر", style = MaterialTheme.typography.bodySmall)
            RatingRow(state.before, { viewModel.rateBefore(it); rating = false })
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            if (state.settings.tracking) {
                TextButton({ rating = !rating }) {
                    Text(state.before?.let { "توتري الآن: $it" } ?: "قيّم توتري (اختياري)")
                }
            }
            PanicButton(viewModel)
        }
        RaisedButton("ابدأ بهدوء", viewModel::startNavigation, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
    }
}
