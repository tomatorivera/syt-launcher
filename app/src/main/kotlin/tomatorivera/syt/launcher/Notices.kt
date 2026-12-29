package tomatorivera.syt.launcher

import android.content.Context
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Target

/** Something the user has to attend to, shown on the home page and in Configuración until it is solved. */
enum class Notice { ControlServiceOff, NotificationAccessOff, BatteryOptimized, Crash }

/** The notices that apply right now, the most important first. */
fun pendingNotices(context: Context, log: DiagnosticLog, levels: Map<Target.App, NotificationLevel>): List<Notice> = buildList {
    if (!isControlServiceEnabled(context)) add(Notice.ControlServiceOff)
    if (isNotificationAccessMissing(context, levels)) add(Notice.NotificationAccessOff)
    if (!isIgnoringBatteryOptimizations(context)) add(Notice.BatteryOptimized)
    if (log.hasUnseenCrash) add(Notice.Crash)
}
