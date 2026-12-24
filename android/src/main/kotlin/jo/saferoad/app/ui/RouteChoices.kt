package jo.saferoad.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jo.saferoad.core.ArabicText
import jo.saferoad.core.RouteKind
import jo.saferoad.core.RouteOption

/**
 * Each kind of way has its own colour, running from calm green to hurried red. A route is
 * drawn as a gradient from [light] at the start to [deep] at the destination.
 */
class RouteLook(val label: String, val light: Color, val deep: Color)

val RouteKind.look: RouteLook
    get() = when (this) {
        RouteKind.CALM -> RouteLook("الأهدأ", Color(0xFF4ADE80), Color(0xFF0B8A45))
        RouteKind.ALTERNATIVE -> RouteLook("هادئ بديل", Color(0xFF5BC8FF), Color(0xFF1666C5))
        RouteKind.BALANCED -> RouteLook("متوازن", Color(0xFFFFCF4D), Color(0xFFD9770A))
        RouteKind.DIRECT -> RouteLook("الأسرع", Color(0xFFFF8A7A), Color(0xFFC92A3B))
        RouteKind.PRACTICE -> RouteLook("خطوة تدريب", Color(0xFFC4A7FF), Color(0xFF6D3FD1))
    }

fun exposure(option: RouteOption): String =
    if (option.route.exposedMeters < 1) "خالٍ مما تتجنبه"
    else "${ArabicText.distance(option.route.exposedMeters)} مما تتجنبه"

/** The ways on offer, one raised row each; the chosen one is tinted with its colour. */
@Composable
fun RouteChoices(
    options: List<RouteOption>,
    selected: RouteKind,
    onSelect: (RouteKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val look = option.kind.look
            val chosen = option.kind == selected
            val shape = RoundedCornerShape(20.dp)
            Row(
                Modifier.fillMaxWidth()
                    .softShadow(20.dp, if (chosen) look.deep.copy(alpha = 0.35f) else Color(0x1F284B63), 10.dp, 4.dp)
                    .clip(shape)
                    .background(if (chosen) look.light.lighten(0.82f) else Color.White)
                    .border(2.dp, if (chosen) look.deep else Color.White, shape)
                    .selectable(chosen, role = Role.RadioButton) { onSelect(option.kind) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(8.dp).height(34.dp).clip(CircleShape).background(Brush.verticalGradient(listOf(look.light, look.deep))))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(look.label, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        exposure(option),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (option.route.exposedMeters < 1) Color(0xFF0B8A45) else Palette.Warning,
                        maxLines = 1,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(ArabicText.duration(option.route.seconds), fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(
                        ArabicText.distance(option.route.meters),
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.Muted,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.size(2.dp))
            }
        }
    }
}
