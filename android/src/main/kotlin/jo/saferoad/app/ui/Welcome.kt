package jo.saferoad.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jo.saferoad.core.AvoidOptions

/** First start: a calm full screen that asks what worries the driver. */
@Composable
fun WelcomeScreen(initial: AvoidOptions, onAccept: (AvoidOptions) -> Unit) {
    var avoid by remember { mutableStateOf(initial) }
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFD9F3EE), Color(0xFFF4F7F9), Color(0xFFF4F7F9))))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IsoTown(Modifier.fillMaxWidth().height(200.dp))
        Text("الطريق الآمن", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text("ما الذي يقلقك على الطريق؟", style = MaterialTheme.typography.titleMedium, color = Palette.Muted)
        Spacer(Modifier.height(18.dp))
        ChoiceGrid(avoid, { avoid = it })
        Spacer(Modifier.height(22.dp))
        RaisedButton("لنبدأ بهدوء", { onAccept(avoid) }, Modifier.fillMaxWidth(), Icons.Rounded.Navigation)
        Spacer(Modifier.height(14.dp))
        Text(
            "الخرائط قد تكون ناقصة، فاتبع إشارات المرور وما تراه أمامك، ولا تلمس الهاتف أثناء القيادة. " +
                "التطبيق لا يغني عن مختص نفسي.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Muted,
            textAlign = TextAlign.Center,
        )
    }
}

/** A tiny isometric town with a calm path winding through it, drawn so no image assets are needed. */
@Composable
private fun IsoTown(modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.height / 200f
        fun at(x: Float, y: Float) = Offset(size.width / 2 + x * unit, y * unit)
        // The ground is a floating slab with a visible edge.
        slab(at(0f, 112f), 150f * unit, 72f * unit, 14f * unit, Color(0xFFCFEBDD), Color(0xFF9CCBB5))
        val path = Path().apply {
            moveTo(at(-112f, 128f).x, at(-112f, 128f).y)
            cubicTo(at(-40f, 170f).x, at(-40f, 170f).y, at(-20f, 80f).x, at(-20f, 80f).y, at(30f, 108f).x, at(30f, 108f).y)
            cubicTo(at(62f, 126f).x, at(62f, 126f).y, at(78f, 100f).x, at(78f, 100f).y, at(96f, 84f).x, at(96f, 84f).y)
        }
        val round = { width: Float -> Stroke(width * unit, cap = StrokeCap.Round, join = StrokeJoin.Round) }
        drawPath(path, Color.White, style = round(19f))
        drawPath(path, Palette.Brand, style = round(9f))
        block(at(-70f, 96f), 26f * unit, 34f * unit, Color(0xFFF7D9C4))
        block(at(-22f, 66f), 24f * unit, 50f * unit, Color(0xFFD9D2F4))
        block(at(40f, 72f), 28f * unit, 30f * unit, Color(0xFFCFE3F7))
        block(at(20f, 150f), 22f * unit, 24f * unit, Color(0xFFFBE8B8))
        // Destination pin.
        val pin = at(96f, 62f)
        drawOval(Color(0x33284B63), at(84f, 80f), androidx.compose.ui.geometry.Size(24f * unit, 9f * unit))
        drawLine(Palette.BrandDeep, pin, at(96f, 84f), 4f * unit, StrokeCap.Round)
        drawCircle(Brush.radialGradient(listOf(Palette.BrandLight, Palette.Brand), pin, 20f * unit), 16f * unit, pin)
        drawCircle(Color.White, 6f * unit, pin)
    }
}

private fun DrawScope.face(color: Color, points: List<Offset>) {
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.slab(center: Offset, w: Float, h: Float, depth: Float, top: Color, side: Color) {
    val left = center + Offset(-w, 0f)
    val right = center + Offset(w, 0f)
    val front = center + Offset(0f, h)
    val down = Offset(0f, depth)
    face(side, listOf(left, front, front + down, left + down))
    face(side.copy(alpha = 0.8f), listOf(front, right, right + down, front + down))
    face(top, listOf(left, center + Offset(0f, -h), right, front))
}

/** A box standing on [base] (the centre of its footprint), lit from the left. */
private fun DrawScope.block(base: Offset, half: Float, height: Float, color: Color) {
    val left = base + Offset(-half, 0f)
    val right = base + Offset(half, 0f)
    val front = base + Offset(0f, half / 2)
    val back = base + Offset(0f, -half / 2)
    val up = Offset(0f, -height)
    face(Color(0x2A284B63), listOf(left, front, front + Offset(half, -half / 3), right + Offset(half / 2, 0f), back))
    face(color, listOf(left, front, front + up, left + up))
    face(Color(color.red * 0.82f, color.green * 0.82f, color.blue * 0.86f), listOf(front, right, right + up, front + up))
    face(color.lighten(0.55f), listOf(left + up, back + up, right + up, front + up))
}
