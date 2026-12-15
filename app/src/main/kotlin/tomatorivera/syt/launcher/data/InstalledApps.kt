package tomatorivera.syt.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import tomatorivera.syt.launcher.rules.Target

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

/** The apps a rule can target: [apps] without the [essentials], by label. */
fun selectableApps(apps: List<InstalledApp>, essentials: Set<Target>): List<InstalledApp> =
    apps
        .filter { Target.App(it.packageName) !in essentials }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
