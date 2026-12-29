package tomatorivera.syt.launcher

import android.content.ComponentName
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/** Sites in Chrome, with a synthetic node tree for its window. The clock of [TestSytApplication] is fixed at 10:00. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ChromeSitesServiceTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private lateinit var service: ControlService

    @Before
    fun startService() {
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(CHROME, ACTIVITY))
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(OTHER, ACTIVITY))
        DiagnosticLog.current.isVerbose = true
        service = Robolectric.setupService(ControlService::class.java)
        service.onServiceConnected()
        awaitUntil("the alarm of the connected service") { logged("because the control service connected") }
    }

    private fun logged(text: String) = DiagnosticLog.current.readAll().contains(text)

    private fun occurrences(text: String) = DiagnosticLog.current.readAll().split(text).size - 1

    private fun slot(start: Int, end: Int) = ScheduledSlot(TimeSlot(LocalTime.of(start, 0), LocalTime.of(end, 0)), DayOfWeek.entries.toSet())

    private fun saveRule(start: Int, end: Int, vararg targets: Target) {
        runBlocking { app.ruleRepository.save(BlockDuringRule(0, "Sites", true, targets.toSet(), listOf(slot(start, end)))) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
    }

    /** What Chrome's window looks like: the root with the bar (by its id, unless [barId] says otherwise). */
    private fun chromeWindow(text: String?, focused: Boolean = false, barId: String? = BAR_ID, inToolbar: Boolean = false): AccessibilityNodeInfo {
        val root = AccessibilityNodeInfo().apply { packageName = CHROME }
        if (barId == null) return root
        val bar = AccessibilityNodeInfo().apply {
            packageName = CHROME
            viewIdResourceName = barId
            isEditable = true
            isFocused = focused
            this.text = text
        }
        if (inToolbar) {
            val toolbar = AccessibilityNodeInfo().apply { packageName = CHROME; viewIdResourceName = TOOLBAR_ID }
            shadowOf(toolbar).addChild(bar)
            shadowOf(root).addChild(toolbar)
        } else {
            shadowOf(root).addChild(bar)
        }
        return root
    }

    private fun show(window: AccessibilityNodeInfo) = shadowOf(service).setRootInActiveWindow(window)

    private fun event(type: Int, pkg: String): AccessibilityEvent {
        val event = AccessibilityEvent(type)
        event.packageName = pkg
        event.className = ACTIVITY
        event.eventTime = SystemClock.uptimeMillis()
        return event
    }

    private fun chromeComesToTheFront() = service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, CHROME))

    private fun contentChanged(pkg: String = CHROME) = service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, pkg))

    /** The site shows [text] in Chrome, which was already on screen. */
    private fun navigateTo(text: String?) {
        show(chromeWindow(text))
        contentChanged()
    }

    private fun startedRequest() = shadowOf(app).nextStartedActivity?.let(BlockRequest::from)

    @Test
    fun aBlockedSiteOpensTheBlockScreenAndRecordsTheDomainAttempt() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))

        chromeComesToTheFront()

        val request = startedRequest()
        assertNotNull(request)
        assertEquals("youtube.com", request?.domain)
        assertEquals(CHROME, request?.packageName)
        assertEquals(listOf("Sites"), request?.causeNames)
        assertEquals(LocalDateTime.of(2026, 12, 15, 17, 0), request?.releasesAt)
        awaitUntil("the attempt to be recorded") { runBlocking { app.blockedAttempts.all() }.isNotEmpty() }
        assertEquals(
            BlockedAttempt(Target.Domain("youtube.com"), LocalDateTime.of(2026, 12, 15, 10, 0), listOf(BlockCause.ByRule(1, "Sites"))),
            runBlocking { app.blockedAttempts.all() }.single(),
        )
        assertEquals(true, app.chromeAddressBar.lastReadWorked)
    }

    @Test
    fun goingToTheLauncherAndBackToTheBlockedSiteBlocksAgain() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))
        chromeComesToTheFront()
        assertEquals("youtube.com", startedRequest()?.domain)
        for (screen in listOf(BlockScreenActivity::class.java, LauncherActivity::class.java)) {
            val event = event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, app.packageName)
            event.className = screen.name
            service.onAccessibilityEvent(event)
        }

        chromeComesToTheFront()

        assertEquals("youtube.com", startedRequest()?.domain)
    }

    @Test
    fun aSubdomainReachedAfterwardsIsBlockedAndNamesTheTargetDomain() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("google.com"))
        chromeComesToTheFront()
        assertNull(startedRequest())

        navigateTo("https://m.youtube.com/feed")

        assertEquals("youtube.com", startedRequest()?.domain)
        assertTrue(logged("Evaluated site youtube.com"))
        assertFalse(logged("m.youtube.com"))
    }

    @Test
    fun anAllowedSiteOpensNothing() {
        saveRule(11, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))

        chromeComesToTheFront()

        assertNull(startedRequest())
        assertTrue(logged("Evaluated site youtube.com against rules [1] and manual blocks []: allowed"))
    }

    @Test
    fun aSiteThatIsNotATargetOpensNothingAndNothingOfItIsLogged() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("notyoutube.com"))
        chromeComesToTheFront()

        for (text in listOf("secret-site.example.org/path?q=1", "https://www.bank.example.net/account", "Search or type web address")) {
            navigateTo(text)
        }

        assertNull(startedRequest())
        val log = DiagnosticLog.current.readAll()
        for (host in listOf("notyoutube", "secret-site", "bank.example", "example.org", "example.net", "account", "path")) {
            assertFalse("the log has $host", log.contains(host))
        }
        val attempts = runBlocking { app.blockedAttempts.all() }
        assertEquals(emptyList<BlockedAttempt>(), attempts)
    }

    @Test
    fun theBarInFocusMeansTheUserIsTypingAndTriggersNothing() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("https://m.youtube.com", focused = true))

        chromeComesToTheFront()
        contentChanged()

        assertNull(startedRequest())
        assertFalse(logged("Evaluated site"))
    }

    @Test
    fun theSameHostIsNotEvaluatedTwice() {
        saveRule(11, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))
        chromeComesToTheFront()

        navigateTo("youtube.com")
        navigateTo("youtube.com/feed")
        navigateTo("youtube.com/watch?v=1")

        assertEquals(1, occurrences("Evaluated site youtube.com"))
        navigateTo("music.youtube.com")
        assertEquals(2, occurrences("Evaluated site youtube.com"))
    }

    @Test
    fun withoutTheBarThereIsOneWarningAndNothingElse() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow(null, barId = null))

        chromeComesToTheFront()
        contentChanged()
        contentChanged()

        assertNull(startedRequest())
        assertEquals(1, occurrences("Chrome is in the foreground but its address bar was not found"))
        assertEquals(false, app.chromeAddressBar.lastReadWorked)
    }

    @Test
    fun ifTheBarIdChangesTheEditableFieldOfTheToolbarIsRead() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com", barId = "com.android.chrome:id/some_new_name", inToolbar = true))

        chromeComesToTheFront()

        assertEquals("youtube.com", startedRequest()?.domain)
        assertEquals(true, app.chromeAddressBar.lastReadWorked)
    }

    @Test
    fun contentEventsOfOtherAppsAreDroppedWithoutReadingAnything() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))

        contentChanged(OTHER)
        service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, OTHER))
        contentChanged(OTHER)

        assertNull(startedRequest())
        assertNull(app.chromeAddressBar.lastReadWorked)
    }

    @Test
    fun withNoSiteAsATargetTheBarIsNeverRead() {
        runBlocking { app.ruleRepository.save(BlockDuringRule(0, "Apps", true, setOf(Target.App(OTHER)), listOf(slot(9, 17)))) }
        awaitUntil("the service to load the rule") { service.loadedRestrictions.rules.isNotEmpty() }
        show(chromeWindow("youtube.com"))

        chromeComesToTheFront()
        contentChanged()

        assertNull(app.chromeAddressBar.lastReadWorked)
        assertNull(startedRequest())
    }

    @Test
    fun ifChromeIsBlockedAsAnAppThatBlockWins() {
        saveRule(9, 17, Target.App(CHROME), Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))

        chromeComesToTheFront()
        contentChanged()

        val request = startedRequest()
        assertNull(request?.domain)
        assertEquals(CHROME, request?.packageName)
        assertNull(startedRequest())
    }

    @Test
    fun aBlockThatStartsWhileTheSiteIsOnScreenOpensTheBlockScreen() {
        show(chromeWindow("m.youtube.com"))
        chromeComesToTheFront()
        assertNull(startedRequest())

        runBlocking {
            app.manualBlockRepository.create(
                setOf(Target.Domain("youtube.com")), LocalDateTime.of(2026, 12, 15, 10, 0), LocalDateTime.of(2026, 12, 15, 11, 0),
            )
        }
        awaitUntil("the service to load the manual block") { service.loadedRestrictions.manualBlocks.isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idle()

        val request = startedRequest()
        assertEquals("youtube.com", request?.domain)
        assertEquals(listOf("Bloqueo manual"), request?.causeNames)
    }

    @Test
    fun severalChromeWindowEventsWhileTheBlockScreenComesUpLaunchItOnce() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))

        chromeComesToTheFront()
        chromeComesToTheFront()
        contentChanged()
        chromeComesToTheFront()

        assertEquals("youtube.com", startedRequest()?.domain)
        assertNull(startedRequest())
        assertEquals(1, occurrences("Evaluated site youtube.com"))

        // Once the block screen is up, Chrome showing the site again is a new attempt.
        service.onAccessibilityEvent(event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, app.packageName))
        chromeComesToTheFront()
        assertEquals("youtube.com", startedRequest()?.domain)
    }

    @Test
    fun leavingTheSiteAndComingBackBlocksItAgain() {
        saveRule(9, 17, Target.Domain("youtube.com"))
        show(chromeWindow("youtube.com"))
        chromeComesToTheFront()
        assertNotNull(startedRequest())

        navigateTo("Search or type web address")
        assertNull(startedRequest())
        navigateTo("youtube.com")

        assertEquals("youtube.com", startedRequest()?.domain)
    }

    private companion object {
        const val CHROME = "com.android.chrome"
        const val OTHER = "com.example.other"
        const val ACTIVITY = "com.example.MainActivity"
        const val BAR_ID = "com.android.chrome:id/url_bar"
        const val TOOLBAR_ID = "com.android.chrome:id/toolbar"
    }
}
