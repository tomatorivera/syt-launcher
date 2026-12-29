package tomatorivera.syt.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/** The exact alarm of [AlarmScheduler]: a slot starts or ends, so the app in the foreground is evaluated again. */
class ReevaluationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.sytApplication
        DiagnosticLog.current.info(LogComponent.Alarms, "Alarm fired")
        app.controlService?.reevaluateForeground()
        app.dayUsageTracker.observe()
        goAsyncWork { app.alarmScheduler.reschedule(RescheduleReason.AlarmFired) }
    }
}
