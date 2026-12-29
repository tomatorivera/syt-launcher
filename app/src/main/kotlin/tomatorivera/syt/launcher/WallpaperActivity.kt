package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Bundle
import android.text.format.DateFormat
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.LocalTime
import kotlin.math.roundToInt
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.Wallpaper
import tomatorivera.syt.launcher.data.WallpaperStore
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.clockFormatter
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

/** The launcher's background: the system's wallpaper or an image of the user's, and how dark it is. */
class WallpaperActivity : ComponentActivity() {
    private val viewModel: WallpaperViewModel by viewModels {
        viewModelFactory {
            initializer { WallpaperViewModel(sytApplication.wallpaperStore, DiagnosticLog.current) }
        }
    }

    // For the preview only.
    private val favoritesViewModel: FavoritesViewModel by viewModels {
        viewModelFactory {
            initializer { FavoritesViewModel(sytApplication.favoriteRepository, sytApplication.appListCache.apps) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent { SytTheme { WallpaperScreen(viewModel, favoritesViewModel, onBack = ::finish) } }
    }
}

@Composable
private fun WallpaperScreen(viewModel: WallpaperViewModel, favoritesViewModel: FavoritesViewModel, onBack: () -> Unit) {
    val wallpaper by viewModel.wallpaper.collectAsState()
    val favorites by favoritesViewModel.favorites.collectAsState()
    val context = LocalContext.current
    // The system's photo picker: the app gets the chosen image without any storage permission.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { image ->
        if (image != null) viewModel.choose(image, screenSize(context))
    }
    val usesOwnImage = wallpaper.image != null
    SytScreen(
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SytButton(
                    stringResource(R.string.settings_wallpaper_choose),
                    onClick = {
                        try {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } catch (e: ActivityNotFoundException) {
                            viewModel.onPickerFailed(e)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    icon = R.drawable.ic_image,
                )
                if (usesOwnImage) {
                    SytButton(
                        stringResource(R.string.settings_wallpaper_use_system),
                        viewModel::useSystemWallpaper,
                        Modifier.weight(1f),
                        icon = R.drawable.ic_smartphone,
                        kind = SytButtonKind.Outlined,
                    )
                }
            }
        },
    ) {
        BackBar(onBack)
        ScreenTitle(stringResource(R.string.settings_wallpaper), Modifier.padding(top = 12.dp, bottom = 20.dp))
        Preview(wallpaper, favorites, Modifier.align(Alignment.CenterHorizontally))
        val current = if (usesOwnImage) R.string.settings_wallpaper_own else R.string.settings_wallpaper_system
        Hint(stringResource(current), Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally))
        if (viewModel.failed) {
            Hint(stringResource(R.string.settings_wallpaper_failed), color = MaterialTheme.colorScheme.error)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SytIcon(R.drawable.ic_moon)
            Text(stringResource(R.string.settings_wallpaper_veil), Modifier.weight(1f), style = SytType.Body)
            Text(
                stringResource(R.string.settings_wallpaper_veil_percent, wallpaper.veil),
                color = SytColors.Secondary,
                style = SytType.Body,
            )
        }
        val description = stringResource(R.string.settings_wallpaper_veil_description)
        Slider(
            value = wallpaper.veil.toFloat(),
            onValueChange = { viewModel.showVeil(it.roundToInt()) },
            onValueChangeFinished = viewModel::saveVeil,
            valueRange = 0f..WallpaperStore.MAX_VEIL.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = SytColors.BlueFill,
                activeTrackColor = SytColors.BlueFill,
                inactiveTrackColor = SytColors.Track,
            ),
            modifier = Modifier.semantics { contentDescription = description },
        )
    }
}

/** A small picture of the home screen. It says nothing to accessibility services. */
@Composable
private fun Preview(wallpaper: Wallpaper, favorites: List<InstalledApp>, modifier: Modifier = Modifier) {
    val time = clockFormatter(DateFormat.is24HourFormat(LocalContext.current))
    val clock = LocalContext.current.sytApplication.clock
    Box(
        modifier.width(210.dp).height(400.dp).clip(RoundedCornerShape(20.dp))
            // The system's wallpaper can't be read without a permission: a plain color stands for it.
            .background(SytColors.Track)
            .clearAndSetSemantics {},
    ) {
        wallpaper.image?.let {
            Image(it.asImageBitmap(), contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = wallpaper.veil / PERCENT)))
        Column(
            Modifier.matchParentSize().padding(horizontal = 18.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(LocalTime.now(clock).format(time), style = SytType.Question.copy(fontSize = 30.sp))
            Column {
                favorites.take(PREVIEW_FAVORITES).forEach { Text(it.label, style = SytType.ItemTitle) }
            }
        }
    }
}

private const val PERCENT = 100f
private const val PREVIEW_FAVORITES = 5

private fun screenSize(context: Context): Size {
    val bounds = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
    return Size(bounds.width(), bounds.height())
}
