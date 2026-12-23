package jo.saferoad.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** White floating card with a soft deep shadow. */
@Composable
fun FloatingCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.shadow(18.dp, RoundedCornerShape(26.dp), spotColor = Palette.Ink.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(26.dp),
        color = Palette.Surface,
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

/** A raised button that sinks when pressed, the "3D" accent of the design. */
@Composable
fun RaisedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = Palette.Brand,
    highlight: Color = Palette.BrandLight,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .height(60.dp)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Box(
            Modifier.matchParentSize().padding(top = 6.dp).clip(shape)
                .background(color.copy(alpha = 0.55f).compositeOverInk()),
        )
        Row(
            Modifier.matchParentSize().padding(bottom = 6.dp).offset(y = if (pressed) 4.dp else 0.dp)
                .clip(shape).background(Brush.verticalGradient(listOf(highlight, color))),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(22.dp), tint = Color.White)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun Color.compositeOverInk(): Color = Color(
    red = red * alpha + Palette.Ink.red * (1 - alpha),
    green = green * alpha + Palette.Ink.green * (1 - alpha),
    blue = blue * alpha + Palette.Ink.blue * (1 - alpha),
)

@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    Text(
        text,
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (warning) Palette.WarningSoft else Palette.BrandSoft)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        color = if (warning) Palette.Warning else Palette.Ink,
        textAlign = TextAlign.Start,
        style = MaterialTheme.typography.bodyMedium,
    )
}
