package tomatorivera.syt.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process

data class InstalledApp(val packageName: String, val label: String)

/** The apps the user can open from a launcher. Behind an interface so tests can supply their own list. */
fun interface InstalledApps {
    /** Reads from the system; call it off the main thread. */
    fun list(): List<InstalledApp>
}

class LauncherInstalledApps(private val context: Context) : InstalledApps {
    override fun list(): List<InstalledApp> =
        context.getSystemService(LauncherApps::class.java)
            .getActivityList(null, Process.myUserHandle())
            .map { InstalledApp(it.applicationInfo.packageName, it.label.toString()) }
            .distinctBy { it.packageName }
}

/** The apps a rule can target: [apps] without syt itself (both the daily and the test build), by label. */
fun selectableApps(apps: List<InstalledApp>, ownPackage: String): List<InstalledApp> {
    val base = ownPackage.removeSuffix(TEST_BUILD_SUFFIX)
    return apps
        .filter { it.packageName != base && it.packageName != base + TEST_BUILD_SUFFIX }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
}

private const val TEST_BUILD_SUFFIX = ".dev"
