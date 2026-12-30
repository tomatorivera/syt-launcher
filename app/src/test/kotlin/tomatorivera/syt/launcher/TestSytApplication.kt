package tomatorivera.syt.launcher

import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import java.time.Duration
import java.time.Instant
import java.util.TimeZone
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.robolectric.shadows.ShadowAlarmManager
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.InstalledApps

/** The app with a fixed list of installed apps, which Robolectric can't provide, and a clock fixed at 2026-12-15 10:00 UTC. */
class TestSytApplication : SytApplication() {
    override val clock = MutableClock(Instant.parse("2026-12-15T10:00:00Z"))

    // The wait of the daily build, whichever variant is under test.
    override val changeDelay: Duration = Duration.ofHours(24)

    // Robolectric would fire an alarm by itself when the real time passes its trigger time, which depends on the day the
    // tests run. The tests fire alarms explicitly, at the time of the test clock.
    override fun onCreate() {
        ShadowAlarmManager.setAutoSchedule(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        super.onCreate()
        // The times the tests expect are written in 24 hours; the ones of the 12 hour format set it themselves.
        Settings.System.putString(contentResolver, Settings.System.TIME_12_24, "24")
        // The tests open Settings to look at it; the ones of the wizard forget this first.
        permissionWizardStore.markOffered()
    }

    // Robolectric's synthetic nodes are not sealed, so the platform's search by view id can't run on them.
    override val chromeNodeSearch: (AccessibilityNodeInfo, String) -> List<AccessibilityNodeInfo> = { root, id ->
        (listOf(root) + descendants(root)).filter { it.viewIdResourceName == id }
    }

    private fun descendants(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
        (0 until node.childCount).mapNotNull(node::getChild).flatMap { listOf(it) + descendants(it) }

    // In place, so what a broadcast changes is stored when it returns.
    override val dayUsageDispatcher: CoroutineDispatcher = Dispatchers.Unconfined

    /** What is installed; the tests of the launcher change it, and announce it with the package broadcast. */
    @Volatile
    var apps: List<InstalledApp> = FAKE_APPS

    override val installedApps: InstalledApps = InstalledApps { apps }

    companion object {
        val FAKE_APPS = listOf(
            InstalledApp("com.twitter.android", "X", "com.twitter.android.Main"),
            InstalledApp("tomatorivera.syt.launcher", "syt", "tomatorivera.syt.launcher.Main"),
            InstalledApp("tomatorivera.syt.launcher.dev", "syt dev", "tomatorivera.syt.launcher.dev.Main"),
            InstalledApp("com.instagram.android", "Instagram", "com.instagram.android.Main"),
            InstalledApp("com.android.chrome", "chrome", "com.android.chrome.Main"),
        )
    }
}
