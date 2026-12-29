package tomatorivera.syt.launcher

import android.content.Context
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

/** Something the user has to attend to, shown on the home page and in Configuración until it is solved. */
enum class Notice { ControlServiceOff, NotificationAccessOff, BatteryOptimized, Crash }

/** The notices that apply right now, the most important first. */
fun pendingNotices(context: Context, log: DiagnosticLog, levels: Map<Target.App, NotificationLevel>): List<Notice> = buildList {
    if (SystemPermission.Accessibility.state(context) == PermissionState.Missing) add(Notice.ControlServiceOff)
    // The access only matters while the notifications of some app don't stay in the panel.
    if (levels.isNotEmpty() && SystemPermission.Notifications.state(context) == PermissionState.Missing) {
        add(Notice.NotificationAccessOff)
    }
    if (SystemPermission.Battery.state(context) == PermissionState.Missing) add(Notice.BatteryOptimized)
    if (log.hasUnseenCrash) add(Notice.Crash)
}
