package jo.saferoad.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.SavedSlot
import jo.saferoad.app.Settings
import jo.saferoad.core.Place
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val STAR = Color(0xFFE8A317)

/** Home, work, favourites and everything chosen before, in one place. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesSheet(settings: Settings, viewModel: AppViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Panel) {
        PlacesContent(settings, viewModel, onDismiss)
    }
}

@Composable
fun PlacesContent(settings: Settings, viewModel: AppViewModel, onDone: () -> Unit) {
    var renaming by remember { mutableStateOf<Place?>(null) }
    val date = remember { SimpleDateFormat("d/M HH:mm", Locale.US) }
    fun go(place: Place) {
        onDone()
        viewModel.choose(place)
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("أماكني", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        SavedSlot.entries.forEach { slot ->
            val place = settings.saved(slot)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(slot.icon, if (place == null) Color(0xFFB4C0C8) else slot.color, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable(enabled = place != null) { onDone(); viewModel.goTo(slot) }) {
                    Text(slot.label, fontWeight = FontWeight.Bold)
                    Text(place?.name ?: "غير محدد", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                }
                TextButton({ onDone(); viewModel.pickFor(slot) }) { Text(if (place == null) "تحديد" else "تغيير") }
                if (place != null) {
                    IconButton({ viewModel.forget(slot) }) { Icon(Icons.Rounded.Delete, "مسح ${slot.label}") }
                }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        Text("المفضلة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (settings.favorites.isEmpty()) {
            Text("اضغط على النجمة بجانب أي مكان لحفظه هنا.", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
        settings.favorites.forEach { place ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Star, null, Modifier.size(22.dp), tint = STAR)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { go(place) }.padding(vertical = 6.dp)) {
                    Text(place.name, maxLines = 1)
                    if (place.area.isNotEmpty()) {
                        Text(place.area, style = MaterialTheme.typography.bodySmall, color = Palette.Muted, maxLines = 1)
                    }
                }
                IconButton({ renaming = place }) { Icon(Icons.Rounded.Edit, "تغيير الاسم") }
                IconButton({ viewModel.toggleFavorite(place) }) { Icon(Icons.Rounded.Delete, "حذف من المفضلة") }
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("السجل", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (settings.history.isNotEmpty()) TextButton(viewModel::clearHistory) { Text("مسح الكل") }
        }
        if (settings.history.isEmpty()) {
            Text("ستظهر هنا الأماكن التي تختارها.", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
        settings.history.forEach { visit ->
            val favorite = settings.favorites.any { it.location == visit.place.location }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, null, Modifier.size(22.dp), tint = Palette.Muted)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).clickable { go(visit.place) }.padding(vertical = 6.dp)) {
                    Text(visit.place.name, maxLines = 1)
                    if (visit.at > 0) {
                        Text(date.format(Date(visit.at)), style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                    }
                }
                IconButton({ viewModel.toggleFavorite(visit.place) }) {
                    Icon(if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "المفضلة", tint = STAR)
                }
                IconButton({ viewModel.forgetVisit(visit) }) { Icon(Icons.Rounded.Delete, "حذف من السجل") }
            }
        }
    }

    renaming?.let { place ->
        var name by remember(place) { mutableStateOf(place.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("اسم المكان") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton({
                    viewModel.renameFavorite(place, name)
                    renaming = null
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton({ renaming = null }) { Text("إلغاء") } },
        )
    }
}
