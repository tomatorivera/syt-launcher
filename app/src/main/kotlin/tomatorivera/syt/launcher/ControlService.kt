package tomatorivera.syt.launcher

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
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
import tomatorivera.syt.launcher.rules.rulesWithEssentialTargets

private val ESSENTIALS_CHANGES = setOf(
    Intent.ACTION_USER_PRESENT,
    Intent.ACTION_PACKAGE_ADDED,
    Intent.ACTION_PACKAGE_REPLACED,
    Intent.ACTION_PACKAGE_REMOVED,
)

/**
 * The control service: when an app comes to the foreground and it is blocked, it opens the block screen, and when it
 * is allowed but an entry into it needs a reason, the reason screen. The same for a site in Chrome, read from its
 * address bar. It only reacts to events (no polling); the contents of a window are
 * read only for Chrome's address bar, and only when something targets a site. It keeps the last
 * [Restrictions] in memory, so evaluating touches neither the database nor the disk.
 */
class ControlService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var restrictions = Restrictions(emptyList())

    // The app whose block screen is up. While it is, more events from the same app are the same attempt (an app can
    // emit several window events per launch). Any other window (a foreign package, the system UI or another screen of
    // syt, like the launcher) ends it.
    // Events arrive on the main thread, the only one that touches this and the cache below.
    private var blockedPackage: String? = null

    // Chrome, while the block screen of a site was just launched and has not come up yet. It can emit more than one window
    // event meanwhile, and each would launch it again; they are the same attempt, as for a blocked app
    // ([blockedPackage]). The screen's own window, or any other app's, ends it: its events are new then.
    private var siteBlockPending = false

    private val reasons by lazy { ReasonGate(app.clock) }

    private val isActivityCache = HashMap<ComponentName, Boolean>()

    // The rules already warned about for having an essential target, so each is warned about once.
    private val warnedRules = ConcurrentHashMap.newKeySet<Long>()

    private val essentialsChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action !in ESSENTIALS_CHANGES) return
            scope.launch { refreshEssentials() }
        }
    }

    private val screenChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> reasons.onLeft()
                // Coming back doesn't always announce a window: the app may have been there all along.
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT ->
                    if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) reevaluateForeground()
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private val log get() = DiagnosticLog.current
    private val app get() = sytApplication

    // The app on screen according to the last valid window event; null when it is syt itself. [foregroundKnown] is
    // false until the first such event, which a restarted process hasn't seen. Same thread as the above.
    private var foregroundPackage: String? = null
    private var foregroundKnown = false

    private val chromeSites by lazy { ChromeSiteWatcher(app.chromeAddressBar) }

    /** What the service has loaded so far; it reads the rules in the background after connecting. */
    internal val loadedRestrictions: Restrictions get() = restrictions

    // Public so that tests can simulate the system connecting the service.
    public override fun onServiceConnected() {
        super.onServiceConnected()
        app.controlService = this
        registerEssentialsReceivers()
        registerScreenReceiver()
        app.doNotDisturb.watch(::reevaluateForeground)
        scope.launch {
            // The essentials come first: nothing is evaluated until the restrictions are loaded, which is after this.
            refreshEssentials()
            deleteEndedManualBlocks()
            app.restrictions.collect {
                warnAboutEssentialTargets(it)
                val changed = it != restrictions
                restrictions = it
                // A manual block starts the moment it is created, and a pending change applies on its own: no window
                // event announces either.
                if (changed) mainHandler.post(::reevaluateForeground)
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
        registerForUnlock(essentialsChanged)
        val packages = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        registerReceiver(essentialsChanged, packages, RECEIVER_NOT_EXPORTED)
    }

    private fun registerScreenReceiver() {
        val screen = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenChanged, screen, RECEIVER_NOT_EXPORTED)
        registerForUnlock(screenChanged)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        app.dayUsageTracker.observeAtMostOncePerMinute()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onWindowChanged(event)
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> onContentChanged(event)
            else -> Unit
        }
    }

    private fun onWindowChanged(event: AccessibilityEvent) {
        val packageName = event.packageName?.toString() ?: return
        if (isOwnPackage(packageName)) {
            onOwnWindow(packageName, event.className?.toString())
            return
        }
        if (siteBlockPending && ChromeAddressBar.isChrome(packageName)) return
        if (reasons.covers(packageName)) return
        siteBlockPending = false
        if (packageName == blockedPackage) return
        blockedPackage = null
        if (packageName == SYSTEM_UI) return
        val className = event.className?.toString() ?: return
        if (!isActivity(ComponentName(packageName, className))) return

        reasons.stopAsking()
        setForeground(packageName)
        chromeSites.forgetHost()
        evaluateForeground(packageName, event.eventTime, forceSite = true)
    }

    /**
     * A window of syt. The reason screen is not a way out of the target it asks about, and neither are its popups; any
     * other screen of syt is.
     */
    private fun onOwnWindow(packageName: String, className: String?) {
        siteBlockPending = false
        if (className == ReasonScreenActivity::class.java.name) return
        val isScreen = className != null && isActivity(ComponentName(packageName, className))
        if (!isScreen && reasons.askingAbout != null) return
        setForeground(null)
        if (!isScreen) return
        // The block screen keeps its attempt going, as the covered app can still emit events after it shows up.
        if (className != BlockScreenActivity::class.java.name) blockedPackage = null
        reasons.onLeft()
    }

    /**
     * Content changes matter only for the address bar of Chrome, when it is the app on screen: those of any other
     * package are dropped at once, without touching the node tree.
     */
    private fun onContentChanged(event: AccessibilityEvent) {
        if (!ChromeAddressBar.isChrome(event.packageName)) return
        // While Chrome is blocked or covered by the reason screen, its sites wait.
        if (ChromeAddressBar.isChrome(blockedPackage) || reasons.covers(ChromeAddressBar.CHROME_PACKAGE)) return
        if (!foregroundKnown) resolveForeground()
        if (!ChromeAddressBar.isChrome(foregroundPackage)) return
        evaluateSite(event.eventTime, force = false)
    }

    /** Evaluates the app, and if it is Chrome and no screen came up for the app, the site it shows. */
    private fun evaluateForeground(packageName: String, eventUptimeMillis: Long, forceSite: Boolean) {
        val app = Target.App(packageName)
        // With the screen off no one is in the app, whatever windows it shows.
        if (isScreenOn) reasons.onForeground(app)
        if (evaluateTarget(app, eventUptimeMillis)) return
        if (ChromeAddressBar.isChrome(packageName)) evaluateSite(eventUptimeMillis, forceSite)
    }

    /**
     * Evaluates the site Chrome shows. Without any site as a target there is nothing to look for, so the tree isn't
     * read. A host that is not a target is dropped by [evaluateTarget], unlogged and unstored (RF-64).
     */
    private fun evaluateSite(eventUptimeMillis: Long, force: Boolean) {
        if (restrictions.domains.isEmpty()) return
        val root = rootInActiveWindow ?: return
        // The active window is not Chrome's when something else (a dialog, the block screen) is on top of it.
        if (!ChromeAddressBar.isChrome(root.packageName)) return
        val host = chromeSites.hostToEvaluate(root, force)
        if (isScreenOn) reasons.onSite(markedDomains(chromeSites.shownHost))
        if (host == null) return
        evaluateTarget(Target.Domain(host), eventUptimeMillis)
    }

    /** The domains with a reason prompt that a page on [host] counts as using. */
    private fun markedDomains(host: String?): Set<Target.Domain> {
        if (host == null) return emptySet()
        return restrictions.reasonPromptsCovering(Target.Domain(host)).map { it.target }.filterIsInstance<Target.Domain>().toSet()
    }

    private val isScreenOn: Boolean get() = getSystemService(PowerManager::class.java).isInteractive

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

    /** The reason screen saved a reason for [target]: its entry starts. */
    fun onReasonAccepted(target: Target) {
        reasons.onReasonAccepted(target)
    }

    fun onReasonScreenShown(prompt: Target) {
        reasons.onScreenShown(prompt)
    }

    fun onReasonScreenHidden() {
        reasons.stopAsking()
    }

    /**
     * Looks again at the app on screen, for when the rules change under it (a slot starts or ends) or the screen comes
     * back on, without any window event. Does nothing with the screen off: it is looked at again when it turns on.
     */
    fun reevaluateForeground() {
        val asking = reasons.askingAbout
        val packageName = if (foregroundKnown) foregroundPackage else resolveForeground()
        when {
            packageName == null -> log.info(LogComponent.Alarms, "Reevaluation: no app in the foreground")
            !isScreenOn -> log.info(LogComponent.Alarms, "Reevaluation skipped: the screen is off")
            // The reason screen is on top, so what it asks about is evaluated: a block replaces it.
            asking != null -> reevaluateAsked(asking)
            packageName == blockedPackage ->
                log.info(LogComponent.Alarms, "Reevaluation: $packageName already has its block screen up")
            else -> {
                log.info(LogComponent.Alarms, "Reevaluating the foreground app $packageName")
                evaluateForeground(packageName, SystemClock.uptimeMillis(), forceSite = true)
            }
        }
    }

    private fun reevaluateAsked(asking: Target) {
        // A block of Chrome as an app also takes the place of the reason screen of one of its sites.
        val chrome = Target.App(ChromeAddressBar.CHROME_PACKAGE)
        if (asking is Target.Domain && evaluateTarget(chrome, SystemClock.uptimeMillis())) return
        evaluateTarget(asking, SystemClock.uptimeMillis())
    }

    /**
     * The one place that decides, for an app or site that came to the foreground or is still there, whether to block
     * it or ask for a reason; true if it opened, or already has up, the screen for that. For a site, [target] holds the
     * host, which is only used to find the target domain that covers it: that domain is what is logged and recorded,
     * never the host. A host no domain covers is dropped here (RF-64).
     */
    private fun evaluateTarget(target: Target, eventUptimeMillis: Long): Boolean {
        val current = restrictions
        val named = when (target) {
            is Target.App -> target
            is Target.Domain -> current.domainCovering(target.name) ?: return false
        }
        val rules = current.rulesTargeting(target)
        val manualBlocks = current.manualBlocksTargeting(target)
        if (rules.isEmpty() && manualBlocks.isEmpty() && current.reasonPromptsCovering(target).isEmpty()) return false
        val now = LocalDateTime.now(app.clock)
        val ruleIds = rules.joinToString { it.id.toString() }
        val manualIds = manualBlocks.joinToString { it.id.toString() }
        val evaluated = "Evaluated ${named.logName} against rules [$ruleIds] and manual blocks [$manualIds]"
        return when (val access = evaluate(current, target, now, app.essentialApps.targets, app.doNotDisturb.isActive)) {
            Access.Allowed -> {
                log.debug(LogComponent.Rules, "$evaluated: allowed")
                false
            }
            is Access.HasReasonPrompt -> askForReason(access.prompt, target, evaluated)
            is Access.Blocked -> {
                log.info(LogComponent.Rules, "$evaluated: blocked until ${access.releasesAt ?: "no release this week"}")
                block(named, now, access, eventUptimeMillis)
                true
            }
        }
    }

    /** Opens the reason screen for [prompt] if this is a new entry and it isn't already asking; true if it is up. */
    private fun askForReason(prompt: Target, target: Target, evaluated: String): Boolean {
        if (reasons.askingAbout == target) return true
        // With the screen off there is no one to ask; it is asked when the screen comes back on.
        if (!isScreenOn || !reasons.needsReason(prompt)) {
            log.debug(LogComponent.Rules, "$evaluated: allowed, no reason needed now")
            return false
        }
        log.info(LogComponent.Rules, "$evaluated: needs a reason")
        reasons.onAsked(target)
        startActivity(ReasonScreenActivity.intent(this, prompt))
        return true
    }

    private fun block(named: Target, now: LocalDateTime, access: Access.Blocked, eventUptimeMillis: Long) {
        // The reason screen closes by itself when the block screen covers it.
        reasons.stopAsking()
        // A site doesn't set blockedPackage: the same Chrome window may go on to another site, which the host changing
        // tells apart.
        val (packageName, domain) = when (named) {
            is Target.App -> named.packageName.also { blockedPackage = it } to null
            is Target.Domain -> ChromeAddressBar.CHROME_PACKAGE to named.name.also { siteBlockPending = true }
        }
        val request = BlockRequest(
            packageName = packageName,
            causeNames = access.causes.map(::causeName),
            releasesAt = access.releasesAt,
            awaitsDoNotDisturb = access.awaitsDoNotDisturb,
            eventUptimeMillis = eventUptimeMillis,
            domain = domain,
        )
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
        unregisterReceiver(screenChanged)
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
