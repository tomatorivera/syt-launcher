package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.util.Size
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import tomatorivera.syt.launcher.data.WallpaperStore

/** The launcher's background: the system's wallpaper or an image of the user's, and how dark it is. */
@Composable
fun WallpaperSection(viewModel: WallpaperViewModel) {
    val wallpaper by viewModel.wallpaper.collectAsState()
    Text(
        text = stringResource(R.string.settings_wallpaper),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 12.dp),
    )
    val context = LocalContext.current
    // The system's photo picker: the app gets the chosen image without any storage permission.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { image ->
        if (image != null) viewModel.choose(image, screenSize(context))
    }
    val usesOwnImage = wallpaper.image != null
    val current = if (usesOwnImage) R.string.settings_wallpaper_own else R.string.settings_wallpaper_system
    Text(stringResource(current))
    OutlinedButton(onClick = {
        try {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (e: ActivityNotFoundException) {
            viewModel.onPickerFailed(e)
        }
    }) { Text(stringResource(R.string.settings_wallpaper_choose)) }
    if (usesOwnImage) {
        OutlinedButton(onClick = viewModel::useSystemWallpaper) {
            Text(stringResource(R.string.settings_wallpaper_use_system))
        }
    }
    if (viewModel.failed) {
        Text(stringResource(R.string.settings_wallpaper_failed), color = MaterialTheme.colorScheme.error)
    }
    Text(stringResource(R.string.settings_wallpaper_veil, wallpaper.veil))
    val description = stringResource(R.string.settings_wallpaper_veil_description)
    Slider(
        value = wallpaper.veil.toFloat(),
        onValueChange = { viewModel.showVeil(it.roundToInt()) },
        onValueChangeFinished = viewModel::saveVeil,
        valueRange = 0f..WallpaperStore.MAX_VEIL.toFloat(),
        modifier = Modifier.semantics { contentDescription = description },
    )
}

private fun screenSize(context: Context): Size {
    val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    return Size(bounds.width(), bounds.height())
}
