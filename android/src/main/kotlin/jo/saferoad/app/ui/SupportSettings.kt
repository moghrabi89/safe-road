package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import jo.saferoad.app.Settings
import jo.saferoad.app.label
import jo.saferoad.app.report
import jo.saferoad.app.summary
import jo.saferoad.core.ArabicText
import jo.saferoad.core.Practice
import jo.saferoad.core.TripRole

@Composable
private fun Heading(text: String) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

/** Who is travelling, triggers, a trusted person, the journal and therapist guided practice. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportSettings(settings: Settings, onChange: (Settings) -> Unit, onShare: (String) -> Unit) {
    val avoid = settings.avoid
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Toggle("خريطة ليلية أثناء القيادة", settings.nightMap) { onChange(settings.copy(nightMap = it)) }
        Toggle("اعرض مسارات بديلة أثناء السير", settings.alternatives) { onChange(settings.copy(alternatives = it)) }
        Heading("من يستخدم التطبيق الآن؟")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TripRole.entries.forEach { role ->
                FilterChip(settings.role == role, { onChange(settings.copy(role = role)) }, { Text(role.label) })
            }
        }

        Heading("ما يقلقني أيضاً")
        Toggle("المنحدرات الشديدة", avoid.steep) { onChange(settings.copy(avoid = avoid.copy(steep = it))) }
        Toggle("اعبر الطرق الرئيسية عند الإشارات", avoid.crossings) {
            onChange(settings.copy(avoid = avoid.copy(crossings = it)))
        }
        if (avoid.zones.isEmpty()) {
            Text(
                "لتحديد مكان الحادث: اضغط مطولاً على الخريطة واختر «ابتعد عن هذا المكان».",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("أماكن أبتعد عنها: ${avoid.zones.size}", Modifier.weight(1f))
                TextButton({ onChange(settings.copy(avoid = avoid.copy(zones = emptyList()))) }) { Text("مسحها") }
            }
        }

        Heading("شخص موثوق")
        OutlinedTextField(
            settings.contactName, { onChange(settings.copy(contactName = it)) },
            Modifier.fillMaxWidth(), singleLine = true, label = { Text("الاسم") },
        )
        OutlinedTextField(
            settings.contactPhone, { onChange(settings.copy(contactPhone = it.trim())) },
            Modifier.fillMaxWidth(), singleLine = true, label = { Text("رقم الهاتف") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )

        Heading("سجل التوتر")
        Toggle("اسألني قبل الرحلة وبعدها", settings.tracking) { onChange(settings.copy(tracking = it)) }
        if (settings.journal.isNotEmpty()) {
            Text(summary(settings.journal), style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton({ onShare(report(settings.journal)) }) { Text("شارك التقرير مع المعالج") }
                TextButton({ onChange(settings.copy(journal = emptyList())) }) { Text("مسح السجل", color = Palette.Warning) }
            }
        }

        Heading("خطوات تدريجية مع أخصائي")
        PracticeSettings(settings, onChange)
    }
}

/** Off by default, and switched on only after saying a specialist is involved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PracticeSettings(settings: Settings, onChange: (Settings) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    val practice = settings.practice
    Toggle("أعرض عليّ خطوة تدريب", practice != null) { on ->
        if (on) asking = true else onChange(settings.copy(practice = null))
    }
    if (practice != null) {
        Text(
            "تظهر كخيار منفصل قبل الرحلة إن وُجد طريق مناسب، ولا تُختار تلقائياً.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
        )
        Practice.ALLOWED.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { hazard ->
                    FilterChip(
                        practice.hazard == hazard,
                        { onChange(settings.copy(practice = practice.copy(hazard = hazard))) },
                        { Text(ArabicText.hazard(hazard)) },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100, 300, 600).forEach { meters ->
                FilterChip(
                    practice.maxMeters == meters,
                    { onChange(settings.copy(practice = practice.copy(maxMeters = meters))) },
                    { Text("حتى $meters متر") },
                )
            }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("قبل التفعيل") },
            text = {
                Text(
                    "مواجهة ما يخيفك جزء من العلاج حين يقودها أخصائي، وقد تؤذي إن جرت دونه. " +
                        "فعّل هذه الميزة فقط إن كان أخصائي نفسي يرافقك واتفقتما على الخطوة.",
                )
            },
            confirmButton = {
                TextButton({
                    onChange(settings.copy(practice = Practice(Practice.ALLOWED.first(), 100)))
                    asking = false
                }) { Text("نعم، يرافقني أخصائي") }
            },
            dismissButton = { TextButton({ asking = false }) { Text("ليس الآن") } },
        )
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
