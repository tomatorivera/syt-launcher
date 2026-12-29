package tomatorivera.syt.launcher

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

private const val INSTAGRAM = "com.instagram.android"
private const val X = "com.twitter.android"
private const val LAUNCHER = "com.android.launcher3"
private const val CHROME = ChromeAddressBar.CHROME_PACKAGE
private const val ACTIVITY = "Main"

/**
 * The control service with targets that have a reason prompt, fed with synthetic window events. The clock of
 * [TestSytApplication] starts at 10:00 and the tests move it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonServiceTest {
    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startService() {
        listOf(INSTAGRAM, X, LAUNCHER, CHROME).forEach {
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(it, ACTIVITY))
        }
        DiagnosticLog.current.isVerbose = true
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        awaitUntil("the alarm of the connected service") { logged("because the control service connected") }
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    private fun mark(vararg targets: Target) {
        runBlocking { app.reasonRepository.mark(targets.toSet()) }
        awaitUntil("the service to load the reason prompts") {
            service.loadedRestrictions.reasonPrompts.size == targets.size
        }
    }

    private fun blockNow(target: Target) {
        val allDay = ScheduledSlot(TimeSlot(LocalTime.of(0, 0), LocalTime.of(23, 59)), DayOfWeek.entries.toSet())
        runBlocking { app.ruleRepository.save(BlockDuringRule(0, "Now", true, setOf(target), listOf(allDay))) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
    }

    private fun send(type: Int, packageName: String, className: String) {
        val event = AccessibilityEvent(type)
        event.packageName = packageName
        event.className = className
        event.eventTime = SystemClock.uptimeMillis()
        service.onAccessibilityEvent(event)
    }

    private fun comesToTheFront(packageName: String, className: String = ACTIVITY) =
        send(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, packageName, className)

    private fun reasonScreenComesUp(target: Target) {
        service.onReasonScreenShown(target)
        comesToTheFront(app.packageName, ReasonScreenActivity::class.java.name)
    }

    private fun startedIntent(): Intent? = shadowOf(app).nextStartedActivity

    private fun askedAbout(): Target? {
        val intent = startedIntent() ?: return null
        assertEquals(ReasonScreenActivity::class.java.name, intent.component?.className)
        return ReasonScreenActivity.targetIn(intent)
    }

    /** The reason screen is asked for, comes up, and a reason is accepted. */
    private fun giveReasonFor(target: Target) {
        assertEquals(target, askedAbout())
        reasonScreenComesUp(target)
        service.onReasonAccepted(target)
    }

    private fun minutesLater(minutes: Long, seconds: Long = 0) =
        app.clock.set(app.clock.instant().plusSeconds(minutes * 60 + seconds))

    private fun setScreen(on: Boolean) {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(on)
        app.sendBroadcast(Intent(if (on) Intent.ACTION_SCREEN_ON else Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val instagram = Target.App(INSTAGRAM)

    @Test
    fun aMarkedAppThatIsAllowedOpensTheReasonScreen() {
        mark(instagram)

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun aBlockedTargetOpensTheBlockScreenInstead() {
        mark(instagram)
        blockNow(instagram)

        comesToTheFront(INSTAGRAM)

        assertEquals(BlockScreenActivity::class.java.name, startedIntent()?.component?.className)
        assertNull(startedIntent())
    }

    @Test
    fun moreEventsWhileTheScreenIsComingUpOpenItOnce() {
        mark(instagram)

        comesToTheFront(INSTAGRAM)
        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
        assertNull(startedIntent())
    }

    @Test
    fun gettingPastTheReasonScreenWithoutAReasonOpensItAgain() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        startedIntent()
        reasonScreenComesUp(instagram)
        service.onReasonScreenHidden()

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun comingBackWithin5MinutesOpensNothing() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        comesToTheFront(INSTAGRAM)
        comesToTheFront(LAUNCHER)
        minutesLater(4, 59)

        comesToTheFront(INSTAGRAM)

        assertNull(startedIntent())
    }

    @Test
    fun comingBackAfter5MinutesAsksAgain() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        comesToTheFront(LAUNCHER)
        minutesLater(5, 1)

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun anotherScreenOfSytCountsAsLeaving() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        comesToTheFront(app.packageName, SettingsActivity::class.java.name)
        minutesLater(6)

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun theSystemUiDoesNotCountAsLeaving() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        comesToTheFront("com.android.systemui")
        minutesLater(30)

        comesToTheFront(INSTAGRAM)

        assertNull(startedIntent())
    }

    @Test
    fun theTimeWithTheScreenOffCountsAsOutAndTurningItOnAsksAgain() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        setScreen(on = false)
        minutesLater(6)

        setScreen(on = true)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun aShortScreenOffDoesNotAskAgain() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        setScreen(on = false)
        minutesLater(2)
        setScreen(on = true)
        minutesLater(30)

        comesToTheFront(INSTAGRAM)

        assertNull(startedIntent())
    }

    @Test
    fun withTheKeyguardUpItWaitsForTheUnlock() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        setScreen(on = false)
        minutesLater(6)
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        setScreen(on = true)
        assertNull(startedIntent())

        keyguard.setKeyguardLocked(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun aWindowShownWithTheScreenOffDoesNotContinueTheEntry() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        setScreen(on = false)
        comesToTheFront(INSTAGRAM)
        minutesLater(6)

        setScreen(on = true)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun aBlockThatStartsWhileAskingReplacesTheReasonScreen() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        startedIntent()
        reasonScreenComesUp(instagram)

        runBlocking { app.manualBlockRepository.create(setOf(instagram), now(), now().plusHours(1)) }
        awaitUntil("the block to reach the service") { service.loadedRestrictions.manualBlocks.isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(BlockScreenActivity::class.java.name, startedIntent()?.component?.className)
    }

    private fun now() = java.time.LocalDateTime.now(app.clock)

    private fun blockByHand(target: Target) {
        runBlocking { app.manualBlockRepository.create(setOf(target), now(), now().plusHours(1)) }
        awaitUntil("the block to reach the service") { service.loadedRestrictions.manualBlocks.isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aReevaluationWhileAskingDoesNotAskTwice() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        startedIntent()
        reasonScreenComesUp(instagram)

        service.reevaluateForeground()

        assertNull(startedIntent())
    }

    private fun chromeShows(address: String, change: AccessibilityNodeInfo.() -> Unit = {}) {
        val bar = AccessibilityNodeInfo().apply {
            packageName = CHROME
            viewIdResourceName = "$CHROME:id/url_bar"
            isEditable = true
            text = address
            change()
        }
        val root = AccessibilityNodeInfo().apply { packageName = CHROME }
        shadowOf(root).addChild(bar)
        shadowOf(service).setRootInActiveWindow(root)
    }

    private val youtube = Target.Domain("youtube.com")

    private fun navigateTo(address: String) {
        chromeShows(address)
        send(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME, ACTIVITY)
    }

    @Test
    fun aMarkedSiteAsksOnceAndNamesTheMarkedDomain() {
        mark(youtube)
        chromeShows("m.youtube.com")

        comesToTheFront(CHROME)
        send(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME, ACTIVITY)

        assertEquals(youtube, askedAbout())
        assertNull(startedIntent())
    }

    @Test
    fun chromeAndASiteAreAskedSeparately() {
        val chrome = Target.App(CHROME)
        mark(chrome, youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        giveReasonFor(chrome)

        comesToTheFront(CHROME)

        giveReasonFor(youtube)
        comesToTheFront(CHROME)
        assertNull(startedIntent())
    }

    @Test
    fun leavingASiteForAnotherFor5MinutesAsksAgain() {
        mark(youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        giveReasonFor(youtube)
        comesToTheFront(CHROME)
        navigateTo("example.org")
        minutesLater(6)

        navigateTo("youtube.com")

        assertEquals(youtube, askedAbout())
    }

    @Test
    fun stayingOnASiteHasNoLimit() {
        mark(youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        giveReasonFor(youtube)
        comesToTheFront(CHROME)
        minutesLater(120)

        navigateTo("youtube.com/watch")

        assertNull(startedIntent())
    }

    @Test
    fun aLateEventOfTheCoveredSiteStillLetsABlockReplaceTheReasonScreen() {
        mark(youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        startedIntent()
        reasonScreenComesUp(youtube)

        comesToTheFront(CHROME)
        assertNull(startedIntent())
        blockByHand(youtube)

        assertEquals(BlockScreenActivity::class.java.name, startedIntent()?.component?.className)
    }

    @Test
    fun aLateEventOfTheCoveredAppDoesNotLetItBackInWithoutAReason() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        startedIntent()
        reasonScreenComesUp(instagram)
        comesToTheFront(INSTAGRAM)
        assertNull(startedIntent())
        service.onReasonScreenHidden()

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun theReasonScreenTellsWhenItIsHidden() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        val screen = ActivityScenario.launch<ReasonScreenActivity>(shadowOf(app).nextStartedActivity)
        comesToTheFront(INSTAGRAM)
        assertNull(startedIntent())

        screen.moveToState(Lifecycle.State.CREATED)
        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }

    @Test
    fun aBlockOfChromeAsAnAppReplacesTheReasonScreenOfASite() {
        mark(youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        startedIntent()
        reasonScreenComesUp(youtube)

        blockByHand(Target.App(CHROME))

        assertEquals(BlockScreenActivity::class.java.name, startedIntent()?.component?.className)
    }

    @Test
    fun timeTypingInTheAddressBarCountsAsOutOfTheSite() {
        mark(youtube)
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        giveReasonFor(youtube)
        comesToTheFront(CHROME)
        chromeShows("youtube.com") { isFocused = true }
        send(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME, ACTIVITY)
        minutesLater(6)

        navigateTo("youtube.com")

        assertEquals(youtube, askedAbout())
    }

    /** Chrome hides the bar in fullscreen and when scrolling down, for as long as the page is used. */
    private fun hidesTheBarFor6Minutes() {
        chromeShows("youtube.com")
        comesToTheFront(CHROME)
        giveReasonFor(youtube)
        comesToTheFront(CHROME)
        chromeShows("youtube.com") { viewIdResourceName = null; isEditable = false }
        send(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME, ACTIVITY)
        minutesLater(6)
        send(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, CHROME, ACTIVITY)
    }

    @Test
    fun aHiddenAddressBarDoesNotLeaveTheSite() {
        mark(youtube)
        hidesTheBarFor6Minutes()

        navigateTo("youtube.com")

        assertNull(startedIntent())
    }

    @Test
    fun anotherSiteAfterAHiddenAddressBarIsEvaluated() {
        val reddit = Target.Domain("reddit.com")
        mark(youtube, reddit)
        hidesTheBarFor6Minutes()

        navigateTo("reddit.com")

        assertEquals(reddit, askedAbout())
    }

    @Test
    fun theLauncherCountsAsLeavingAMarkedApp() {
        mark(instagram)
        comesToTheFront(INSTAGRAM)
        giveReasonFor(instagram)
        comesToTheFront(app.packageName, LauncherActivity::class.java.name)
        minutesLater(4)
        comesToTheFront(INSTAGRAM)
        assertNull(startedIntent())
        comesToTheFront(app.packageName, LauncherActivity::class.java.name)
        minutesLater(6)

        comesToTheFront(INSTAGRAM)

        assertEquals(instagram, askedAbout())
    }
}
