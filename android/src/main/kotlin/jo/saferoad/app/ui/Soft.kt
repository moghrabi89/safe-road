package jo.saferoad.app.ui

import android.graphics.Paint
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A wide, tinted shadow: the thing that makes surfaces look soft and lifted. */
fun Modifier.softShadow(
    radius: Dp,
    color: Color = Color(0x40284B63),
    blur: Dp = 24.dp,
    dy: Dp = 10.dp,
): Modifier = drawBehind {
    drawIntoCanvas { canvas ->
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.White.toArgb()
            setShadowLayer(blur.toPx(), 0f, dy.toPx(), color.toArgb())
        }
        val corner = CornerRadius(radius.toPx()).x
        canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner, corner, paint)
    }
}

/** A pillowy white panel: light from above, a bright rim and a deep soft shadow. */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(32.dp)
    Column(
        modifier
            .softShadow(32.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color.White, Palette.Panel)))
            .border(1.5.dp, Color.White, shape)
            .padding(padding),
        content = content,
    )
}

/** The main action: a thick button that sinks into its base when pressed. */
@Composable
fun RaisedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    top: Color = Palette.BrandLight,
    bottom: Color = Palette.Brand,
    base: Color = Palette.BrandDeep,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateDpAsState(if (pressed) 5.dp else 0.dp, label = "sink")
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .height(66.dp)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Box(
            Modifier.matchParentSize().padding(top = 7.dp)
                .softShadow(24.dp, bottom.copy(alpha = 0.55f), 18.dp, 8.dp)
                .clip(shape).background(base),
        )
        Row(
            Modifier.matchParentSize().padding(bottom = 7.dp).offset(y = sink)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(top, bottom)))
                .border(1.5.dp, Brush.verticalGradient(listOf(Color(0x99FFFFFF), Color.Transparent)), shape),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, Modifier.size(24.dp), tint = Color.White)
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** A round raised key for secondary actions. */
@Composable
fun SoftIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp)
            .softShadow(24.dp, blur = 10.dp, dy = 4.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color.White, Palette.PanelDeep)))
            .border(1.dp, Color.White, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = Palette.Ink)
    }
}

/** An icon sitting on a small glossy block. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    val shape = RoundedCornerShape(size * 0.34f)
    Box(
        modifier.size(size)
            .softShadow(size * 0.34f, color.copy(alpha = 0.5f), 10.dp, 5.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(color.lighten(0.35f), color)))
            .border(1.dp, Color(0x66FFFFFF), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.56f), tint = Color.White)
    }
}

fun Color.lighten(amount: Float) = Color(
    red + (1 - red) * amount, green + (1 - green) * amount, blue + (1 - blue) * amount, alpha,
)

/** A choice shown as a tile that is pressed in when selected. */
@Composable
fun ChoiceTile(
    label: String,
    icon: ImageVector,
    color: Color,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .softShadow(24.dp, if (checked) color.copy(alpha = 0.4f) else Color(0x22284B63), 14.dp, 6.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    if (checked) listOf(Color.White, color.lighten(0.82f)) else listOf(Color.White, Palette.Panel),
                ),
            )
            .border(2.dp, if (checked) color else Color.White, shape)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(12.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            IconBadge(icon, if (checked) color else Color(0xFFB4C0C8))
            Spacer(Modifier.height(10.dp))
            Text(
                label,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
        if (checked) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp).align(Alignment.TopEnd), tint = color)
    }
}

/** A small rounded label, used to show at a glance what is being avoided. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, color: Color = Palette.Brand) {
    Row(
        modifier.clip(CircleShape).background(color.lighten(0.88f)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Check, null, Modifier.size(15.dp), tint = color)
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.Ink, maxLines = 1)
    }
}

/** A figure on its own raised tile. */
@Composable
fun Stat(value: String, label: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.softShadow(22.dp, blur = 12.dp, dy = 5.dp).clip(RoundedCornerShape(22.dp))
            .background(Color.White).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color, size = 40.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodySmall, color = Palette.Muted, maxLines = 1)
        }
    }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    val color = if (warning) Palette.Warning else Palette.Brand
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(color.lighten(0.88f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (warning) Icons.Rounded.Warning else Icons.Rounded.CheckCircle, null, Modifier.size(22.dp), tint = color)
        Spacer(Modifier.width(10.dp))
        Text(text, color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}
