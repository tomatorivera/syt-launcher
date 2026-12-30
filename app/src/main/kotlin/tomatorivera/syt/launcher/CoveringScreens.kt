package tomatorivera.syt.launcher

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

// What the screens shown on top of another app or site (block and reason) do alike.

/** The visible name of [packageName], or the package itself when it can't be read. */
fun Activity.labelOf(packageName: String, component: LogComponent): String =
    try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        DiagnosticLog.current.error(component, "Could not read the name of $packageName", e)
        packageName
    }

/** Opens a new tab in Chrome, which leaves the site behind, and closes this screen. */
fun Activity.openNewTab(component: LogComponent) {
    try {
        startActivity(chromeNewTabIntent())
    } catch (e: ActivityNotFoundException) {
        DiagnosticLog.current.error(component, "Could not open a new tab in Chrome", e)
        return
    }
    finish()
}

/** Goes to the Android home and closes this screen. */
fun Activity.goHome() {
    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    finish()
}
