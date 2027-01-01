package com.mmsalww.dev.betamusic.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat

fun parseHexColor(hex: String, fallback: Color = Color(0xFFEADDFF)): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return fallback
    return runCatching { Color(("FF$clean").toLong(16)) }.getOrDefault(fallback)
}

private fun onColorFor(bg: Color): Color =
    if (bg.luminance() > 0.179f) Color(0xFF141218) else Color.White

private fun buildMd3DarkScheme(p: AccentPalette, custom: Color?): ColorScheme {
    val prim = custom ?: p.primaryDark
    val onPrim = if (custom != null) onColorFor(prim) else p.onPrimaryDark
    val cont = if (custom != null) prim.copy(alpha = 0.22f) else p.primaryContainerDark
    val onCont = if (custom != null) prim else p.onPrimaryContainerDark
    return darkColorScheme(
        primary = prim,
        onPrimary = onPrim,
        primaryContainer = cont,
        onPrimaryContainer = onCont,
        secondary = prim,
        onSecondary = onPrim,
        secondaryContainer = p.surfaceContainerDark,
        onSecondaryContainer = p.onSurfaceDark,
        background = p.surfaceDark,
        onBackground = p.onSurfaceDark,
        surface = p.surfaceDark,
        onSurface = p.onSurfaceDark,
        surfaceVariant = p.surfaceLowDark,
        onSurfaceVariant = p.onSurfaceVariantDark,
        surfaceContainerLowest = p.surfaceDark,
        surfaceContainerLow = p.surfaceLowDark,
        surfaceContainer = p.surfaceContainerDark,
        surfaceContainerHigh = p.surfaceHighDark,
        surfaceContainerHighest = p.surfaceHighestDark,
        outline = p.outlineDark,
        outlineVariant = p.outlineVariantDark,
        error = StatusErrorDark,
    )
}

private fun buildMd3LightScheme(p: AccentPalette, custom: Color?): ColorScheme {
    val prim = custom ?: p.primaryLight
    val onPrim = if (custom != null) onColorFor(prim) else Color.White
    val cont = if (custom != null) prim.copy(alpha = 0.16f) else p.primaryContainerLight
    val onCont = if (custom != null) {
        if (prim.luminance() > 0.45f) Color(0xFF1D1B20) else prim
    } else {
        p.onPrimaryContainerLight
    }
    return lightColorScheme(
        primary = prim,
        onPrimary = onPrim,
        primaryContainer = cont,
        onPrimaryContainer = onCont,
        secondary = prim,
        onSecondary = onPrim,
        secondaryContainer = p.surfaceContainerLight,
        onSecondaryContainer = p.onSurfaceLight,
        background = p.surfaceLight,
        onBackground = p.onSurfaceLight,
        surface = p.surfaceLight,
        onSurface = p.onSurfaceLight,
        surfaceVariant = p.surfaceLowLight,
        onSurfaceVariant = p.onSurfaceVariantLight,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = p.surfaceLowLight,
        surfaceContainer = p.surfaceContainerLight,
        surfaceContainerHigh = p.surfaceHighLight,
        surfaceContainerHighest = p.surfaceHighLight,
        outline = Color(0xFF79747E),
        outlineVariant = p.outlineVariantLight,
    )
}

private fun buildGruvboxScheme(accent: GruvboxAccent, custom: Color?): ColorScheme {
    val prim = custom ?: accent.color
    val onPrim = if (custom != null) onColorFor(prim) else Color(0xFF1D2021)
    return darkColorScheme(
        primary = prim,
        onPrimary = onPrim,
        primaryContainer = Color(0xFF3C3836),
        onPrimaryContainer = Color(0xFFEBDBB2),
        secondary = prim,
        onSecondary = onPrim,
        secondaryContainer = Color(0xFF282828),
        onSecondaryContainer = Color(0xFFEBDBB2),
        background = Color(0xFF1D2021),
        onBackground = Color(0xFFEBDBB2),
        surface = Color(0xFF1D2021),
        onSurface = Color(0xFFEBDBB2),
        surfaceVariant = Color(0xFF282828),
        onSurfaceVariant = Color(0xFFA89984),
        surfaceContainerLowest = Color(0xFF1D2021),
        surfaceContainerLow = Color(0xFF242424),
        surfaceContainer = Color(0xFF282828),
        surfaceContainerHigh = Color(0xFF32302F),
        surfaceContainerHighest = Color(0xFF3C3836),
        outline = Color(0xFF665C54),
        outlineVariant = Color(0xFF3C3836),
        error = Color(0xFFFB4934),
    )
}

private fun buildAmoledScheme(accent: AccentPalette, custom: Color?): ColorScheme {
    val prim = custom ?: accent.primaryDark
    val onPrim = if (custom != null) onColorFor(prim) else Color(0xFF000000)
    return darkColorScheme(
        primary = prim,
        onPrimary = onPrim,
        primaryContainer = Color(0xFF1C1C22),
        onPrimaryContainer = prim,
        secondary = prim,
        onSecondary = onPrim,
        secondaryContainer = Color(0xFF141418),
        onSecondaryContainer = Color(0xFFF0F0F2),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF0F0F2),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFF0F0F2),
        surfaceVariant = Color(0xFF0D0D10),
        onSurfaceVariant = Color(0xFFA0A0AA),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0A0A0D),
        surfaceContainer = Color(0xFF121216),
        surfaceContainerHigh = Color(0xFF19191E),
        surfaceContainerHighest = Color(0xFF222228),
        outline = Color(0xFF44444D),
        outlineVariant = Color(0xFF24242B),
        error = StatusErrorDark,
    )
}

private fun buildUnifiedDarkScheme(accent: AccentPalette, custom: Color?): ColorScheme {
    val prim = custom ?: accent.primaryDark
    val onPrim = if (custom != null) onColorFor(prim) else Color(0xFF181320)
    return darkColorScheme(
        primary = prim,
        onPrimary = onPrim,
        primaryContainer = Color(0xFF141416),
        onPrimaryContainer = prim,
        secondary = prim,
        onSecondary = onPrim,
        secondaryContainer = prim.copy(alpha = 0.14f),
        onSecondaryContainer = Color(0xFFF2F0F5),
        background = Color(0xFF000000),
        onBackground = Color(0xFFF2F0F5),
        surface = Color(0xFF000000),
        onSurface = Color(0xFFF2F0F5),
        surfaceVariant = Color(0xFF141416),
        onSurfaceVariant = Color(0xFFA6A1AD),
        surfaceContainerLowest = Color(0xFF000000),
        surfaceContainerLow = Color(0xFF0B0B0B),
        surfaceContainer = Color(0xFF141416),
        surfaceContainerHigh = Color(0xFF1A1A1E),
        surfaceContainerHighest = Color(0xFF222227),
        outline = Color(0x28FFFFFF),
        outlineVariant = Color(0x14FFFFFF),
        error = Color(0xFFFFB4AB),
    )
}

@Composable
fun BetterMusicTheme(
    style: AppThemeStyle = AppThemeStyle.AMOLED,
    palette: AccentPalette = AccentPalette.LAVENDER,
    gruvboxAccent: GruvboxAccent = GruvboxAccent.YELLOW,
    customAccent: Color? = null,
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    // Unified black-gray theme matching PC client, with customizable accent colors
    val colorScheme = buildUnifiedDarkScheme(palette, customAccent)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowInsetsControllerCompat(window, view)
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
