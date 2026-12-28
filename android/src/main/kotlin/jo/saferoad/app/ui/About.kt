package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.BuildConfig

/** What a person who was handed the app should be able to read: limits, privacy and credits. */
@Composable
fun About() {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        TextButton({ open = !open }) { Text("حول التطبيق · الإصدار ${BuildConfig.VERSION_NAME}") }
        if (!open) return@Column
        Section(
            "السلامة",
            "التطبيق مساعد وليس ضماناً. قد تكون الخريطة ناقصة أو قديمة، فاتبع إشارات المرور وما تراه أمامك. " +
                "لا تلمس الهاتف والسيارة تتحرك. ليس أداة علاج ولا يغني عن مختص. في الطوارئ اتصل بـ911.",
        )
        Section(
            "الخصوصية",
            "أماكنك وسجلك على هاتفك فقط. لا حسابات ولا تتبع ولا إعلانات. تحميل صورة الخريطة يتصل بخادم " +
                "OpenFreeMap، وفتح رابط خرائط مختصر يتصل بـ Google.",
        )
        Section(
            "المصادر والتراخيص",
            "بيانات الطرق والأماكن © OpenStreetMap ومساهموه (رخصة ODbL، openstreetmap.org/copyright).\n" +
                "الخريطة: OpenFreeMap © OpenMapTiles. الارتفاعات: SRTM.\n" +
                "العرض: MapLibre (BSD). التطبيق: رخصة MIT، github.com/moghrabi89/safe-road",
        )
    }
}

@Composable
private fun Section(title: String, body: String) {
    Text(title, fontWeight = FontWeight.Bold)
    Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
}
