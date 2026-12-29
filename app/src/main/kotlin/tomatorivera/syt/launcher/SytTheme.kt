package tomatorivera.syt.launcher

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import tomatorivera.syt.launcher.ui.SytColors

// Every role is given: what is left out keeps Material's violet and pink, as in the time picker.
private val COLORS = darkColorScheme(
    primary = SytColors.Blue,
    onPrimary = SytColors.Background,
    primaryContainer = SytColors.BlueSurface,
    onPrimaryContainer = SytColors.Text,
    inversePrimary = SytColors.BlueFill,
    secondary = SytColors.Secondary,
    onSecondary = SytColors.Background,
    secondaryContainer = SytColors.Outline,
    onSecondaryContainer = SytColors.Text,
    tertiary = SytColors.Blue,
    onTertiary = SytColors.Background,
    tertiaryContainer = SytColors.BlueSurface,
    onTertiaryContainer = SytColors.Text,
    background = SytColors.Background,
    onBackground = SytColors.Text,
    surface = SytColors.Background,
    onSurface = SytColors.Text,
    surfaceVariant = SytColors.Track,
    onSurfaceVariant = SytColors.Secondary,
    surfaceTint = SytColors.Blue,
    inverseSurface = SytColors.Text,
    inverseOnSurface = SytColors.Background,
    error = SytColors.Error,
    onError = SytColors.Background,
    errorContainer = SytColors.ErrorSurface,
    onErrorContainer = SytColors.OnErrorSurface,
    outline = SytColors.Outline,
    outlineVariant = SytColors.Track,
    scrim = SytColors.Background,
    surfaceBright = SytColors.Outline,
    surfaceDim = SytColors.Background,
    surfaceContainerLowest = SytColors.Background,
    surfaceContainerLow = SytColors.Surface,
    surfaceContainer = SytColors.Surface,
    surfaceContainerHigh = SytColors.Surface,
    surfaceContainerHighest = SytColors.Surface,
    primaryFixed = SytColors.BlueSurface,
    primaryFixedDim = SytColors.BlueSurface,
    onPrimaryFixed = SytColors.Text,
    onPrimaryFixedVariant = SytColors.Secondary,
    secondaryFixed = SytColors.Outline,
    secondaryFixedDim = SytColors.Outline,
    onSecondaryFixed = SytColors.Text,
    onSecondaryFixedVariant = SytColors.Secondary,
    tertiaryFixed = SytColors.BlueSurface,
    tertiaryFixedDim = SytColors.BlueSurface,
    onTertiaryFixed = SytColors.Text,
    onTertiaryFixedVariant = SytColors.Secondary,
)

@Composable
fun SytTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = COLORS, content = content)
}
