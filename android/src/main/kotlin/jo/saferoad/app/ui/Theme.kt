package jo.saferoad.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import jo.saferoad.app.R

object Palette {
    val Brand = Color(0xFF109E8C)
    val BrandLight = Color(0xFF3FD0B9)
    val BrandDeep = Color(0xFF08685C)
    val BrandSoft = Color(0xFFE3F5F2)
    val Panel = Color(0xFFF4F7F9)
    val PanelDeep = Color(0xFFE6EDF1)
    val Ink = Color(0xFF17333A)
    val Muted = Color(0xFF64797F)
    val Surface = Color(0xFFFFFFFF)
    val Warning = Color(0xFFB4610A)
    val WarningSoft = Color(0xFFFFF1DE)
}

private val Tajawal = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.Bold),
)

private fun Typography.withFamily(): Typography {
    fun TextStyle.arabic() = copy(fontFamily = Tajawal)
    return copy(
        headlineLarge = headlineLarge.arabic(),
        headlineMedium = headlineMedium.arabic(),
        headlineSmall = headlineSmall.arabic(),
        titleLarge = titleLarge.arabic(),
        titleMedium = titleMedium.arabic(),
        titleSmall = titleSmall.arabic(),
        bodyLarge = bodyLarge.arabic(),
        bodyMedium = bodyMedium.arabic(),
        bodySmall = bodySmall.arabic(),
        labelLarge = labelLarge.arabic(),
        labelMedium = labelMedium.arabic(),
    )
}

@Composable
fun SafeRoadTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Palette.Brand,
        onPrimary = Color.White,
        primaryContainer = Palette.BrandSoft,
        onPrimaryContainer = Palette.Ink,
        secondaryContainer = Palette.BrandSoft,
        background = Palette.Surface,
        surface = Palette.Surface,
        surfaceContainerHigh = Palette.Surface,
        onSurface = Palette.Ink,
        onSurfaceVariant = Palette.Muted,
    )
    MaterialTheme(colorScheme = colors, typography = Typography().withFamily()) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}
