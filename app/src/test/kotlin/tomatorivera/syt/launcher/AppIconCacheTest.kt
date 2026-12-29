package tomatorivera.syt.launcher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.AppIconCache
import tomatorivera.syt.launcher.data.AppIconRequest

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class AppIconCacheTest {
    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private val read = mutableListOf<String>()

    // Each icon of these takes 400 bytes.
    private fun cache(maxBytes: Int = 1_000, onRead: () -> Unit = {}) = AppIconCache(maxBytes, Dispatchers.Unconfined) {
        read += it.packageName
        onRead()
        Bitmap.createBitmap(it.sizePx, it.sizePx, Bitmap.Config.ARGB_8888)
    }

    private fun request(packageName: String) = AppIconRequest(packageName, null, 10)

    @Test
    fun anIconIsReadOnce() = runBlocking {
        val cache = cache()

        cache.load(request("a"))
        cache.load(request("a"))

        assertEquals(listOf("a"), read)
    }

    @Test
    fun theLeastUsedIconsLeaveWhenTheyDoNotFit() = runBlocking {
        val cache = cache()

        listOf("a", "b", "c").forEach { cache.load(request(it)) }

        assertNull(cache.cached(request("a")))
        assertNotNull(cache.cached(request("c")))
    }

    @Test
    fun clearingForgetsTheIconsAndSaysSo() = runBlocking {
        val cache = cache()
        cache.load(request("a"))

        cache.clear()

        assertNull(cache.cached(request("a")))
        assertEquals(1, cache.version.value)
    }

    @Test
    fun anIconReadWhileTheAppsChangedIsNotKept() = runBlocking {
        lateinit var cache: AppIconCache
        cache = cache(onRead = { cache.clear() })

        assertNotNull(cache.load(request("a")))

        assertNull(cache.cached(request("a")))
    }

    @Test
    fun aChangedPackageClearsTheIconsOfTheApp() {
        val version = app.appIcons.version.value

        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_CHANGED, Uri.parse("package:com.instagram.android")))
        shadowOf(app.mainLooper).idle()

        assertEquals(version + 1, app.appIcons.version.value)
    }

    @Test
    fun theSystemsIconIsReadAtTheSizeAskedAndAMissingAppHasNone() = runBlocking {
        val activity = ComponentName("com.instagram.android", "com.instagram.android.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(activity)

        val icon = app.appIcons.load(AppIconRequest(activity.packageName, activity.className, 48))

        assertEquals(48, icon?.width)
        assertNull(app.appIcons.load(AppIconRequest("com.example.gone", null, 48)))
    }
}
