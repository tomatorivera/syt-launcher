package tomatorivera.syt.launcher

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import tomatorivera.syt.launcher.data.WallpaperStore

/** How dark the launcher's background is. */
@Composable
fun WallpaperSection(viewModel: WallpaperViewModel) {
    val wallpaper by viewModel.wallpaper.collectAsState()
    Text(
        text = stringResource(R.string.settings_wallpaper),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    Text(stringResource(R.string.settings_wallpaper_veil, wallpaper.veil))
    val description = stringResource(R.string.settings_wallpaper_veil_description)
    Slider(
        value = wallpaper.veil.toFloat(),
        onValueChange = { viewModel.setVeil(it.roundToInt()) },
        valueRange = 0f..WallpaperStore.MAX_VEIL.toFloat(),
        modifier = Modifier.semantics { contentDescription = description },
    )
}
