package com.suhub.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.suhub.app.Tokens

object SuhubColors {
    val BgDark = Color(0xFF07060A)
    val SurfaceDark = Color(0xFF111017)
    val SurfaceHighDark = Color(0xFF1C1A26)
    val Accent = Color(0xFFB69CFF)
    val OnAccent = Color(0xFF1A1030)
    val TextDark = Color(0xFFF2F0F7)
    val TextDimDark = Color(0xFFA9A4BB)
    val OutlineDark = Color(0xFF2E2A3C)

    val BgLight = Color(0xFFFAF8FF)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceHighLight = Color(0xFFF0ECFA)
    val AccentLight = Color(0xFF6C4FD8)
    val OnAccentLight = Color(0xFFFFFFFF)
    val TextLight = Color(0xFF1A1822)
    val TextDimLight = Color(0xFF5F5A70)
    val OutlineLight = Color(0xFFD8D3E8)
}

private val DarkScheme = darkColorScheme(
    primary = SuhubColors.Accent,
    onPrimary = SuhubColors.OnAccent,
    primaryContainer = Color(0xFF2A2142),
    onPrimaryContainer = SuhubColors.Accent,
    secondary = SuhubColors.Accent,
    onSecondary = SuhubColors.OnAccent,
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

private val LightScheme = lightColorScheme(
    primary = SuhubColors.AccentLight,
    onPrimary = SuhubColors.OnAccentLight,
    primaryContainer = Color(0xFFE6DEFF),
    onPrimaryContainer = Color(0xFF241263),
    secondary = SuhubColors.AccentLight,
    onSecondary = SuhubColors.OnAccentLight,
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
    small = RoundedCornerShape(Tokens.Radius12.dp),
    medium = RoundedCornerShape(Tokens.Radius20.dp),
    large = RoundedCornerShape(Tokens.Radius28.dp)
)

/** Dark is the app's identity; the light palette is a setting. */
@Composable
fun SuhubTheme(light: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (light) LightScheme else DarkScheme,
        shapes = SuhubShapes,
        typography = Typography(),
        content = content
    )
}
