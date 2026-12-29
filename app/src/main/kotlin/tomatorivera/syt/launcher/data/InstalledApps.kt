package tomatorivera.syt.launcher.data

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
import java.text.Collator
import tomatorivera.syt.launcher.rules.Target

/** An app with a launcher icon; [activityName] is the activity that icon opens. */
data class InstalledApp(val packageName: String, val label: String, val activityName: String)

/** The apps the user can open from a launcher. Behind an interface so tests can supply their own list. */
fun interface InstalledApps {
    /** Reads from the system; call it off the main thread. */
    fun list(): List<InstalledApp>
}

class LauncherInstalledApps(private val context: Context) : InstalledApps {
    override fun list(): List<InstalledApp> =
        context.getSystemService(LauncherApps::class.java)
            .getActivityList(null, Process.myUserHandle())
            .map { InstalledApp(it.applicationInfo.packageName, it.label.toString(), it.componentName.className) }
            .distinctBy { it.packageName }
}

/** The apps a rule can target: [apps] without the [essentials], by label. */
fun selectableApps(apps: List<InstalledApp>, essentials: Set<Target>): List<InstalledApp> =
    apps
        .filter { Target.App(it.packageName) !in essentials }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })

/** The launcher's "all apps": [apps] without the launcher itself, in the alphabetical order of the phone's language. */
fun launcherApps(apps: List<InstalledApp>, ownPackage: String, collator: Collator = Collator.getInstance()): List<InstalledApp> =
    apps
        .filter { it.packageName != ownPackage }
        .sortedWith { first, second -> collator.compare(first.label, second.label) }
