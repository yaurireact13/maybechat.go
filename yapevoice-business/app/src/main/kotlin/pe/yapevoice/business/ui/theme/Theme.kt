package pe.yapevoice.business.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pe.yapevoice.business.data.settings.ThemeMode

// Identidad: verde esmeralda, negro elegante, blanco y gris oscuro.
val Emerald = Color(0xFF19D27E)
val EmeraldDeep = Color(0xFF0B8F55)
val Ink = Color(0xFF0B0F0E)
val Graphite = Color(0xFF1B2421)

@Immutable
data class ExtraColors(
    val success: Color,
    val warning: Color,
    val warningContainer: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val onHero: Color,
    val onHeroMuted: Color,
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(Emerald, Color(0xFFF5B84B), Color(0xFF3A2D10), Ink, Graphite, Color.White, Color(0xFFB7C7BF))
}

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Emerald,
    onPrimary = Color(0xFF02150B),
    primaryContainer = Color(0xFF0F3D27),
    onPrimaryContainer = Color(0xFFB5F5D3),
    secondary = Color(0xFF8FB5A2),
    onSecondary = Color(0xFF0B1511),
    secondaryContainer = Color(0xFF22302A),
    onSecondaryContainer = Color(0xFFD5E8DD),
    tertiary = Color(0xFFF5B84B),
    onTertiary = Color(0xFF2B1B00),
    background = Ink,
    onBackground = Color(0xFFE6EDEA),
    surface = Color(0xFF111715),
    onSurface = Color(0xFFE6EDEA),
    surfaceVariant = Color(0xFF1B2421),
    onSurfaceVariant = Color(0xFF9FB0A8),
    surfaceContainerLowest = Color(0xFF0B0F0E),
    surfaceContainerLow = Color(0xFF111715),
    surfaceContainer = Color(0xFF151C19),
    surfaceContainerHigh = Color(0xFF1B2421),
    surfaceContainerHighest = Color(0xFF222D29),
    outline = Color(0xFF3A4842),
    outlineVariant = Color(0xFF26312C),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2A0606),
    errorContainer = Color(0xFF4A1616),
    onErrorContainer = Color(0xFFFFD9D9),
)

private val LightColors: ColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF5E0),
    onPrimaryContainer = Color(0xFF00391F),
    secondary = Color(0xFF45685A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCEBE3),
    onSecondaryContainer = Color(0xFF12281F),
    tertiary = Color(0xFF9A5B00),
    onTertiary = Color.White,
    background = Color(0xFFF3F7F5),
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE7EEEA),
    onSurfaceVariant = Color(0xFF4C5C54),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FBF9),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEEF3F0),
    surfaceContainerHighest = Color(0xFFE7EEEA),
    outline = Color(0xFF8A9A92),
    outlineVariant = Color(0xFFD5DFDA),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFBDAD7),
    onErrorContainer = Color(0xFF410002),
)

private val DarkExtra = ExtraColors(
    success = Emerald, warning = Color(0xFFF5B84B), warningContainer = Color(0xFF3A2D10),
    heroStart = Color(0xFF0F2A1D), heroEnd = Color(0xFF0B0F0E), onHero = Color.White, onHeroMuted = Color(0xFFB7C7BF),
)
private val LightExtra = ExtraColors(
    success = EmeraldDeep, warning = Color(0xFF9A5B00), warningContainer = Color(0xFFFFEFD0),
    heroStart = Color(0xFF0B8F55), heroEnd = Color(0xFF06402A), onHero = Color.White, onHeroMuted = Color(0xFFD3F0E1),
)

private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
)

private val base = Typography()
private val AppTypography = Typography(
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp),
)

/** Cifras de ancho fijo para que los importes no «bailen» al cambiar. */
val NumberStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun YapeVoiceTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalExtraColors provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

val MaterialTheme.extra: ExtraColors
    @Composable get() = LocalExtraColors.current

@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background == Ink
