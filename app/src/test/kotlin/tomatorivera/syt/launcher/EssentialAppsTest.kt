package tomatorivera.syt.launcher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class EssentialAppsTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()

    private fun setHome(packageName: String) {
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { this.packageName = packageName; name = "Home" } }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        shadowOf(app.packageManager).addResolveInfoForIntent(intent, info)
    }

    private fun setSettings(packageName: String) {
        val info = ResolveInfo().apply { activityInfo = ActivityInfo().apply { this.packageName = packageName; name = "Settings" } }
        shadowOf(app.packageManager).addResolveInfoForIntent(Intent(android.provider.Settings.ACTION_SETTINGS), info)
    }

    private fun packages(): Set<String> = app.essentialApps.refresh().filterIsInstance<Target.App>().map { it.packageName }.toSet()

    @Test
    fun includesTheDefaultPhoneAndHomeAppsTheSettingsAndBothBuildsOfSyt() {
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.moto.phone")
        setHome("com.moto.launcher")
        setSettings("com.android.settings")
        assertEquals(
            setOf(
                "com.moto.phone", "com.moto.launcher", "com.android.settings",
                "tomatorivera.syt.launcher", "tomatorivera.syt.launcher.dev",
            ),
            packages(),
        )
    }

    @Test
    fun followsTheDefaultAppWhenItChangesAndIsRefreshed() {
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.moto.phone")
        assertEquals(true, "com.moto.phone" in packages())
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.other.phone")
        val after = packages()
        assertEquals(true, "com.other.phone" in after)
        assertEquals(false, "com.moto.phone" in after)
    }

    @Test
    fun withoutRefreshingItOnlyKnowsSyt() {
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer("com.moto.phone")
        assertEquals(
            setOf(Target.App("tomatorivera.syt.launcher"), Target.App("tomatorivera.syt.launcher.dev")),
            app.essentialApps.targets,
        )
    }
}
