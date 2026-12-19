package com.suhub.app.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.suhub.app.Tokens

/** The theme choices: dark, true black for AMOLED, light and wallpaper colour (system dynamic colour). */
object ThemeMode {
    const val DARK = "dark"
    const val BLACK = "black"
    const val LIGHT = "light"
    const val WALLPAPER = "wallpaper"
    val all = listOf(DARK, BLACK, LIGHT, WALLPAPER)

    fun label(mode: String): String = when (mode) {
        BLACK -> "True black"
        LIGHT -> "Light"
        WALLPAPER -> "Wallpaper colour"
        else -> "Dark"
    }
}

/**
 * Suhub's own identity: Ocean-Teal as the one accent and Coral as the warm second voice.
 * Deep teal-black surfaces, teal for the primary action and progress, coral for highlights
 * and the small moments (badges, the wordmark dot, selection accents).
 */
object SuhubColors {
    // Dark: deep ocean surfaces with the ocean-teal accent.
    val BgDark = Color(0xFF05141A)
    val SurfaceDark = Color(0xFF0A2027)
    val SurfaceHighDark = Color(0xFF12303A)
    val Accent = Color(0xFF14CFC0)
    val AccentDeep = Color(0xFF0B8F8A)
    val OnAccent = Color(0xFF00201E)
    val Coral = Color(0xFFFF6F61)
    val CoralDeep = Color(0xFFB94236)
    val OnCoral = Color(0xFF2B0906)
    val TextDark = Color(0xFFEAF7F6)
    val TextDimDark = Color(0xFF90B4B7)
    val OutlineDark = Color(0xFF1D404A)

    // Browser start page: dark teal, a touch lighter at the top.
    val StartTop = Color(0xFF0C2C34)
    val StartBottom = Color(0xFF05141A)

    // True black for AMOLED screens.
    val BgBlack = Color(0xFF000000)
    val SurfaceBlack = Color(0xFF061012)
    val SurfaceHighBlack = Color(0xFF0E1E22)
    val OutlineBlack = Color(0xFF183036)

    val BgLight = Color(0xFFEFF8F7)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceHighLight = Color(0xFFD8EFEC)
    val AccentLight = Color(0xFF0A8C85)
    val OnAccentLight = Color(0xFFFFFFFF)
    val TextLight = Color(0xFF07201F)
    val TextDimLight = Color(0xFF4A6668)
    val OutlineLight = Color(0xFFBFDBD8)
}

private val DarkScheme = darkColorScheme(
    primary = SuhubColors.Accent,
    onPrimary = SuhubColors.OnAccent,
    primaryContainer = Color(0xFF0C3A3C),
    onPrimaryContainer = Color(0xFF9BF3EC),
    secondary = SuhubColors.Accent,
    onSecondary = SuhubColors.OnAccent,
    secondaryContainer = Color(0xFF123A3D),
    onSecondaryContainer = Color(0xFFB6F5F2),
    tertiary = SuhubColors.Coral,
    onTertiary = SuhubColors.OnCoral,
    tertiaryContainer = Color(0xFF4A1E18),
    onTertiaryContainer = Color(0xFFFFDAD5),
    background = SuhubColors.BgDark,
    onBackground = SuhubColors.TextDark,
    surface = SuhubColors.SurfaceDark,
    onSurface = SuhubColors.TextDark,
    surfaceVariant = SuhubColors.SurfaceHighDark,
    onSurfaceVariant = SuhubColors.TextDimDark,
    outline = SuhubColors.OutlineDark,
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2A0A0A)
)

private val BlackScheme = darkColorScheme(
    primary = SuhubColors.Accent,
    onPrimary = SuhubColors.OnAccent,
    primaryContainer = Color(0xFF0E3333),
    onPrimaryContainer = Color(0xFF9BF3EC),
    secondary = SuhubColors.Accent,
    onSecondary = SuhubColors.OnAccent,
    secondaryContainer = Color(0xFF103234),
    onSecondaryContainer = Color(0xFFB6F5F2),
    tertiary = SuhubColors.Coral,
    onTertiary = SuhubColors.OnCoral,
    tertiaryContainer = Color(0xFF421A15),
    onTertiaryContainer = Color(0xFFFFDAD5),
    background = SuhubColors.BgBlack,
    onBackground = SuhubColors.TextDark,
    surface = SuhubColors.SurfaceBlack,
    onSurface = SuhubColors.TextDark,
    surfaceVariant = SuhubColors.SurfaceHighBlack,
    onSurfaceVariant = SuhubColors.TextDimDark,
    outline = SuhubColors.OutlineBlack,
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2A0A0A)
)

private val LightScheme = lightColorScheme(
    primary = SuhubColors.AccentLight,
    onPrimary = SuhubColors.OnAccentLight,
    primaryContainer = Color(0xFFC6F2EF),
    onPrimaryContainer = Color(0xFF00302E),
    secondary = SuhubColors.AccentLight,
    onSecondary = SuhubColors.OnAccentLight,
    secondaryContainer = Color(0xFFD3EFEE),
    onSecondaryContainer = Color(0xFF003735),
    tertiary = SuhubColors.CoralDeep,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDAD5),
    onTertiaryContainer = Color(0xFF3D0704),
    background = SuhubColors.BgLight,
    onBackground = SuhubColors.TextLight,
    surface = SuhubColors.SurfaceLight,
    onSurface = SuhubColors.TextLight,
    surfaceVariant = SuhubColors.SurfaceHighLight,
    onSurfaceVariant = SuhubColors.TextDimLight,
    outline = SuhubColors.OutlineLight,
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF)
)

/** Bigger, softer corners than the Material 3 default scale: every surface reads rounded. */
private val SuhubShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(Tokens.Radius12.dp),
    medium = RoundedCornerShape(Tokens.Radius20.dp),
    large = RoundedCornerShape(Tokens.Radius28.dp),
    extraLarge = RoundedCornerShape(Tokens.Radius28.dp),
    largeIncreased = RoundedCornerShape(Tokens.Radius28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(36.dp)
)

private fun isNight(context: Context): Boolean =
    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

/**
 * Dark is the app's identity; light, true black and wallpaper colour are settings.
 * The Material 3 Expressive theme supplies the springy motion scheme and expressive
 * shapes; when reduce motion is on (or the phone turns animations off) the calmer
 * standard motion scheme is used instead.
 */
@Composable
fun SuhubTheme(mode: String = ThemeMode.DARK, motion: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = when (mode) {
        ThemeMode.LIGHT -> LightScheme
        ThemeMode.BLACK -> BlackScheme
        ThemeMode.WALLPAPER -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (isNight(context)) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                DarkScheme
            }
        }
        else -> DarkScheme
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = if (motion) MotionScheme.expressive() else MotionScheme.standard(),
        shapes = SuhubShapes,
        typography = Typography()
    ) {
        // Suhub is English only: keep every screen, dialog and menu left-to-right on any phone language.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            content()
        }
    }
}
