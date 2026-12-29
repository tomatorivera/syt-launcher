package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/**
 * Android's Do Not Disturb as the rules see it: on in any mode (priority only, alarms only, total silence), whether
 * set by hand or by an Android schedule. Reading it needs no permission. Only reads: syt never changes it.
 *
 * [isActive] is the last state read; [watch] keeps it current, and tells what to do when it changes.
 */
class DoNotDisturb(private val context: Context) {
    private val notificationManager get() = context.getSystemService(NotificationManager::class.java)

    @Volatile
    var isActive: Boolean = false
        private set

    private var receiver: BroadcastReceiver? = null

    /** Reads the state from the system now, without touching [isActive]. */
    fun read(): Boolean = isActive(notificationManager.currentInterruptionFilter)

    /** The state now and after each change, for whoever follows it while visible; it doesn't touch [watch]. */
    fun states(): Flow<Boolean> = callbackFlow {
        val listener = listen { trySend(read()) }
        trySend(read())
        awaitClose { context.unregisterReceiver(listener) }
    }

    /**
     * Reads the initial state, then calls [onChanged] on the main thread each time it changes, until [stop].
     * Watching again replaces the previous watch.
     */
    fun watch(onChanged: () -> Unit) {
        stop()
        update("Do Not Disturb read")
        receiver = listen {
            update("Do Not Disturb changed")
            onChanged()
        }
    }

    fun stop() {
        receiver?.let(context::unregisterReceiver)
        receiver = null
    }

    /** Registers a receiver, which the caller unregisters, that calls [onChange] on the main thread on each change. */
    private fun listen(onChange: () -> Unit): BroadcastReceiver {
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange()
        }
        // Only receivers registered in code get this broadcast.
        context.registerReceiver(listener, IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        return listener
    }

    private fun update(message: String) {
        val filter = notificationManager.currentInterruptionFilter
        isActive = isActive(filter)
        DiagnosticLog.current.info(LogComponent.Rules, "$message: ${if (isActive) "on" else "off"} (interruption filter $filter)")
    }

    private fun isActive(filter: Int): Boolean =
        filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
}
