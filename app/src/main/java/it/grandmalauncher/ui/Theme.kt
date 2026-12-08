// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 GrandmaLauncher contributors
package it.grandmalauncher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import it.grandmalauncher.data.ThemeMode

/** Colori pensati per la leggibilità: contrasto alto, niente grigi chiari su bianco. */
data class LauncherColors(
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val secondaryText: Color,
    val accent: Color,
    val onAccent: Color,
    val border: Color,
    val borderWidth: Dp,
    val dot: Color,
    val danger: Color,
    val onDanger: Color,
    val isDark: Boolean,
)

val LightColors = LauncherColors(
    background = Color(0xFFF4F1EA),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF151515),
    secondaryText = Color(0xFF3D3D3D),
    accent = Color(0xFF1F4E79),
    onAccent = Color.White,
    border = Color(0xFFBDB6A6),
    borderWidth = 1.5.dp,
    dot = Color(0xFF14A03C),
    danger = Color(0xFFC62828),
    onDanger = Color.White,
    isDark = false,
)

val DarkColors = LauncherColors(
    background = Color(0xFF111111),
    surface = Color(0xFF262626),
    onSurface = Color(0xFFF5F5F5),
    secondaryText = Color(0xFFD0D0D0),
    accent = Color(0xFF3B7FC4),
    onAccent = Color.White,
    border = Color(0xFF4A4A4A),
    borderWidth = 1.5.dp,
    dot = Color(0xFF3DDC68),
    danger = Color(0xFFE53935),
    onDanger = Color.White,
    isDark = true,
)

val ContrastColors = LauncherColors(
    background = Color.Black,
    surface = Color.Black,
    onSurface = Color(0xFFFFEB3B),
    secondaryText = Color.White,
    accent = Color(0xFFFFEB3B),
    onAccent = Color.Black,
    border = Color(0xFFFFEB3B),
    borderWidth = 3.dp,
    dot = Color(0xFF00FF66),
    danger = Color(0xFFD50000),
    onDanger = Color.White,
    isDark = true,
)

fun colorsFor(mode: ThemeMode) = when (mode) {
    ThemeMode.LIGHT -> LightColors
    ThemeMode.DARK -> DarkColors
    ThemeMode.CONTRAST -> ContrastColors
}

val LocalLauncherColors = staticCompositionLocalOf { LightColors }
val LocalTextScale = staticCompositionLocalOf { 1f }

/** Dimensione del testo moltiplicata per la scelta "Normale / Grande / Molto grande". */
@Composable
fun ts(base: Float): TextUnit = (base * LocalTextScale.current).sp

@Composable
fun GrandmaTheme(mode: ThemeMode, textScale: Float, content: @Composable () -> Unit) {
    val c = colorsFor(mode)
    val scheme = if (c.isDark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent,
            background = c.background, onBackground = c.onSurface,
            surface = c.surface, onSurface = c.onSurface,
            surfaceContainerHigh = c.surface, surfaceContainer = c.surface, surfaceContainerHighest = c.surface,
            onSurfaceVariant = c.secondaryText, outline = c.border, outlineVariant = c.border,
            error = c.danger, onError = c.onDanger,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent,
            background = c.background, onBackground = c.onSurface,
            surface = c.surface, onSurface = c.onSurface,
            surfaceContainerHigh = c.surface, surfaceContainer = c.surface, surfaceContainerHighest = Color(0xFFE6E1D6),
            onSurfaceVariant = c.secondaryText, outline = c.border, outlineVariant = c.border,
            error = c.danger, onError = c.onDanger,
        )
    }
    CompositionLocalProvider(LocalLauncherColors provides c, LocalTextScale provides textScale) {
        MaterialTheme(colorScheme = scheme, typography = ProportionalTypography, content = content)
    }
}

/** Interlinea proporzionale al carattere: con testo grande le righe non si sovrappongono. */
private val ProportionalTypography: Typography = Typography().run {
    fun TextStyle.fix() = copy(lineHeight = 1.22.em)
    copy(
        displayLarge = displayLarge.fix(), displayMedium = displayMedium.fix(), displaySmall = displaySmall.fix(),
        headlineLarge = headlineLarge.fix(), headlineMedium = headlineMedium.fix(), headlineSmall = headlineSmall.fix(),
        titleLarge = titleLarge.fix(), titleMedium = titleMedium.fix(), titleSmall = titleSmall.fix(),
        bodyLarge = bodyLarge.fix(), bodyMedium = bodyMedium.fix(), bodySmall = bodySmall.fix(),
        labelLarge = labelLarge.fix(), labelMedium = labelMedium.fix(), labelSmall = labelSmall.fix(),
    )
}

/** Come [ts] ma con un tetto: per l'intestazione, che non deve occupare mezzo schermo. */
@Composable
fun tsCapped(base: Float, maxScale: Float = 1.15f): TextUnit = (base * LocalTextScale.current.coerceAtMost(maxScale)).sp
