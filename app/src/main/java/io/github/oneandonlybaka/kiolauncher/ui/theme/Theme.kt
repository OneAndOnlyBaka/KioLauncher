// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.oneandonlybaka.kiolauncher.data.ColorTheme

/** The colours of one scheme: accent, second accent, and the dark ground from top to bottom. */
private class Palette(val accent: Long, val second: Long, val top: Long, val bottom: Long, val surface: Long, val variant: Long, val muted: Long)

private fun palette(theme: ColorTheme) = when (theme) {
    ColorTheme.Ocean -> Palette(0xFF5AC8FA, 0xFFFFB340, 0xFF131A24, 0xFF0B0E13, 0xFF171C24, 0xFF232B37, 0xFFAAB4C3)
    ColorTheme.Amber -> Palette(0xFFFFB340, 0xFF5AC8FA, 0xFF1E1810, 0xFF100D09, 0xFF211B13, 0xFF33291C, 0xFFC7B8A0)
    ColorTheme.Forest -> Palette(0xFF5FD38D, 0xFFE6C15A, 0xFF111D17, 0xFF0A100D, 0xFF16211B, 0xFF22332A, 0xFFA9BDB1)
    ColorTheme.Rose -> Palette(0xFFFF7A9C, 0xFFFFC46B, 0xFF21141A, 0xFF110B0E, 0xFF24171D, 0xFF37232C, 0xFFC9AEB8)
    ColorTheme.Violet -> Palette(0xFFB79CFF, 0xFF6EE0D0, 0xFF19162A, 0xFF0D0B15, 0xFF1C192D, 0xFF2B2643, 0xFFB4AFCB)
    ColorTheme.Graphite -> Palette(0xFFD5DAE2, 0xFF9AA4B2, 0xFF191B1F, 0xFF0D0E10, 0xFF1C1E22, 0xFF2B2E34, 0xFFA9AEB6)
    // For displays that light each pixel by itself: black stays unlit.
    ColorTheme.Black -> Palette(0xFF5AC8FA, 0xFFFFB340, 0xFF000000, 0xFF000000, 0xFF0D0F12, 0xFF1B1F26, 0xFFA4ACB8)
}

/** `#RRGGBB` as a colour; null if it is not one. */
fun parseAccent(text: String): Color? {
    val hex = text.trim().removePrefix("#")
    if (hex.length != HEX_DIGITS) return null
    return hex.toLongOrNull(HEX)?.let { Color(0xFF000000 or it) }
}

/** An accent brighter than this gets dark writing on it. */
private const val LIGHT_ACCENT_LUMINANCE = 0.35f

/** `#RRGGBB` has this many hexadecimal digits. */
private const val HEX_DIGITS = 6
private const val HEX = 16

private fun scheme(theme: ColorTheme, accent: Color?): ColorScheme {
    val colors = palette(theme)
    val primary = accent ?: Color(colors.accent)
    return darkColorScheme(
        primary = primary,
        // Dark writing on a light accent, light writing on a dark one.
        onPrimary = if (primary.luminance() > LIGHT_ACCENT_LUMINANCE) Color(0xFF0B1117) else Color(0xFFF2F5F9),
        secondary = Color(colors.second),
        background = Color(colors.bottom),
        onBackground = Color(0xFFE8ECF2),
        surface = Color(colors.surface),
        onSurface = Color(0xFFE8ECF2),
        surfaceVariant = Color(colors.variant),
        onSurfaceVariant = Color(colors.muted),
        error = Color(0xFFFF6B6B),
    )
}

/** The ground behind the launcher's own pages. */
val LocalBackdrop = staticCompositionLocalOf { Brush.verticalGradient(listOf(Color(0xFF131A24), Color(0xFF0B0E13))) }

/**
 * The launcher is always dark: it runs on wall and desk displays, often at night. Which dark, and
 * which accent, is a setting; [accent] (`#RRGGBB`) replaces the accent of the scheme.
 */
@Composable
fun KioTheme(theme: ColorTheme = ColorTheme.Ocean, accent: String = "", content: @Composable () -> Unit) {
    val colors = palette(theme)
    CompositionLocalProvider(LocalBackdrop provides Brush.verticalGradient(listOf(Color(colors.top), Color(colors.bottom)))) {
        MaterialTheme(colorScheme = scheme(theme, parseAccent(accent)), content = content)
    }
}
