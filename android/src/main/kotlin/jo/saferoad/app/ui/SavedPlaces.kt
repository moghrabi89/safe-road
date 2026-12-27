package jo.saferoad.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.PinDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.SavedSlot
import jo.saferoad.app.Settings

val SavedSlot.icon get() = if (this == SavedSlot.HOME) Icons.Rounded.Home else Icons.Rounded.Work
val SavedSlot.color get() = if (this == SavedSlot.HOME) Color(0xFF109E8C) else Color(0xFF3F8FD6)

/** Home and work as two keys, then the latest destinations. */
@Composable
fun SavedPlaces(
    settings: Settings,
    viewModel: AppViewModel,
    openPlaces: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            SavedSlot.entries.forEach { slot ->
                val set = settings.saved(slot) != null
                Row(
                    Modifier.weight(1f)
                        .softShadow(20.dp, blur = 10.dp, dy = 4.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .clickable { viewModel.goTo(slot) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(slot.icon, if (set) slot.color else Color(0xFFB4C0C8), size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(slot.label, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(
                            if (set) "انطلق" else "اضغط لتحديده",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        (settings.favorites.take(2).map { it to Icons.Rounded.Star } +
            settings.history.map { it.place }.filter { visit -> settings.favorites.none { it.location == visit.location } }
                .take(1).map { it to Icons.Rounded.History }).forEach { (place, icon) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable { viewModel.choose(place) }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Text(place.name, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(openPlaces) {
                Icon(Icons.Rounded.Star, null, Modifier.size(18.dp))
                Text("  أماكني وسجلي")
            }
            TextButton(viewModel::startPicking) {
                Icon(Icons.Rounded.PinDrop, null, Modifier.size(18.dp))
                Text("  اختر من الخريطة")
            }
        }
    }
}
