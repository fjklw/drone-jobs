package io.github.fjklw.jobs.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** docs/style.css 의 색 변수와 같은 값 */
@Immutable
data class JobColors(
    val muted: Color, val line: Color,
    val on: Color, val onSoft: Color,
    val new: Color, val newSoft: Color,
    val sun: Color, val sat: Color, val dim: Color,
    val accentSoft: Color, val warn: Color,
)

private val LightX = JobColors(
    muted = Color(0xFF667085), line = Color(0xFFE4E7EC),
    on = Color(0xFFB54708), onSoft = Color(0xFFFEF0C7),
    new = Color(0xFF067647), newSoft = Color(0xFFDCFAE6),
    sun = Color(0xFFD92D20), sat = Color(0xFF1570EF), dim = Color(0xFFF0F2F5),
    accentSoft = Color(0xFFE8EFF6), warn = Color(0xFFB42318),
)
private val DarkX = JobColors(
    muted = Color(0xFF98A2B3), line = Color(0xFF2C323D),
    on = Color(0xFFFDB022), onSoft = Color(0xFF3A2A0C),
    new = Color(0xFF47CD89), newSoft = Color(0xFF0F2D1E),
    sun = Color(0xFFF97066), sat = Color(0xFF53B1FD), dim = Color(0xFF161A21),
    accentSoft = Color(0xFF1F2A37), warn = Color(0xFFF97066),
)

private val Light = lightColorScheme(
    primary = Color(0xFF1F4E78), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EFF6), onPrimaryContainer = Color(0xFF1F4E78),
    secondaryContainer = Color(0xFFE8EFF6), onSecondaryContainer = Color(0xFF1F4E78),
    background = Color(0xFFF6F7F9), onBackground = Color(0xFF1D2330),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1D2330),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF667085), outline = Color(0xFFD0D5DD), outlineVariant = Color(0xFFE4E7EC),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF8FB8E0), onPrimary = Color(0xFF12151B),
    primaryContainer = Color(0xFF1F2A37), onPrimaryContainer = Color(0xFF8FB8E0),
    secondaryContainer = Color(0xFF1F2A37), onSecondaryContainer = Color(0xFF8FB8E0),
    background = Color(0xFF12151B), onBackground = Color(0xFFE6E8EC),
    surface = Color(0xFF1B1F27), onSurface = Color(0xFFE6E8EC),
    surfaceContainer = Color(0xFF1B1F27), surfaceContainerLow = Color(0xFF1B1F27),
    onSurfaceVariant = Color(0xFF98A2B3), outline = Color(0xFF3A414D), outlineVariant = Color(0xFF2C323D),
)

val LocalJobColors = staticCompositionLocalOf { LightX }

@Composable
fun JobsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    androidx.compose.runtime.CompositionLocalProvider(LocalJobColors provides if (dark) DarkX else LightX) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}

object X {
    val c: JobColors @Composable get() = LocalJobColors.current
}
