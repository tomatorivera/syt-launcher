package tomatorivera.syt.launcher

import androidx.lifecycle.ViewModel
import tomatorivera.syt.launcher.data.WallpaperStore

/** State of the wallpaper section of Settings. */
class WallpaperViewModel(private val store: WallpaperStore) : ViewModel() {
    val wallpaper = store.wallpaper

    fun setVeil(percent: Int) = store.setVeil(percent)
}
