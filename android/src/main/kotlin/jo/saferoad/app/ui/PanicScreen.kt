package jo.saferoad.app.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jo.saferoad.app.AppViewModel
import jo.saferoad.app.Screen
import jo.saferoad.app.UiState
import jo.saferoad.app.platform.PhoneActions
import jo.saferoad.core.TripRole

/** Jordan's single emergency number. */
const val EMERGENCY = "911"

private fun steps(state: UiState): List<String> = when {
    state.screen != Screen.NAVIGATING -> listOf("اجلس أو قف في مكان آمن.", "ضع قدميك على الأرض وأرخِ كتفيك.")
    state.settings.role == TripRole.PASSENGER -> listOf(
        "قل للسائق: أحتاج أن نتوقف.",
        "أسند ظهرك، ولا تراقب الطريق. انظر إلى يديك.",
    )
    else -> listOf(
        "شغّل الغمازات الأربع.",
        "خفف السرعة بالتدريج.",
        "توقف على اليمين في مكان آمن.",
        "شدّ الفرامل اليدوية. الآن تنفّس.",
    )
}

/** One large calm screen that needs no network: stop safely, breathe, reach someone. */
@Composable
fun PanicScreen(state: UiState, viewModel: AppViewModel, actions: PhoneActions) {
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFE5F7F4), Color(0xFFF4F7F9))))
            .safeDrawingPadding()
            .padding(20.dp),
    ) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "أنت بخير. هذه النوبة ستمرّ.",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        SoftCard(Modifier.fillMaxWidth()) {
            steps(state).forEachIndexed { index, step ->
                Text("${index + 1}. $step", style = MaterialTheme.typography.titleMedium)
            }
        }
        BreathingCircle()
        SoftCard(Modifier.fillMaxWidth()) {
            Text("ثبّت انتباهك هنا", fontWeight = FontWeight.Bold)
            Text(
                "سمِّ 5 أشياء تراها، و4 تلمسها، و3 تسمعها، وشيئين تشمّهما، وشيئاً تتذوقه.",
                color = Palette.Muted,
            )
        }
        val settings = state.settings
        if (settings.contactPhone.isNotBlank()) {
            val name = settings.contactName.ifBlank { "الشخص الموثوق" }
            RaisedButton("اتصل بـ $name", { actions.call(settings.contactPhone) }, Modifier.fillMaxWidth(), Icons.Rounded.Call)
            TextButton({ actions.message(settings.contactPhone, state.position) }) {
                androidx.compose.material3.Icon(Icons.Rounded.Sms, null, Modifier.size(20.dp))
                Text("  أرسل له رسالة بموقعي")
            }
        } else {
            Text(
                "أضف شخصاً موثوقاً من الإعدادات ليظهر زر الاتصال به هنا.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
                textAlign = TextAlign.Center,
            )
        }
        TextButton({ actions.call(EMERGENCY) }) {
            androidx.compose.material3.Icon(Icons.Rounded.LocalHospital, null, tint = Color(0xFFC92A3B))
            Text("  ألم في الصدر أو ضيق شديد أو خطر؟ اتصل $EMERGENCY", color = Color(0xFFC92A3B))
        }
        if (state.restStops.isNotEmpty()) {
            SoftCard(Modifier.fillMaxWidth()) {
                Text("أماكن هادئة قريبة للوقوف", fontWeight = FontWeight.Bold)
                state.restStops.take(3).forEach { place -> PlaceRow(place) { viewModel.choose(place) } }
            }
        }
        if (state.screen == Screen.NAVIGATING) {
            state.position?.let { here ->
                TextButton({ viewModel.avoidStreet(here) }) { Text("تجنّب الشارع الذي أنا فيه مستقبلاً") }
            }
        }
    }
        Spacer(Modifier.height(10.dp))
        RaisedButton(
            if (state.screen == Screen.NAVIGATING) "أنا جاهز للمتابعة" else "أنا أفضل الآن",
            viewModel::closePanic,
            Modifier.fillMaxWidth(),
            Icons.AutoMirrored.Rounded.ArrowBack,
        )
    }
}

/** Four seconds in, four held, six out: a slow exhale helps the body settle. */
@Composable
private fun BreathingCircle() {
    val transition = rememberInfiniteTransition(label = "breathing")
    val size by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 14_000
                0.55f at 0 using FastOutSlowInEasing
                1f at 4_000
                1f at 8_000 using FastOutSlowInEasing
                0.55f at 14_000
            },
            RepeatMode.Restart,
        ),
        label = "size",
    )
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 14f,
        animationSpec = infiniteRepeatable(tween(14_000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "phase",
    )
    Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
        // Soft rings that swell with the breath, around a glossy sphere.
        Box(Modifier.size(150.dp).scale(size).background(Palette.BrandLight.copy(alpha = 0.16f), CircleShape))
        Box(Modifier.size(122.dp).scale(size).background(Palette.BrandLight.copy(alpha = 0.28f), CircleShape))
        Box(
            Modifier.size(94.dp).scale(0.7f + size * 0.3f)
                .softShadow(47.dp, Palette.Brand.copy(alpha = 0.5f), 18.dp, 8.dp)
                .background(Brush.radialGradient(listOf(Color(0xFF9BF0E1), Palette.Brand)), CircleShape),
        )
        Text(
            when {
                phase < 4 -> "شهيق"
                phase < 8 -> "احبس"
                else -> "زفير"
            },
            color = Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}
