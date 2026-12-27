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
 * WCAG 2.1 contrast-verified PlayStation Cobalt Blue & Midnight Black palettes (M3 Expressive).
 * Anchored directly to #003791 (Deep Cobalt), #00439C (Accent Cobalt), #0070D1 (Interactive Blue),
 * and #090A0F / #000000 (Midnight Black / Pure OLED).
 *
 * Notice `primaryContainer` is intentionally bold PlayStation Cobalt (#003791 / #00439C) with
 * pure white `onPrimaryContainer` (#FFFFFF, contrast >= 8.5:1) in BOTH Light and Dark modes so
 * CTAs, FABs, and active navigation pills never wash out to pale gray-blue.
 */
val CobaltLightColorScheme = lightColorScheme(
    primary = Color(0xFF003791),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF003791),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF00439C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E4FF),
    onSecondaryContainer = Color(0xFF001C4D),
    tertiary = Color(0xFF0070D1),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFCDE7FF),
    onTertiaryContainer = Color(0xFF001D38),
    background = Color(0xFFF5F8FE),
    onBackground = Color(0xFF0B1324),
    surface = Color(0xFFF5F8FE),
    onSurface = Color(0xFF0B1324),
    surfaceVariant = Color(0xFFDEE7F7),
    onSurfaceVariant = Color(0xFF3E4A63),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEDF3FC),
    surfaceContainer = Color(0xFFE5EEFA),
    surfaceContainerHigh = Color(0xFFDCE6F7),
    surfaceContainerHighest = Color(0xFFD1DFF4),
    outline = Color(0xFF6B7994),
    outlineVariant = Color(0xFFC1CEE6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

val MidnightBlackColorScheme = darkColorScheme(
    primary = Color(0xFF5CAEFF),
    onPrimary = Color(0xFF001B44),
    primaryContainer = Color(0xFF00439C),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF9FB8E0),
    onSecondary = Color(0xFF0C1A33),
    secondaryContainer = Color(0xFF13264A),
    onSecondaryContainer = Color(0xFFDCE8FF),
    tertiary = Color(0xFF2E9BFF),
    onTertiary = Color(0xFF001C3B),
    tertiaryContainer = Color(0xFF003791),
    onTertiaryContainer = Color(0xFFE8F2FF),
    background = Color(0xFF090A0F),
    onBackground = Color(0xFFF2F5FA),
    surface = Color(0xFF090A0F),
    onSurface = Color(0xFFF2F5FA),
    surfaceVariant = Color(0xFF192236),
    onSurfaceVariant = Color(0xFFA7B5CE),
    surfaceContainerLowest = Color(0xFF06070B),
    surfaceContainerLow = Color(0xFF0E121C),
    surfaceContainer = Color(0xFF131926),
    surfaceContainerHigh = Color(0xFF1A2234),
    surfaceContainerHighest = Color(0xFF222D45),
    outline = Color(0xFF7587A8),
    outlineVariant = Color(0xFF26334D),
    error = Color(0xFFFF6B81),
    onError = Color(0xFF4A0010),
    errorContainer = Color(0xFF6E0D22),
    onErrorContainer = Color(0xFFFFD9DE)
)

val PureOledMidnightColorScheme = MidnightBlackColorScheme.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF070A12),
    surfaceContainer = Color(0xFF0E1320),
    surfaceContainerHigh = Color(0xFF151D30),
    surfaceContainerHighest = Color(0xFF1D2842),
    outlineVariant = Color(0xFF222E47)
)

val DeepCobaltDarkColorScheme = darkColorScheme(
    primary = Color(0xFF72BAFF),
    onPrimary = Color(0xFF001A40),
    primaryContainer = Color(0xFF00439C),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFFA5BEE8),
    onSecondary = Color(0xFF0B1A36),
    secondaryContainer = Color(0xFF142D5E),
    onSecondaryContainer = Color(0xFFDCE8FF),
    tertiary = Color(0xFF42AEFF),
    onTertiary = Color(0xFF001B38),
    tertiaryContainer = Color(0xFF003791),
    onTertiaryContainer = Color(0xFFE5F0FF),
    background = Color(0xFF040C20),
    onBackground = Color(0xFFEEF4FF),
    surface = Color(0xFF040C20),
    onSurface = Color(0xFFEEF4FF),
    surfaceVariant = Color(0xFF12254F),
    onSurfaceVariant = Color(0xFFAFC2E3),
    surfaceContainerLowest = Color(0xFF020817),
    surfaceContainerLow = Color(0xFF07132E),
    surfaceContainer = Color(0xFF0C1C40),
    surfaceContainerHigh = Color(0xFF132652),
    surfaceContainerHighest = Color(0xFF1B3369),
    outline = Color(0xFF7D93BA),
    outlineVariant = Color(0xFF233B70),
    error = Color(0xFFFF6B81),
    onError = Color(0xFF4A0010),
    errorContainer = Color(0xFF6E0D22),
    onErrorContainer = Color(0xFFFFD9DE)
)

@Immutable
data class NetcatExtendedColors(
    val online: Color,
    val onlineContainer: Color,
    val offlineDot: Color,
    val warning: Color,
    val warningContainer: Color,
    // PlayStation Cobalt Brand & PS5 Atmosphere Header Tokens
    val brandBlue: Color,
    val onBrandBlue: Color,
    val brandGlow: Color,
    val topBarStart: Color,
    val topBarEnd: Color,
    val topBarAccentLine: Color,
    val onTopBar: Color,
    val onTopBarMuted: Color,
    val onTopBarOnline: Color,
    val topBarUsesLightIcons: Boolean,
    val navIndicator: Color,
    val onNavIndicator: Color
)

private val LightCobaltExtendedColors = NetcatExtendedColors(
    online = Color(0xFF00897B),
    onlineContainer = Color(0xFFD4F4EE),
    offlineDot = Color(0xFFD9822B),
    warning = Color(0xFFB26A00),
    warningContainer = Color(0xFFFFECCD),
    brandBlue = Color(0xFF003791),
    onBrandBlue = Color(0xFFFFFFFF),
    brandGlow = Color(0xFF0070D1),
    topBarStart = Color(0xFF003791),
    topBarEnd = Color(0xFF0047AB),
    topBarAccentLine = Color(0xFF0070D1),
    onTopBar = Color(0xFFFFFFFF),
    onTopBarMuted = Color(0xFFD4E4FF),
    onTopBarOnline = Color(0xFF6EF5D6),
    topBarUsesLightIcons = true,
    navIndicator = Color(0xFF003791),
    onNavIndicator = Color(0xFFFFFFFF)
)

private val MidnightDarkExtendedColors = NetcatExtendedColors(
    online = Color(0xFF38D9B5),
    onlineContainer = Color(0xFF0B3A32),
    offlineDot = Color(0xFFE8985E),
    warning = Color(0xFFFFB74D),
    warningContainer = Color(0xFF422C06),
    brandBlue = Color(0xFF00439C),
    onBrandBlue = Color(0xFFFFFFFF),
    brandGlow = Color(0xFF0070D1),
    topBarStart = Color(0xFF003791),
    topBarEnd = Color(0xFF090A0F),
    topBarAccentLine = Color(0xFF0070D1).copy(alpha = 0.45f),
    onTopBar = Color(0xFFFFFFFF),
    onTopBarMuted = Color(0xFFC2D8FF),
    onTopBarOnline = Color(0xFF5BF0CE),
    topBarUsesLightIcons = true,
    navIndicator = Color(0xFF00439C),
    onNavIndicator = Color(0xFFFFFFFF)
)

private val PureOledExtendedColors = MidnightDarkExtendedColors.copy(
    topBarEnd = Color(0xFF000000)
)

private val DeepCobaltExtendedColors = MidnightDarkExtendedColors.copy(
    topBarStart = Color(0xFF00439C),
    topBarEnd = Color(0xFF040C20)
)

val LocalNetcatExtendedColors = staticCompositionLocalOf { MidnightDarkExtendedColors }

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

    val isDynamic = themeStyle == AppThemeStyle.DYNAMIC_SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        isDynamic -> {
            val ctx = LocalContext.current
            if (useDark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        }
        !useDark -> CobaltLightColorScheme
        themeStyle == AppThemeStyle.PURE_OLED -> PureOledMidnightColorScheme
        themeStyle == AppThemeStyle.DEEP_COBALT -> DeepCobaltDarkColorScheme
        else -> MidnightBlackColorScheme
    }

    val extended = when {
        isDynamic -> {
            val base = if (useDark) MidnightDarkExtendedColors else LightCobaltExtendedColors
            base.copy(
                brandBlue = colorScheme.primary,
                onBrandBlue = colorScheme.onPrimary,
                brandGlow = colorScheme.tertiary,
                topBarStart = colorScheme.primaryContainer,
                topBarEnd = if (useDark) colorScheme.surface else colorScheme.primaryContainer,
                topBarAccentLine = colorScheme.primary.copy(alpha = 0.35f),
                onTopBar = colorScheme.onPrimaryContainer,
                onTopBarMuted = colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                onTopBarOnline = if (useDark) base.online else colorScheme.onPrimaryContainer,
                topBarUsesLightIcons = useDark,
                navIndicator = colorScheme.primaryContainer,
                onNavIndicator = colorScheme.onPrimaryContainer
            )
        }
        !useDark -> LightCobaltExtendedColors
        themeStyle == AppThemeStyle.PURE_OLED -> PureOledExtendedColors
        themeStyle == AppThemeStyle.DEEP_COBALT -> DeepCobaltExtendedColors
        else -> MidnightDarkExtendedColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            // Always use light (white) status bar icons over our Cobalt Blue / PS5 dark gradient header
            insetsController.isAppearanceLightStatusBars = !extended.topBarUsesLightIcons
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
