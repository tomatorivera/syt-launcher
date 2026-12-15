package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/**
 * Sets the alarm again after what Android forgets or invalidates: a restart (alarms are lost), an update of syt
 * (they are too) and a change of time or time zone (the slots follow the local time). It does not guard against
 * tricks with the clock (docs/adr/0001): it only keeps the alarm aligned.
 */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reason = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> RescheduleReason.Boot
            Intent.ACTION_MY_PACKAGE_REPLACED -> RescheduleReason.PackageReplaced
            Intent.ACTION_TIME_CHANGED -> RescheduleReason.TimeChanged
            Intent.ACTION_TIMEZONE_CHANGED -> RescheduleReason.TimezoneChanged
            else -> {
                DiagnosticLog.current.error(LogComponent.Alarms, "Unexpected broadcast ${intent.action}")
                return
            }
        }
        val scheduler = context.sytApplication.alarmScheduler
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                scheduler.reschedule(reason)
            } catch (e: SQLiteException) {
                DiagnosticLog.current.error(LogComponent.Database, "Could not read the rules to set the alarm", e)
            } finally {
                pending.finish()
            }
        }
    }
}
