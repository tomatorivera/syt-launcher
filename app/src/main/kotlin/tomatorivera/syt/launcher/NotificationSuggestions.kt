package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import tomatorivera.syt.launcher.rules.Target

/**
 * The apps the initial choice comes with marked as notifying: the essential ones that have an icon (calls, messages and
 * Android's Settings; not the launcher) and that of the clock, if there is one. Call it off the main thread.
 */
fun Context.suggestedNotifyingApps(essentialApps: EssentialApps): Set<Target.App> {
    val clock = packageManager
        .resolveActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS), PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName
    return (essentialApps.phoneAndMessages() + listOfNotNull(essentialApps.androidSettings(), clock)).map { Target.App(it) }.toSet()
}
