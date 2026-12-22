package dev.duse.live.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 웹(web/src/styles.css)과 같은 색 */
object DuseColors {
    val background = Color(0xFF141517)
    val surface = Color(0xFF1F2023)
    val border = Color(0xFF33353A)
    val text = Color(0xFFF1F2F4)
    val muted = Color(0xFF9A9CA3)
    val accent = Color(0xFF00D68F)
    val onAccent = Color(0xFF0B1A14)
    val danger = Color(0xFFFF6B6B)
    val live = Color(0xFFE5243B)
    val warning = Color(0xFFFFA94D)
    val donation = Color(0xFFFFC83D)
}

private val scheme = darkColorScheme(
    primary = DuseColors.accent,
    onPrimary = DuseColors.onAccent,
    secondary = DuseColors.accent,
    onSecondary = DuseColors.onAccent,
    secondaryContainer = Color(0xFF123B2C),
    onSecondaryContainer = DuseColors.accent,
    background = DuseColors.background,
    onBackground = DuseColors.text,
    surface = DuseColors.background,
    onSurface = DuseColors.text,
    onSurfaceVariant = DuseColors.muted,
    surfaceVariant = DuseColors.surface,
    surfaceContainerLowest = DuseColors.background,
    surfaceContainerLow = DuseColors.surface,
    surfaceContainer = DuseColors.surface,
    surfaceContainerHigh = DuseColors.surface,
    surfaceContainerHighest = Color(0xFF2A2C30),
    outline = Color(0xFF5A5D64),
    outlineVariant = DuseColors.border,
    error = DuseColors.danger,
    onError = Color(0xFF2B0A0A),
)

/** 다크만 쓴다 */
@Composable
fun DuseTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
