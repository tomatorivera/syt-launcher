package tomatorivera.syt.launcher.data

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** The icon of an app, square and [sizePx] wide. [activityName] is the launcher activity, if the app has one. */
data class AppIconRequest(val packageName: String, val activityName: String?, val sizePx: Int)

/**
 * The icons of the apps in memory, at most [maxBytes] of them, read with [read] on [dispatcher]. [clear] it when the
 * apps change; [version] then changes so whoever shows an icon asks again.
 */
class AppIconCache(
    maxBytes: Int,
    private val dispatcher: CoroutineDispatcher,
    private val read: (AppIconRequest) -> Bitmap?,
) {
    private val icons = object : LruCache<AppIconRequest, Bitmap>(maxBytes) {
        override fun sizeOf(key: AppIconRequest, value: Bitmap) = value.allocationByteCount
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** The icon if it is already in memory. */
    fun cached(request: AppIconRequest): Bitmap? = synchronized(icons) { icons.get(request) }

    /** Null if it can't be read. */
    suspend fun load(request: AppIconRequest): Bitmap? = cached(request) ?: withContext(dispatcher) {
        val before = version.value
        val icon = read(request)
        // Not kept if the apps changed while it was being read.
        if (icon != null) synchronized(icons) { if (version.value == before) icons.put(request, icon) }
        icon
    }

    fun clear() {
        synchronized(icons) {
            _version.value++
            icons.evictAll()
        }
    }
}

/** Reads an icon from the system; call it off the main thread. */
fun PackageManager.readAppIcon(request: AppIconRequest): Bitmap? {
    val drawable = try {
        request.activityName?.let { getActivityIcon(ComponentName(request.packageName, it)) }
            ?: getApplicationIcon(request.packageName)
    } catch (e: PackageManager.NameNotFoundException) {
        // Expected: an app with filtered notifications may have been uninstalled.
        DiagnosticLog.current.debug(LogComponent.Launcher, "No icon for ${request.packageName}", e)
        return null
    }
    return drawable.toSquare(request.sizePx)
}

/** An adaptive icon fills the square, as its layers allow; any other is drawn centered, leaving a margin. */
private fun Drawable.toSquare(sizePx: Int): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = Canvas(bitmap)
    if (this is AdaptiveIconDrawable) {
        // The layers are 108 units wide of which the middle 72 are seen.
        val outside = sizePx / 4
        listOfNotNull(background, foreground).forEach {
            it.setBounds(-outside, -outside, sizePx + outside, sizePx + outside)
            it.draw(canvas)
        }
    } else {
        val margin = sizePx * 3 / 20
        setBounds(margin, margin, sizePx - margin, sizePx - margin)
        draw(canvas)
    }
    return bitmap
}
