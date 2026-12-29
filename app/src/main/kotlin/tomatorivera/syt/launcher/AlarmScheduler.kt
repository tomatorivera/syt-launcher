package tomatorivera.syt.launcher

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.PendingChange
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.nextWakeUp

/** Why the alarm is being set again, for the log. */
enum class RescheduleReason(val text: String) {
    RulesChanged("the rules changed"),
    ManualBlockChanged("a manual block changed"),
    ReasonPromptsChanged("the reason prompts changed"),
    NotificationLevelsChanged("the notification levels changed"),
    ServiceConnected("the control service connected"),
    AlarmFired("the alarm fired"),
    Boot("the phone restarted"),
    PackageReplaced("syt was updated"),
    TimeChanged("the time changed"),
    TimezoneChanged("the time zone changed"),
    PendingChangesUpdated("the pending changes changed"),
    PendingChangesApplied("pending changes were applied"),
}

/** What the alarm is set from. */
data class ScheduledState(val restrictions: Restrictions, val pending: List<PendingChange>)

/**
 * Keeps a single exact alarm set for the next instant at which some rule starts or ends a slot, a manual block starts
 * or ends or a pending change is due ([nextWakeUp]), so the control service wakes up exactly then instead of polling.
 * [currentState] brings what is stored up to date with the instant it is given and reads it; the alarm is set from
 * that same instant, so what becomes due meanwhile is not lost: its alarm goes off at once.
 */
class AlarmScheduler(
    private val context: Context,
    private val clock: Clock,
    private val currentState: suspend (now: Instant) -> ScheduledState,
) {
    private val log get() = DiagnosticLog.current
    private val alarmManager: AlarmManager get() = context.getSystemService(AlarmManager::class.java)

    /** Whether Android lets the app set exact alarms. */
    val canScheduleExactAlarms: Boolean get() = alarmManager.canScheduleExactAlarms()

    /** When the control service will next reevaluate the app in the foreground, or null if it has no reason to. */
    fun nextReevaluation(
        restrictions: Restrictions,
        pending: List<PendingChange>,
        now: Instant = clock.instant(),
    ): LocalDateTime? = nextWakeUp(restrictions, pending, now, clock.zone)?.let(::local)

    private fun local(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, clock.zone)

    fun now(): Instant = clock.instant()

    private val reschedules = MutableStateFlow(0)

    /**
     * Emits when collected and each time the alarm is set again (the rules or the manual blocks changed, it fired, the
     * time changed): whoever shows what is blocked evaluates again then, without polling.
     */
    val reevaluations: Flow<Unit> = reschedules.map {}

    // Reading what is stored and setting the alarm happen together, so a slow call can't overwrite a newer alarm.
    private val lock = Mutex()

    /**
     * Sets the alarm for the next change in the stored rules, replacing the previous one, or cancels it if there is
     * none. If the rules can't be read it logs the failure and leaves the alarm as it was.
     */
    suspend fun reschedule(reason: RescheduleReason) {
        try {
            lock.withLock {
                val now = clock.instant()
                schedule(currentState(now), now, reason)
            }
        } catch (e: SQLiteException) {
            log.error(LogComponent.Database, "Could not read the rules to set the alarm because ${reason.text}", e)
        }
        reschedules.update { it + 1 }
    }

    private fun schedule(state: ScheduledState, now: Instant, reason: RescheduleReason) {
        // As an instant up to the alarm: a local time doesn't say which of the two passes of a repeated hour it is.
        val wakeUp = nextWakeUp(state.restrictions, state.pending, now, clock.zone)
        if (wakeUp == null) {
            alarmManager.cancel(pendingIntent())
            log.info(LogComponent.Alarms, "No alarm set because ${reason.text}: nothing starts or ends")
            return
        }
        val triggerAt = wakeUp.toEpochMilli()
        val next = local(wakeUp)
        if (alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent())
            log.info(LogComponent.Alarms, "Alarm set for $next because ${reason.text}")
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent())
            log.warn(LogComponent.Alarms, "Exact alarms are not allowed: inexact alarm set for $next because ${reason.text}")
        }
    }

    private fun pendingIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReevaluationReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
}
