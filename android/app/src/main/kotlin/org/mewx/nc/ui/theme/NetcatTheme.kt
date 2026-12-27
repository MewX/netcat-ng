package org.mewx.nc.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.mewx.nc.data.prefs.AppThemeStyle
import org.mewx.nc.data.prefs.DarkModePreference

/**
 * WCAG 2.1 contrast-verified Cobalt Blue & Midnight Black palettes.
 * Anchored directly to #003791 (Deep Cobalt), #00439C (Accent Cobalt), #0070D1 (Interactive Blue),
 * and #090A0F / #000000 (Midnight Black / Pure OLED) to avoid M3 TonalSpot chroma wash-out.
 */
val CobaltLightColorScheme = lightColorScheme(
    primary = Color(0xFF003791),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9E5FF),
    onPrimaryContainer = Color(0xFF001947),
    secondary = Color(0xFF4A5A75),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE5F5),
    onSecondaryContainer = Color(0xFF121E33),
    tertiary = Color(0xFF0070D1),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD1E9FF),
    onTertiaryContainer = Color(0xFF001D38),
    background = Color(0xFFF7F9FD),
    onBackground = Color(0xFF0D1321),
    surface = Color(0xFFF7F9FD),
    onSurface = Color(0xFF0D1321),
    surfaceVariant = Color(0xFFE0E7F3),
    onSurfaceVariant = Color(0xFF434B5E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF3FA),
    surfaceContainer = Color(0xFFE8EEF7),
    surfaceContainerHigh = Color(0xFFE0E7F3),
    surfaceContainerHighest = Color(0xFFD7E0EE),
    outline = Color(0xFF727B8E),
    outlineVariant = Color(0xFFC7D0E0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val MidnightBlackColorScheme = darkColorScheme(
    primary = Color(0xFF6BB3FF),
    onPrimary = Color(0xFF001B44),
    primaryContainer = Color(0xFF003791),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9FB1CC),
    onSecondary = Color(0xFF0F1A2B),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFDCE5F5),
    tertiary = Color(0xFF3EA3FF),
    onTertiary = Color(0xFF001C3B),
    tertiaryContainer = Color(0xFF00439C),
    onTertiaryContainer = Color(0xFFE5F0FF),
    background = Color(0xFF090A0F),
    onBackground = Color(0xFFF2F5FA),
    surface = Color(0xFF090A0F),
    onSurface = Color(0xFFF2F5FA),
    surfaceVariant = Color(0xFF1D222E),
    onSurfaceVariant = Color(0xFFA7B1C4),
    surfaceContainerLowest = Color(0xFF06070B),
    surfaceContainerLow = Color(0xFF0F1118),
    surfaceContainer = Color(0xFF151922),
    surfaceContainerHigh = Color(0xFF1D222E),
    surfaceContainerHighest = Color(0xFF262C3B),
    outline = Color(0xFF7A869C),
    outlineVariant = Color(0xFF283042),
    error = Color(0xFFFF6B81),
    onError = Color(0xFF4A0010),
    errorContainer = Color(0xFF6E0D22),
    onErrorContainer = Color(0xFFFFD9DE)
)

val PureOledMidnightColorScheme = MidnightBlackColorScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF080A10),
    surfaceContainer = Color(0xFF10131C),
    surfaceContainerHigh = Color(0xFF181C28),
    surfaceContainerHighest = Color(0xFF212636),
    outlineVariant = Color(0xFF232A3A)
)

val DeepCobaltDarkColorScheme = darkColorScheme(
    primary = Color(0xFF78BCFF),
    onPrimary = Color(0xFF001A40),
    primaryContainer = Color(0xFF00439C),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFA5BEE8),
    onSecondary = Color(0xFF0B1A36),
    secondaryContainer = Color(0xFF162C59),
    onSecondaryContainer = Color(0xFFDCE8FF),
    tertiary = Color(0xFF4DB5FF),
    onTertiary = Color(0xFF001B38),
    tertiaryContainer = Color(0xFF003791),
    onTertiaryContainer = Color(0xFFE5F0FF),
    background = Color(0xFF050D21),
    onBackground = Color(0xFFEEF4FF),
    surface = Color(0xFF050D21),
    onSurface = Color(0xFFEEF4FF),
    surfaceVariant = Color(0xFF14254D),
    onSurfaceVariant = Color(0xFFAFC2E3),
    surfaceContainerLowest = Color(0xFF030918),
    surfaceContainerLow = Color(0xFF08132B),
    surfaceContainer = Color(0xFF0D1B3B),
    surfaceContainerHigh = Color(0xFF14254D),
    surfaceContainerHighest = Color(0xFF1C3161),
    outline = Color(0xFF7D93BA),
    outlineVariant = Color(0xFF243A6B),
    error = Color(0xFFFF6B81),
    onError = Color(0xFF4A0010),
    errorContainer = Color(0xFF6E0D22),
    onErrorContainer = Color(0xFFFFD9DE)
)

@Immutable
data class NetcatExtendedColors(
    val online: Color,
    val onlineContainer: Color,
    val warning: Color,
    val warningContainer: Color
)

private val LightExtendedColors = NetcatExtendedColors(
    online = Color(0xFF00897B),
    onlineContainer = Color(0xFFD4F4EE),
    warning = Color(0xFFB26A00),
    warningContainer = Color(0xFFFFECCD)
)

private val DarkExtendedColors = NetcatExtendedColors(
    online = Color(0xFF38D9B5),
    onlineContainer = Color(0xFF0B3A32),
    warning = Color(0xFFFFB74D),
    warningContainer = Color(0xFF422C06)
)

val LocalNetcatExtendedColors = staticCompositionLocalOf { DarkExtendedColors }

val MonoTelemetryStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum"
)

val NetcatExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NetcatNgTheme(
    darkModePreference: DarkModePreference = DarkModePreference.SYSTEM,
    themeStyle: AppThemeStyle = AppThemeStyle.MIDNIGHT_BLACK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (darkModePreference) {
        DarkModePreference.SYSTEM -> systemDark
        DarkModePreference.DARK -> true
        DarkModePreference.LIGHT -> false
    }

    val colorScheme = when {
        themeStyle == AppThemeStyle.DYNAMIC_SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val ctx = LocalContext.current
            if (useDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        !useDark -> CobaltLightColorScheme
        themeStyle == AppThemeStyle.PURE_OLED -> PureOledMidnightColorScheme
        themeStyle == AppThemeStyle.DEEP_COBALT -> DeepCobaltDarkColorScheme
        else -> MidnightBlackColorScheme
    }

    val extended = if (useDark) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !useDark
            insetsController.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalNetcatExtendedColors provides extended) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = NetcatExpressiveTypography,
            content = content
        )
    }
}
