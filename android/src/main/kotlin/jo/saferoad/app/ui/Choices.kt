package jo.saferoad.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddRoad
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.RoundaboutRight
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import jo.saferoad.core.AvoidOptions

/** One thing that can be avoided, as the screens show it. */
class Choice(
    val label: String,
    val icon: ImageVector,
    val color: Color,
    val selected: (AvoidOptions) -> Boolean,
    val set: (AvoidOptions, Boolean) -> AvoidOptions,
)

val CHOICES = listOf(
    Choice("الأنفاق", Icons.Rounded.Terrain, Color(0xFF7C6BD6), { it.tunnels }, { a, v -> a.copy(tunnels = v) }),
    Choice("السريعة", Icons.Rounded.Speed, Color(0xFFE8664F), { it.highways }, { a, v -> a.copy(highways = v) }),
    Choice("الرئيسية", Icons.Rounded.AddRoad, Color(0xFFEE9A2E), { it.mainRoads }, { a, v -> a.copy(mainRoads = v) }),
    Choice(
        "العريضة", Icons.Rounded.DirectionsCar, Color(0xFF3F8FD6),
        { it.secondaryRoads }, { a, v -> a.copy(secondaryRoads = v) },
    ),
    Choice("الجسور", Icons.Rounded.ViewDay, Color(0xFF2FA86F), { it.bridges }, { a, v -> a.copy(bridges = v) }),
    Choice(
        "الدوارات", Icons.Rounded.RoundaboutRight, Color(0xFFD65C9A),
        { it.roundabouts }, { a, v -> a.copy(roundabouts = v) },
    ),
)

/** The six choices as a grid of tiles, three to a row. */
@Composable
fun ChoiceGrid(avoid: AvoidOptions, onChange: (AvoidOptions) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CHOICES.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { choice ->
                    ChoiceTile(
                        choice.label, choice.icon, choice.color, choice.selected(avoid),
                        { onChange(choice.set(avoid, it)) }, Modifier.weight(1f),
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
