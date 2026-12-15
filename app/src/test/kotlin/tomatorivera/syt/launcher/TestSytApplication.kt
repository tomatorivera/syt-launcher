package tomatorivera.syt.launcher

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.InstalledApps

/** The app with a fixed list of installed apps, which Robolectric can't provide. */
class TestSytApplication : SytApplication() {
    override val clock: Clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC)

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
