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

/** The exact alarm of [AlarmScheduler]: a slot starts or ends, so the app in the foreground is evaluated again. */
class ReevaluationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.sytApplication
        DiagnosticLog.current.info(LogComponent.Alarms, "Alarm fired")
        app.controlService?.reevaluateForeground()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                app.alarmScheduler.reschedule(RescheduleReason.AlarmFired)
            } catch (e: SQLiteException) {
                DiagnosticLog.current.error(LogComponent.Database, "Could not read the rules to set the next alarm", e)
            } finally {
                pending.finish()
            }
        }
    }
}
