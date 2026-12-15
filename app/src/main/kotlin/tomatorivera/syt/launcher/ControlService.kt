package tomatorivera.syt.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.PowerManager
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import android.view.accessibility.AccessibilityEvent
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Access
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.evaluate

/**
 * The control service: when an app comes to the foreground and it is blocked, it opens the block screen.
 * It only reacts to window-change events (no polling) and never reads window contents. It keeps the last
 * [Restrictions] in memory, so evaluating touches neither the database nor the disk.
 */
class ControlService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var restrictions = Restrictions(emptyList())

    // The app whose block screen is up. While it is, more events from the same app are the same attempt (an app can
    // emit several window events per launch). Any other window, a foreign package or the system UI, ends it.
    // Events arrive on the main thread, the only one that touches this and the cache below.
    private var blockedPackage: String? = null

    private val isActivityCache = HashMap<ComponentName, Boolean>()

    private val log get() = DiagnosticLog.current
    private val app get() = sytApplication

    // The app on screen according to the last valid window event; null when it is syt itself. [foregroundKnown] is
    // false until the first such event, which a restarted process hasn't seen. Same thread as the above.
    private var foregroundPackage: String? = null
    private var foregroundKnown = false

    /** What the service has loaded so far; it reads the rules in the background after connecting. */
    internal val loadedRestrictions: Restrictions get() = restrictions

    // Public so that tests can simulate the system connecting the service.
    public override fun onServiceConnected() {
        super.onServiceConnected()
        app.controlService = this
        app.ruleRepository.restrictions.onEach { restrictions = it }.launchIn(scope)
        scope.launch { app.alarmScheduler.reschedule(RescheduleReason.ServiceConnected) }
        log.info(LogComponent.Accessibility, "Control service started")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val packageName = event.packageName?.toString() ?: return
        if (isOwnPackage(packageName)) {
            setForeground(null)
            return
        }
        if (packageName == blockedPackage) return
        blockedPackage = null
        if (packageName == SYSTEM_UI) return
        val className = event.className?.toString() ?: return
        if (!isActivity(ComponentName(packageName, className))) return

        setForeground(packageName)
        evaluateTarget(packageName, event.eventTime)
    }

    private fun setForeground(packageName: String?) {
        foregroundPackage = packageName
        foregroundKnown = true
    }

    /**
     * The app on screen when no window event has been seen since the process started, from the package of the active
     * window (nothing else of the window is read). The same windows as for events are ignored: syt, the system UI
     * and keyboards. Null when it can't be told.
     */
    private fun resolveForeground(): String? {
        val packageName = rootInActiveWindow?.packageName?.toString() ?: return null
        val keyboards = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }
        return when {
            isOwnPackage(packageName) -> null.also { setForeground(null) }
            packageName == SYSTEM_UI || packageName in keyboards -> null
            else -> packageName.also(::setForeground)
        }
    }

    /**
     * Looks again at the app on screen, for when the rules change under it (a slot starts or ends) without any
     * window event. Does nothing with the screen off: the first window event after turning it on resolves it.
     */
    fun reevaluateForeground() {
        val packageName = if (foregroundKnown) foregroundPackage else resolveForeground()
        when {
            packageName == null -> log.info(LogComponent.Alarms, "Reevaluation: no app in the foreground")
            !getSystemService(PowerManager::class.java).isInteractive ->
                log.info(LogComponent.Alarms, "Reevaluation skipped: the screen is off")
            packageName == blockedPackage ->
                log.info(LogComponent.Alarms, "Reevaluation: $packageName already has its block screen up")
            else -> {
                log.info(LogComponent.Alarms, "Reevaluating the foreground app $packageName")
                evaluateTarget(packageName, SystemClock.uptimeMillis())
            }
        }
    }

    /** The one place that decides, for an app that came to the foreground or is still there, whether to block it. */
    private fun evaluateTarget(packageName: String, eventUptimeMillis: Long) {
        val target = Target.App(packageName)
        val current = restrictions
        val rules = current.rulesTargeting(target)
        if (rules.isEmpty()) return
        val now = LocalDateTime.now(app.clock)
        val ruleIds = rules.joinToString { it.id.toString() }
        when (val access = evaluate(current, target, now)) {
            Access.Allowed -> log.debug(LogComponent.Rules, "Evaluated $packageName against rules [$ruleIds]: allowed")
            is Access.Blocked -> {
                log.info(LogComponent.Rules, "Evaluated $packageName against rules [$ruleIds]: blocked until ${access.releasesAt ?: "no release this week"}")
                block(target, now, access, eventUptimeMillis)
            }
        }
    }

    private fun block(target: Target.App, now: LocalDateTime, access: Access.Blocked, eventUptimeMillis: Long) {
        val request = BlockRequest(
            packageName = target.packageName,
            ruleNames = access.causes.map { it.name },
            releasesAt = access.releasesAt,
            eventUptimeMillis = eventUptimeMillis,
        )
        blockedPackage = target.packageName
        startActivity(request.toIntent(this))
        scope.launch(Dispatchers.IO) {
            try {
                app.blockedAttempts.record(BlockedAttempt(target, now, access.causes))
            } catch (e: SQLiteException) {
                log.error(LogComponent.Database, "Could not record the blocked attempt", e)
            }
        }
    }

    /** syt itself, in both builds. */
    private fun isOwnPackage(packageName: String): Boolean {
        val own = this.packageName.removeSuffix(TEST_BUILD_SUFFIX)
        return packageName == own || packageName == own + TEST_BUILD_SUFFIX
    }

    /** Whether the event's window is an Activity of the app (keyboards, dialogs and overlays aren't). */
    private fun isActivity(component: ComponentName): Boolean =
        isActivityCache.getOrPut(component) {
            try {
                packageManager.getActivityInfo(component, 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                log.debug(LogComponent.Accessibility, "${component.flattenToShortString()} is not an activity")
                false
            }
        }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        app.controlService = null
        scope.cancel()
        log.info(LogComponent.Accessibility, "Control service stopped")
        super.onDestroy()
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val TEST_BUILD_SUFFIX = ".dev"
    }
}
