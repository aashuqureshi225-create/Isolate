package io.github.isolate.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val IsolateColorScheme = darkColorScheme(
    primary = TextPrimary,
    onPrimary = PureBlack,
    secondary = TextSecondary,
    onSecondary = PureBlack,
    background = PureBlack,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassBase,
    onSurfaceVariant = TextSecondary,
    outline = GlassBorderStrong,
    outlineVariant = GlassBorderSubtle,
    error = DangerRed,
    onError = PureBlack
)

@Composable
fun IsolateTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = IsolateColorScheme,
        typography = IsolateTypography,
        content = content
    )
}
