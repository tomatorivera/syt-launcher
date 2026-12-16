package tomatorivera.syt.launcher

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import android.view.accessibility.AccessibilityEvent
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Access
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Restrictions
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.evaluate
import tomatorivera.syt.launcher.rules.hostOfAddressBarText
import tomatorivera.syt.launcher.rules.rulesWithEssentialTargets

/**
 * The control service: when an app comes to the foreground and it is blocked, it opens the block screen. The same
 * for a site in Chrome, read from its address bar. It only reacts to events (no polling); the contents of a window are
 * read only for Chrome's address bar, and only when some rule or manual block targets a site. It keeps the last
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

    // The rules already warned about for having an essential target, so each is warned about once.
    private val warnedRules = ConcurrentHashMap.newKeySet<Long>()

    private val essentialsChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            scope.launch { refreshEssentials() }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val log get() = DiagnosticLog.current
    private val app get() = sytApplication

    // The app on screen according to the last valid window event; null when it is syt itself. [foregroundKnown] is
    // false until the first such event, which a restarted process hasn't seen. Same thread as the above.
    private var foregroundPackage: String? = null
    private var foregroundKnown = false

    // The host Chrome showed the last time its address bar was read, to evaluate only when it changes. It is only
    // kept in memory, and it is never logged or stored (RF-64). Same thread as the above.
    private var chromeHost: String? = null

    // Whether the missing address bar was already warned about since the service connected.
    private var warnedAboutAddressBar = false

    /** What the service has loaded so far; it reads the rules in the background after connecting. */
    internal val loadedRestrictions: Restrictions get() = restrictions

    // Public so that tests can simulate the system connecting the service.
    public override fun onServiceConnected() {
        super.onServiceConnected()
        app.controlService = this
        registerEssentialsReceivers()
        app.doNotDisturb.watch(::reevaluateForeground)
        scope.launch {
            // The essentials come first: nothing is evaluated until the restrictions are loaded, which is after this.
            refreshEssentials()
            deleteEndedManualBlocks()
            app.restrictions.collect {
                warnAboutEssentialTargets(it)
                val manualBlocksChanged = it.manualBlocks != restrictions.manualBlocks
                restrictions = it
                // A manual block starts the moment it is created, and no window event announces that.
                if (manualBlocksChanged) mainHandler.post(::reevaluateForeground)
            }
        }
        scope.launch { app.alarmScheduler.reschedule(RescheduleReason.ServiceConnected) }
        log.info(LogComponent.Accessibility, "Control service started")
    }

    private suspend fun deleteEndedManualBlocks() {
        try {
            app.manualBlockRepository.deleteEnded(LocalDateTime.now(app.clock))
        } catch (e: SQLiteException) {
            log.error(LogComponent.Database, "Could not delete the ended manual blocks", e)
        }
    }

    /** Reads the essential apps again, for when a default app may have changed. */
    private fun refreshEssentials() {
        val essentials = app.essentialApps.refresh()
        warnAboutEssentialTargets(restrictions, essentials)
    }

    /** The rules with a target that is essential never block it; each gets one warning, with the packages. */
    private fun warnAboutEssentialTargets(
        current: Restrictions,
        essentials: Set<Target> = app.essentialApps.targets,
    ) {
        for (rule in rulesWithEssentialTargets(current, essentials)) {
            if (!warnedRules.add(rule.id)) continue
            val packages = rule.targets.intersect(essentials).filterIsInstance<Target.App>().joinToString { it.packageName }
            log.warn(LogComponent.Rules, "Rule ${rule.id} has essential targets that are never blocked: $packages")
        }
    }

    private fun registerEssentialsReceivers() {
        registerReceiver(essentialsChanged, IntentFilter(Intent.ACTION_USER_PRESENT), RECEIVER_NOT_EXPORTED)
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        registerReceiver(essentialsChanged, packages, RECEIVER_NOT_EXPORTED)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onWindowChanged(event)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> onContentChanged(event)
            else -> Unit
        }
    }

    private fun onWindowChanged(event: AccessibilityEvent) {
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
        // Chrome comes back showing whatever site it had, which has to be looked at again.
        chromeHost = null
        evaluateForeground(packageName, event.eventTime, forceSite = true)
    }

    /**
     * Content changes matter only for the address bar of Chrome, when it is the app on screen: those of any other
     * package are dropped at once, without touching the node tree.
     */
    private fun onContentChanged(event: AccessibilityEvent) {
        if (event.packageName?.toString() != ChromeAddressBar.CHROME_PACKAGE) return
        if (blockedPackage == ChromeAddressBar.CHROME_PACKAGE) return
        if (!foregroundKnown) resolveForeground()
        if (foregroundPackage != ChromeAddressBar.CHROME_PACKAGE) return
        evaluateSite(event.eventTime, force = false)
    }

    /** Evaluates the app, and if it is Chrome and the app isn't blocked, the site it shows. */
    private fun evaluateForeground(packageName: String, eventUptimeMillis: Long, forceSite: Boolean) {
        if (evaluateTarget(Target.App(packageName), Target.App(packageName), eventUptimeMillis)) return
        if (packageName == ChromeAddressBar.CHROME_PACKAGE) evaluateSite(eventUptimeMillis, forceSite)
    }

    /**
     * Reads Chrome's address bar and evaluates the site it shows. Without any site as a target there is nothing to
     * look for, so the tree isn't read. Nothing is evaluated while the user is typing in the bar, nor when the host is
     * the same as the last time (unless [force]: the rules or the time may have changed under it).
     */
    private fun evaluateSite(eventUptimeMillis: Long, force: Boolean) {
        if (restrictions.domains.isEmpty()) return
        val root = rootInActiveWindow ?: return
        // The active window is not Chrome's when something else (a dialog, the block screen) is on top of it.
        if (root.packageName?.toString() != ChromeAddressBar.CHROME_PACKAGE) return
        when (val reading = app.chromeAddressBar.read(root)) {
            ChromeAddressBar.Reading.NotFound -> warnAboutMissingAddressBar()
            ChromeAddressBar.Reading.Typing -> Unit
            is ChromeAddressBar.Reading.Address -> {
                val host = reading.text?.let(::hostOfAddressBarText)
                if (host == chromeHost && !force) return
                chromeHost = host
                if (host != null) evaluateHost(host, eventUptimeMillis)
            }
        }
    }

    private fun warnAboutMissingAddressBar() {
        if (warnedAboutAddressBar) return
        warnedAboutAddressBar = true
        log.warn(LogComponent.Accessibility, "Chrome is in the foreground but its address bar was not found")
    }

    /**
     * Evaluates [host], which only goes any further when it is covered by a target domain, and from then on only that
     * domain is named: a host that is not a target is dropped here, unlogged and unstored (RF-64).
     */
    private fun evaluateHost(host: String, eventUptimeMillis: Long) {
        val domain = restrictions.domainCovering(host) ?: return
        evaluateTarget(Target.Domain(host), domain, eventUptimeMillis)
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
                evaluateForeground(packageName, SystemClock.uptimeMillis(), forceSite = true)
            }
        }
    }

    /**
     * The one place that decides, for an app or site that came to the foreground or is still there, whether to block
     * it; true if it did. What is logged and recorded is [named]: the app, or for a site the target domain that covers
     * the host in [target], never the host itself.
     */
    private fun evaluateTarget(target: Target, named: Target, eventUptimeMillis: Long): Boolean {
        val current = restrictions
        val rules = current.rulesTargeting(target)
        val manualBlocks = current.manualBlocksTargeting(target)
        if (rules.isEmpty() && manualBlocks.isEmpty()) return false
        val now = LocalDateTime.now(app.clock)
        val ruleIds = rules.joinToString { it.id.toString() }
        val manualIds = manualBlocks.joinToString { it.id.toString() }
        val description = when (named) {
            is Target.App -> named.packageName
            is Target.Domain -> "site ${named.name}"
        }
        return when (val access = evaluate(current, target, now, app.essentialApps.targets, app.doNotDisturb.isActive)) {
            Access.Allowed -> {
                log.debug(LogComponent.Rules, "Evaluated $description against rules [$ruleIds] and manual blocks [$manualIds]: allowed")
                false
            }
            is Access.Blocked -> {
                log.info(LogComponent.Rules, "Evaluated $description against rules [$ruleIds] and manual blocks [$manualIds]: blocked until ${access.releasesAt ?: "no release this week"}")
                block(named, now, access, eventUptimeMillis)
                true
            }
        }
    }

    private fun block(named: Target, now: LocalDateTime, access: Access.Blocked, eventUptimeMillis: Long) {
        val request = BlockRequest(
            packageName = (named as? Target.App)?.packageName ?: ChromeAddressBar.CHROME_PACKAGE,
            causeNames = access.causes.map(::causeName),
            releasesAt = access.releasesAt,
            awaitsDoNotDisturb = access.awaitsDoNotDisturb,
            eventUptimeMillis = eventUptimeMillis,
            domain = (named as? Target.Domain)?.name,
        )
        // A site doesn't set it: the same Chrome window may go on to another site, which the host changing tells apart.
        if (named is Target.App) blockedPackage = named.packageName
        startActivity(request.toIntent(this))
        scope.launch(Dispatchers.IO) {
            try {
                app.blockedAttempts.record(BlockedAttempt(named, now, access.causes))
            } catch (e: SQLiteException) {
                log.error(LogComponent.Database, "Could not record the blocked attempt", e)
            }
        }
    }

    /** What the block screen says for [cause]. */
    private fun causeName(cause: BlockCause): String =
        when (cause) {
            is BlockCause.ByRule -> cause.name
            is BlockCause.ByManualBlock -> getString(R.string.cause_manual_block)
            is BlockCause.ByDoNotDisturb -> getString(R.string.cause_do_not_disturb)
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
        unregisterReceiver(essentialsChanged)
        app.doNotDisturb.stop()
        scope.cancel()
        log.info(LogComponent.Accessibility, "Control service stopped")
        super.onDestroy()
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        const val TEST_BUILD_SUFFIX = ".dev"
    }
}
