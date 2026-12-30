package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.WallpaperStore
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** State of the wallpaper section of Settings. */
class WallpaperViewModel(private val store: WallpaperStore, private val log: DiagnosticLog) : ViewModel() {
    val wallpaper = store.wallpaper

    /** Whether the last image chosen couldn't be used. */
    var failed by mutableStateOf(false)
        private set

    fun showVeil(percent: Int) = store.showVeil(percent)

    fun saveVeil() = store.saveVeil()

    fun choose(image: Uri, screen: Size) {
        failed = false
        viewModelScope.launch { failed = !store.choose(image, screen) }
    }

    fun useSystemWallpaper() {
        failed = false
        viewModelScope.launch { store.useSystemWallpaper() }
    }

    fun onPickerFailed(error: ActivityNotFoundException) {
        log.error(LogComponent.Settings, "Could not open the photo picker", error)
        failed = true
    }
}
