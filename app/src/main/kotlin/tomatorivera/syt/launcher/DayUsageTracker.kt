package tomatorivera.syt.launcher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import java.time.Clock
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.DayUsageStore
import tomatorivera.syt.launcher.rules.DayUsage
import tomatorivera.syt.launcher.rules.Moment
import tomatorivera.syt.launcher.rules.UsageCount

/**
 * Counts the day's usage while the process lives, from the screen and unlock broadcasts. It never wakes up by itself:
 * [observe] and [observeAtMostOncePerMinute] are called on what already happens, to keep the stored totals close to the present.
 * [worker] must run one task at a time, in order, off the main thread: everything that reads or writes happens there.
 */
class DayUsageTracker(
    private val context: Context,
    private val clock: Clock,
    private val worker: CoroutineDispatcher,
) {
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val store = DayUsageStore(context)

    // Only the worker touches this.
    private var count: UsageCount? = null

    private val _usage = MutableStateFlow<DayUsage?>(null)

    /** The totals as of the last signal; null until the stored ones are read. */
    val usage: StateFlow<DayUsage?> = _usage.asStateFlow()

    // Only the main thread touches this.
    private var lastObservedInBurst: Duration? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> update { now -> unlocked(now, isInUse()) }
                Intent.ACTION_SCREEN_OFF -> update { now -> screenOff(now) }
                // Screen on: in use only if nothing has to be unlocked.
                Intent.ACTION_SCREEN_ON -> update { now -> screenOn(now, isInUse()) }
            }
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        context.registerForUnlock(receiver)
        // The phone may already be in use.
        observe()
    }

    /** Looks at the phone now, and counts the time if it is in use. */
    fun observe() = update { now -> observed(now, isInUse()) }

    /** Like [observe], for signals that come in bursts. Call it from the main thread. */
    fun observeAtMostOncePerMinute() {
        val now = sinceBoot()
        val last = lastObservedInBurst
        if (last != null && now - last < MINIMUM_INTERVAL) return
        lastObservedInBurst = now
        observe()
    }

    /** Applies [change] with the moment and, if it asks, the state of the phone both read as it runs. */
    private fun update(change: UsageCount.(Moment) -> UsageCount) {
        scope.launch {
            val now = Moment(ZonedDateTime.now(clock), sinceBoot())
            val before = count ?: UsageCount(store.read() ?: DayUsage(now.time.toLocalDate()))
            val after = before.change(now)
            count = after
            if (after.totals != _usage.value) {
                store.write(after.totals)
                _usage.value = after.totals
            }
        }
    }

    private fun sinceBoot(): Duration = Duration.ofMillis(SystemClock.elapsedRealtime())

    private fun isInUse(): Boolean =
        context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private companion object {
        val MINIMUM_INTERVAL: Duration = Duration.ofMinutes(1)
    }
}
