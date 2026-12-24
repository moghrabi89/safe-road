package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.app.offline.MapPack
import jo.saferoad.app.offline.OfflineState
import jo.saferoad.app.offline.PACKS

/** What the offline map screen shows and can do. */
class OfflineMapsUi(
    val state: OfflineState,
    val download: (MapPack) -> Unit,
    val cancel: () -> Unit,
    val delete: (MapPack) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsSheet(maps: OfflineMapsUi, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Panel) {
        OfflineMapsContent(maps)
    }
}

@Composable
fun OfflineMapsContent(maps: OfflineMapsUi) {
    val state = maps.state
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("الخريطة دون إنترنت", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "نزّل «الأردن كاملاً» ثم المناطق التي تسير فيها، كلاً على حدة. تُستخدم تلقائياً عند انقطاع الإنترنت. " +
                "يُفضَّل الواي فاي، وأبقِ التطبيق مفتوحاً أثناء التنزيل.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
        )
        state.error?.let { Notice(it, warning = true) }
        PACKS.forEach { pack ->
            val installed = pack.id in state.installed
            SoftCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(
                        if (installed) Icons.Rounded.CheckCircle else Icons.Rounded.Map,
                        if (installed) Color(0xFF2FA86F) else Color(0xFF3F8FD6),
                        size = 38.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(pack.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    when {
                        state.active == pack.id -> TextButton(maps.cancel) { Text("إيقاف") }
                        installed -> TextButton({ maps.delete(pack) }) { Text("حذف", color = Palette.Warning) }
                        else -> TextButton({ maps.download(pack) }, enabled = state.active == null) { Text("تنزيل") }
                    }
                }
                if (state.active == pack.id) {
                    LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
        }
    }
}
