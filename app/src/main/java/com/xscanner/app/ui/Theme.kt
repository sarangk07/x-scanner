package com.xscanner.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.xscanner.app.util.Signal

val Accent = Color(0xFF00E5A0)
val Warn = Color(0xFFFFC107)

private val colors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF00281C),
    secondary = Color(0xFF4FC3F7),
    onSecondary = Color(0xFF002233),
    background = Color(0xFF0B1220),
    onBackground = Color(0xFFE3E8F2),
    surface = Color(0xFF0B1220),
    onSurface = Color(0xFFE3E8F2),
    surfaceVariant = Color(0xFF1A2540),
    onSurfaceVariant = Color(0xFF9AA6BF),
    surfaceContainerLowest = Color(0xFF0B1220),
    surfaceContainerLow = Color(0xFF111A2E),
    surfaceContainer = Color(0xFF131D33),
    surfaceContainerHigh = Color(0xFF16213A),
    surfaceContainerHighest = Color(0xFF1A2540),
    outline = Color(0xFF3A4766),
    outlineVariant = Color(0xFF243150),
)

@Composable
fun XScannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, content = content)
}

/** Green = strong, red = weak. */
fun signalColor(rssi: Int): Color = when (Signal.bars(rssi)) {
    4 -> Color(0xFF00E5A0)
    3 -> Color(0xFF9BE15D)
    2 -> Color(0xFFFFC107)
    1 -> Color(0xFFFF7043)
    else -> Color(0xFFE53935)
}
