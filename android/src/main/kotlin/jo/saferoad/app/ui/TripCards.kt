package jo.saferoad.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.UiState
import jo.saferoad.app.ahead
import jo.saferoad.core.ArabicText

/** Ten keys from calm to very tense, in two rows so each is big enough to press. */
@Composable
fun RatingRow(selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in listOf(1..5, 6..10)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                for (value in row) {
                    val chosen = value == selected
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (chosen) Palette.Brand else Palette.BrandSoft)
                            .clickable { onSelect(value) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$value", color = if (chosen) Color.White else Palette.Ink, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** Asked once the car has stopped, and always skippable. */
@Composable
fun ReviewCard(state: UiState, viewModel: AppViewModel, modifier: Modifier) {
    SoftCard(modifier.fillMaxWidth()) {
        Text("كيف تشعر بعد الرحلة؟", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("1 هادئ، 10 متوتر جداً", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        Spacer(Modifier.height(10.dp))
        RatingRow(null, { viewModel.rateAfter(it) })
        state.review?.before?.let {
            Text("قبل الانطلاق كان: $it", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
        TextButton({ viewModel.rateAfter(null) }, Modifier.align(Alignment.CenterHorizontally)) { Text("تخطَّ") }
    }
}

/** "What is ahead", one point at a time, with the map behind it showing where. */
@Composable
fun TourCard(state: UiState, viewModel: AppViewModel, modifier: Modifier) {
    val route = state.route ?: return
    val items = ahead(route)
    val index = state.tour ?: return
    val item = items.getOrNull(index) ?: return
    SoftCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${index + 1} من ${items.size}", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.unwanted) Palette.Warning else Palette.Ink,
                )
                Text("بعد ${ArabicText.distance(item.meters)} من البداية", style = MaterialTheme.typography.bodySmall)
            }
            SoftIconButton(Icons.Rounded.Close, "إنهاء الاستعراض", { viewModel.tour(null) })
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton({ viewModel.tour(index - 1) }, enabled = index > 0) { Text("السابق", textAlign = TextAlign.Start) }
            TextButton({ viewModel.tour(if (index < items.lastIndex) index + 1 else null) }) {
                Text(if (index < items.lastIndex) "التالي" else "انتهيت")
            }
        }
    }
}

/** The calm screen is one touch away from everywhere. */
@Composable
fun PanicButton(viewModel: AppViewModel, modifier: Modifier = Modifier) {
    TextButton(viewModel::panic, modifier) { Text("أحتاج أن أهدأ الآن", fontWeight = FontWeight.Bold) }
}
