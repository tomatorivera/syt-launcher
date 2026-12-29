package tomatorivera.syt.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import tomatorivera.syt.launcher.ui.SytColors

private val COLORS = darkColorScheme(
    primary = SytColors.Blue,
    onPrimary = SytColors.Background,
    secondaryContainer = SytColors.Outline,
    onSecondaryContainer = SytColors.Text,
    background = SytColors.Background,
    onBackground = SytColors.Text,
    surface = SytColors.Background,
    onSurface = SytColors.Text,
    onSurfaceVariant = SytColors.Secondary,
    surfaceContainerLowest = SytColors.Background,
    surfaceContainerLow = SytColors.Surface,
    surfaceContainer = SytColors.Surface,
    surfaceContainerHigh = SytColors.Surface,
    surfaceContainerHighest = SytColors.Surface,
    outline = SytColors.Outline,
    outlineVariant = SytColors.Track,
)

@Composable
fun SytTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = COLORS, content = content)
}
