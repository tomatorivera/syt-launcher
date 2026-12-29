package tomatorivera.syt.launcher.data

import android.content.ContentResolver
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.net.Uri
import android.util.AtomicFile
import android.util.Size
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/**
 * What the launcher draws behind its text. A null [image] means the system's wallpaper. [veil] is how much the
 * background is darkened, as a percentage.
 */
data class Wallpaper(val veil: Int, val image: Bitmap? = null)

/**
 * The user's choice of background. It is cosmetic, so every change applies at once. The image is a copy in [file],
 * decoded in the background and kept in memory, so showing the launcher never waits for it.
 */
class WallpaperStore(
    file: File,
    private val preferences: SharedPreferences,
    private val contentResolver: ContentResolver,
    private val log: DiagnosticLog,
) {
    private val copy = AtomicFile(file)

    // The store's own: a copy under way finishes even if whoever asked for it goes away.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One at a time, so the first read can't overwrite a later choice.
    private val changing = Mutex()

    private val _wallpaper = MutableStateFlow(Wallpaper(preferences.getInt(VEIL_KEY, DEFAULT_VEIL)))
    val wallpaper: StateFlow<Wallpaper> = _wallpaper.asStateFlow()

    init {
        scope.launch { changing.withLock { if (copy.baseFile.exists()) show(read()) } }
    }

    /** Darkens the background right away, without saving it: for while the user is still choosing. */
    fun showVeil(percent: Int) = _wallpaper.update { it.copy(veil = percent.coerceIn(0, MAX_VEIL)) }

    /** Keeps the veil shown now. */
    fun saveVeil() = preferences.edit { putInt(VEIL_KEY, _wallpaper.value.veil) }

    /**
     * Uses a copy of the image at [source], reduced to fill the screen held upright, whichever way [screen] is turned,
     * and no larger. Returns false, and keeps showing the background as it was, if it can't be read or saved.
     */
    suspend fun choose(source: Uri, screen: Size): Boolean = scope.async {
        changing.withLock {
            // The launcher is seen upright, even if the phone is on its side while choosing.
            val upright = Size(min(screen.width, screen.height), max(screen.width, screen.height))
            val image = reduced(source, upright)
            // What is shown is the saved copy, so it looks the same as after a restart.
            val stored = if (image != null && save(image)) read() else null
            if (stored != null) show(stored)
            stored != null
        }
    }.await()

    suspend fun useSystemWallpaper() = scope.async {
        changing.withLock {
            copy.delete()
            show(null)
        }
    }.await()

    private fun show(image: Bitmap?) = _wallpaper.update { it.copy(image = image) }

    private fun read(): Bitmap? =
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(copy.baseFile))
        } catch (e: IOException) {
            log.error(LogComponent.Launcher, "Could not read the wallpaper image", e)
            null
        }

    // ImageDecoder already turns the image as its orientation says, and gives its size as turned.
    private fun reduced(source: Uri, screen: Size): Bitmap? =
        try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, source)) { decoder, info, _ ->
                // It has to be in memory the app can read, to be saved.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // The copy has no transparency: what was see-through is black.
                decoder.setPostProcessor { canvas ->
                    canvas.drawColor(Color.BLACK, PorterDuff.Mode.DST_OVER)
                    PixelFormat.OPAQUE
                }
                val scale = min(
                    1f,
                    max(screen.width.toFloat() / info.size.width, screen.height.toFloat() / info.size.height),
                )
                val width = (info.size.width * scale).roundToInt().coerceAtLeast(1)
                val height = (info.size.height * scale).roundToInt().coerceAtLeast(1)
                decoder.setTargetSize(width, height)
                // What overflows the screen is never seen; without this a very wide image would still be huge.
                val left = max(0, (width - screen.width) / 2)
                val top = max(0, (height - screen.height) / 2)
                decoder.crop = Rect(left, top, left + min(width, screen.width), top + min(height, screen.height))
            }
        } catch (e: IOException) {
            log.error(LogComponent.Launcher, "Could not read the chosen image", e)
            null
        } catch (e: SecurityException) {
            log.error(LogComponent.Launcher, "Not allowed to read the chosen image", e)
            null
        }

    /** All or nothing: if it fails, the previous copy stays. */
    private fun save(image: Bitmap): Boolean =
        try {
            val output = copy.startWrite()
            val compressed = image.compress(Bitmap.CompressFormat.JPEG, QUALITY, output)
            if (compressed) {
                copy.finishWrite(output)
            } else {
                copy.failWrite(output)
                log.error(LogComponent.Launcher, "Could not encode the chosen image")
            }
            compressed
        } catch (e: IOException) {
            log.error(LogComponent.Launcher, "Could not save the chosen image", e)
            false
        }

    companion object {
        const val MAX_VEIL = 90
        const val DEFAULT_VEIL = 50
        private const val VEIL_KEY = "veil"
        private const val QUALITY = 90
    }
}
