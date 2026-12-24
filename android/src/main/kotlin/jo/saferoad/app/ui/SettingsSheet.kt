package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.Settings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(settings: Settings, onChange: (Settings) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Panel) {
        SettingsContent(settings, onChange)
    }
}

@Composable
fun SettingsContent(settings: Settings, onChange: (Settings) -> Unit) {
    val avoid = settings.avoid
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("ما الذي تريد تجنبه؟", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        ChoiceGrid(avoid, { onChange(settings.copy(avoid = it)) }, Modifier.padding(vertical = 10.dp))
        Toggle("تجنب صارم ولو طال الطريق", avoid.strict) { onChange(settings.copy(avoid = avoid.copy(strict = it))) }
        Toggle("التوجيه الصوتي", settings.voice) { onChange(settings.copy(voice = it)) }
        if (avoid.blocked.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("شوارع طلبت تجنبها: ${avoid.blocked.size}", Modifier.weight(1f))
                TextButton({ onChange(settings.copy(avoid = avoid.copy(blocked = emptyList()))) }) { Text("مسحها") }
            }
        }
        if (settings.home != null || settings.work != null || settings.recents.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("البيت والعمل والوجهات الأخيرة", Modifier.weight(1f))
                TextButton({ onChange(settings.copy(home = null, work = null, recents = emptyList())) }) { Text("مسحها") }
            }
        }
        OutlinedTextField(
            value = settings.serverUrl,
            onValueChange = { onChange(settings.copy(serverUrl = it.trim())) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            singleLine = true,
            label = { Text("خادم خاص (اختياري، https)") },
            supportingText = { Text("اتركه فارغاً ليبقى كل شيء على هاتفك") },
        )
        Text(
            "بيانات الطرق والأماكن: © OpenStreetMap ومساهموه. عرض الخريطة: OpenFreeMap.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
        )
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
