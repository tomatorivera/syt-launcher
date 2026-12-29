package tomatorivera.syt.launcher.data

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What the launcher draws behind its text. [veil] is how much the background is darkened, as a percentage. */
data class Wallpaper(val veil: Int)

/** The user's choice of background. It is cosmetic, so every change applies at once. */
class WallpaperStore(private val preferences: SharedPreferences) {
    private val _wallpaper = MutableStateFlow(Wallpaper(preferences.getInt(VEIL_KEY, DEFAULT_VEIL)))
    val wallpaper: StateFlow<Wallpaper> = _wallpaper.asStateFlow()

    fun setVeil(percent: Int) {
        val veil = percent.coerceIn(0, MAX_VEIL)
        preferences.edit().putInt(VEIL_KEY, veil).apply()
        _wallpaper.update { it.copy(veil = veil) }
    }

    companion object {
        const val MAX_VEIL = 90
        const val DEFAULT_VEIL = 50
        private const val VEIL_KEY = "veil"
    }
}
