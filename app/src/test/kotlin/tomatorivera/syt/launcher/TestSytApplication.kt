package tomatorivera.syt.launcher

import android.view.accessibility.AccessibilityNodeInfo
import java.time.Instant
import java.util.TimeZone
import org.robolectric.shadows.ShadowAlarmManager
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.InstalledApps

/** The app with a fixed list of installed apps, which Robolectric can't provide, and a clock fixed at 2026-12-15 10:00 UTC. */
class TestSytApplication : SytApplication() {
    override val clock = MutableClock(Instant.parse("2026-12-15T10:00:00Z"))

    // Robolectric would fire an alarm by itself when the real time passes its trigger time, which depends on the day the
    // tests run. The tests fire alarms explicitly, at the time of the test clock.
    override fun onCreate() {
        ShadowAlarmManager.setAutoSchedule(false)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        super.onCreate()
    }

    // Robolectric's synthetic nodes are not sealed, so the platform's search by view id can't run on them.
    override val chromeAddressBar: ChromeAddressBar by lazy {
        object : ChromeAddressBar() {
            override fun findById(root: AccessibilityNodeInfo, id: String): List<AccessibilityNodeInfo> =
                (listOf(root) + descendants(root)).filter { it.viewIdResourceName == id }

            private fun descendants(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
                (0 until node.childCount).mapNotNull(node::getChild).flatMap { listOf(it) + descendants(it) }
        }
    }

    override val installedApps: InstalledApps = InstalledApps { FAKE_APPS }

    companion object {
        val FAKE_APPS = listOf(
            InstalledApp("com.twitter.android", "X"),
            InstalledApp("tomatorivera.syt.launcher", "syt"),
            InstalledApp("tomatorivera.syt.launcher.dev", "syt dev"),
            InstalledApp("com.instagram.android", "Instagram"),
            InstalledApp("com.android.chrome", "chrome"),
        )
    }
}
