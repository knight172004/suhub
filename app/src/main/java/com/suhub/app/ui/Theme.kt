package com.suhub.app.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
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

object SuhubColors {
    // Dark: deep blue-black surfaces with a vivid teal accent.
    val BgDark = Color(0xFF05090B)
    val SurfaceDark = Color(0xFF0C1316)
    val SurfaceHighDark = Color(0xFF152126)
    val Accent = Color(0xFF2BE0DC)
    val AccentDeep = Color(0xFF14A8A6)
    val OnAccent = Color(0xFF00201F)
    val TextDark = Color(0xFFEAF6F6)
    val TextDimDark = Color(0xFF93AFB1)
    val OutlineDark = Color(0xFF22363A)

    // True black for AMOLED screens.
    val BgBlack = Color(0xFF000000)
    val SurfaceBlack = Color(0xFF080C0D)
    val SurfaceHighBlack = Color(0xFF12191B)
    val OutlineBlack = Color(0xFF1D2A2C)

    val BgLight = Color(0xFFF3FAFA)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceHighLight = Color(0xFFE3F1F1)
    val AccentLight = Color(0xFF0B8F8C)
    val OnAccentLight = Color(0xFFFFFFFF)
    val TextLight = Color(0xFF0B1819)
    val TextDimLight = Color(0xFF4C6466)
    val OutlineLight = Color(0xFFC7DBDB)
}

private val DarkScheme = darkColorScheme(
    primary = SuhubColors.Accent,
    onPrimary = SuhubColors.OnAccent,
    primaryContainer = Color(0xFF0E3B3B),
    onPrimaryContainer = Color(0xFF9BF2EE),
    secondary = SuhubColors.Accent,
    onSecondary = SuhubColors.OnAccent,
    secondaryContainer = Color(0xFF123A3D),
    onSecondaryContainer = Color(0xFFB6F5F2),
    tertiary = SuhubColors.AccentDeep,
    onTertiary = SuhubColors.OnAccent,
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
    onPrimaryContainer = Color(0xFF9BF2EE),
    secondary = SuhubColors.Accent,
    onSecondary = SuhubColors.OnAccent,
    secondaryContainer = Color(0xFF103234),
    onSecondaryContainer = Color(0xFFB6F5F2),
    tertiary = SuhubColors.AccentDeep,
    onTertiary = SuhubColors.OnAccent,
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
    tertiary = SuhubColors.AccentLight,
    onTertiary = SuhubColors.OnAccentLight,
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

private val SuhubShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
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
