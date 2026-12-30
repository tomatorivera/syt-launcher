package tomatorivera.syt.launcher

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Intent
import android.app.NotificationManager
import android.content.ComponentName
import android.os.BadParcelableException
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowNotificationListenerService
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal
import tomatorivera.syt.launcher.rules.NotificationLevels
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.Target

private const val WAIT_MS = 10_000L
private const val CHAT = "com.instagram.android"
private const val NEWS = "com.twitter.android"
private const val SECRET_TITLE = "Secret title"
private const val SECRET_TEXT = "Secret text"
private const val GROUP = "messages"

/** A part of the wait of a group, long enough to tell whether it started again. */
private const val STEP_MS = GROUP_WAIT_MS * 2 / 3
private const val REST_MS = GROUP_WAIT_MS - STEP_MS

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private fun setLevel(packageName: String, level: NotificationLevel) =
    runBlocking { app.notificationRepository.setLevel(Target.App(packageName), level) }

private fun stored(): List<FilteredNotificationEntity> = runBlocking { app.notificationRepository.filtered(Instant.EPOCH).first() }

/** A notification to put in the panel. */
private class Posted(val packageName: String, val id: Int, val notification: Notification)

private fun notification(
    packageName: String,
    id: Int,
    title: String = SECRET_TITLE,
    text: String = SECRET_TEXT,
    flags: Int = 0,
    group: String? = null,
): Posted {
    // Robolectric takes the post time from the notification's own, which has to be recent so it isn't expired at once.
    val built = Notification.Builder(app, "channel").setContentTitle(title).setContentText(text).setGroup(group)
        .setWhen(app.clock.instant().toEpochMilli())
        .build()
    built.flags = built.flags or flags
    return Posted(packageName, id, built)
}

/** Data another app built badly. */
private class Unreadable : CharSequence {
    override val length = 1

    override fun get(index: Int): Char = ' '

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = this

    override fun toString(): String = throw BadParcelableException(SECRET_TEXT)
}

/** Android refusing the listener whose access was just removed. */
@Implements(NotificationListenerService::class)
class RevokedAccessShadow : ShadowNotificationListenerService() {
    var isRevoked = false

    @Implementation
    override fun getActiveNotifications(keys: Array<String>?, trim: Int): Array<StatusBarNotification> {
        if (isRevoked) throw SecurityException("revoked")
        return super.getActiveNotifications(keys, trim)
    }

    @Implementation
    override fun cancelNotification(key: String?) {
        if (isRevoked) throw SecurityException("revoked")
        super.cancelNotification(key)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class NotificationServiceTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var controller: ServiceController<NotificationService>
    private val service get() = controller.get()

    @Before
    fun createService() {
        DiagnosticLog.current.isVerbose = true
        controller = Robolectric.buildService(NotificationService::class.java).create()
    }

    @After
    fun destroyService() {
        controller.destroy()
    }

    private fun panel(): Set<Int> = service.activeNotifications.map { it.id }.toSet()

    /** Puts [posted] in the panel, without telling the service. */
    private fun show(posted: Posted): StatusBarNotification {
        // Android replaces the one with the same app and id; Robolectric would keep both.
        service.activeNotifications.filter { it.id == posted.id && it.packageName == posted.packageName }
            .forEach { service.cancelNotification(it.key) }
        val key = shadowOf(service).addActiveNotification(posted.packageName, posted.id, posted.notification)
        return service.activeNotifications.last { it.key == key }
    }

    private fun post(posted: Posted): StatusBarNotification = show(posted).also(service::onNotificationPosted)

    private fun await(message: String, condition: () -> Boolean) = awaitUntil(message) {
        shadowOf(Looper.getMainLooper()).idle()
        condition()
    }

    /** Connects, and waits until the levels are read: a notification of this app, which is ignored, goes away. */
    private fun connect() {
        setLevel("com.example.marker", Ignored)
        show(notification("com.example.marker", 99))
        service.onListenerConnected()
        await("the levels were not read") { 99 !in panel() }
    }

    @Test
    fun eachLevelKeepsStoresOrDiscards() {
        setLevel(CHAT, Filtered)
        setLevel(NEWS, Ignored)
        connect()

        post(notification("com.android.chrome", 1))
        post(notification(NEWS, 2))
        val message = post(notification(CHAT, 3))

        await("the filtered one was not removed") { panel() == setOf(1) }
        val saved = stored().single()
        assertEquals(listOf(CHAT, SECRET_TITLE, SECRET_TEXT), listOf(saved.packageName, saved.title, saved.text))
        assertEquals(message.postTime, saved.postedAt)
    }

    private fun confirm(vararg notifying: String) =
        runBlocking { app.configChanges.confirmInitialNotificationChoice(notifying.map { Target.App(it) }.toSet()) }

    @Test
    fun afterTheInitialChoiceOnlyTheMarkedAppsAndWhatHasNoIconGoOnNotifying() {
        confirm(NEWS)
        connect()

        post(notification("com.android.systemui", 1))
        post(notification(app.packageName, 2))
        post(notification(NEWS, 3))
        post(notification(CHAT, 4))

        await("the unmarked one was not removed") { 4 !in panel() }
        assertEquals(setOf(1, 2, 3), panel())
        assertEquals(listOf(CHAT), stored().map { it.packageName })
    }

    @Test
    fun confirmingTheChoiceFiltersWhatIsAlreadyInThePanel() {
        connect()
        post(notification(CHAT, 1))
        post(notification(NEWS, 2))
        assertEquals(setOf(1, 2), panel())

        confirm(NEWS)

        await("the unmarked one was not removed") { panel() == setOf(2) }
    }

    @Test
    fun anAppInstalledJustNowIsFilteredOnceTheListHasIt() {
        val installed = "com.example.installed"
        confirm()
        connect()

        post(notification(installed, 1))
        post(notification(CHAT, 2))
        await("the listed one was not removed") { 2 !in panel() }
        // Not known to have an icon yet, so it stays.
        assertEquals(setOf(1), panel())

        app.apps = app.apps + InstalledApp(installed, "Installed", "$installed.Main")
        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:$installed")))

        await("it was not removed once listed") { panel().isEmpty() }
    }

    private fun uninstallIconOf(packageName: String) {
        app.apps = app.apps.filter { it.packageName != packageName }
        app.sendBroadcast(Intent(Intent.ACTION_PACKAGE_REMOVED, Uri.parse("package:$packageName")))
        await("the list was not read again") { app.appListCache.apps.value?.none { it.packageName == packageName } == true }
    }

    private fun submit(packageName: String, level: NotificationLevel) =
        runBlocking { app.configChanges.submit(SetNotificationLevel(Target.App(packageName), level)) }

    @Test
    fun filteringAfterTheChoiceSomethingWithoutAnIconFiltersItAndCanBeUndone() {
        confirm()
        connect()

        assertTrue(submit("com.android.shell", Filtered) is ChangeResult.Undoable)
        post(notification("com.android.shell", 1))

        await("it was not removed") { 1 !in panel() }
    }

    @Test
    fun anAppThatLostItsIconKeepsTheLevelChosenForIt() {
        confirm()
        connect()
        uninstallIconOf(NEWS)

        submit(NEWS, Filtered)
        post(notification(NEWS, 1))

        await("it was not removed") { 1 !in panel() }
    }

    @Test
    fun undoingForAnAppThatLostItsIconDoesNotShowItMore() {
        confirm()
        connect()
        submit(NEWS, Ignored)
        val window = runBlocking { app.configChanges.undoWindows.first() }.single()
        uninstallIconOf(NEWS)

        assertEquals(ChangeResult.Applied, runBlocking { app.configChanges.undo(window.id) })
        // Once this one goes, the listener has read the levels the undo left.
        setLevel("com.example.later", Ignored)
        show(notification("com.example.later", 98))
        await("the levels were not read again") { 98 !in panel() }
        post(notification(NEWS, 1))

        await("it was not removed") { 1 !in panel() }
    }

    @Test
    fun anUnreadableStoredConversationStartsAgainAndOnlyThatIsLogged() {
        setLevel(CHAT, Filtered)
        connect()
        val posted = show(chat(Sent("Ana", "new", 1)))
        val now = app.clock.instant().toEpochMilli()
        runBlocking {
            app.notificationRepository.saveFiltered(
                FilteredNotificationEntity(posted.key, CHAT, "Ana", "old", now, now, messages = "[{$SECRET_TEXT"),
            )
        }

        service.onNotificationPosted(posted)

        await("the update was not stored") { stored().single().text == "new" }
        val log = DiagnosticLog.current.readAll()
        assertTrue("stored conversation" in log)
        assertTrue("starting it again" in log)
        assertFalse(SECRET_TEXT in log)
    }

    @Test
    fun readingAnUnreadableConversationDoesNotSayItStartsAgainNorRepeatsItself() {
        val now = app.clock.instant().toEpochMilli()
        val unreadable = FilteredNotificationEntity("k", CHAT, "Ana", "old", now, now, messages = "[{$SECRET_TEXT")

        // The list reads each row again every time it changes.
        repeat(3) { assertTrue(app.notificationRepository.messagesToShow(unreadable).isEmpty()) }

        val log = DiagnosticLog.current.readAll()
        assertEquals(log, 1, log.split("stored conversation").size - 1)
        assertFalse(log, "starting it again" in log)
        assertFalse(SECRET_TEXT in log)
    }

    @Test
    fun whatCanNotBeDismissedIsLeftAlone() {
        setLevel(CHAT, Filtered)
        setLevel(NEWS, Ignored)
        connect()

        post(notification(CHAT, 1, flags = Notification.FLAG_ONGOING_EVENT))
        post(notification(NEWS, 2, flags = Notification.FLAG_NO_CLEAR))
        post(notification(CHAT, 3))

        await("the last one was not removed") { 3 !in panel() }
        assertEquals(setOf(1, 2), panel())
        assertEquals(1, stored().size)
    }

    private fun summary(packageName: String, id: Int, title: String = "Summary", flags: Int = 0): Posted =
        notification(packageName, id, title, flags = flags or Notification.FLAG_GROUP_SUMMARY, group = GROUP)

    private fun member(id: Int, title: String = "One message", flags: Int = 0): Posted =
        notification(CHAT, id, title, flags = flags, group = GROUP)

    /** Takes [posted] off the panel as Android does, telling the service. */
    private fun withdraw(posted: StatusBarNotification) {
        service.cancelNotification(posted.key)
        service.onNotificationRemoved(posted)
    }

    private fun goesBy(millis: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
    }

    /** Lets the wait before taking a group off the panel go by. */
    private fun groupWaitGoesBy() = goesBy(GROUP_WAIT_MS)

    /** Waits until those titled [titles] are stored, without letting time go by. */
    private fun awaitStored(vararg titles: String) =
        await("${titles.toList()} were not stored") { stored().map { it.title }.containsAll(titles.toList()) }

    @Test
    fun theLogSaysHowLongEachOneStayedInThePanel() {
        setLevel(CHAT, Filtered)
        connect()

        post(summary(CHAT, 1))
        groupWaitGoesBy()

        await("how long it stayed was not logged") {
            Regex("level filtered, group summary: stored and removed after \\d+ ms").containsMatchIn(DiagnosticLog.current.readAll())
        }
    }

    @Test
    fun aGroupSummaryIsRemovedAfterItsGroupAndNotStored() {
        setLevel(CHAT, Filtered)
        connect()

        post(summary(CHAT, 1))
        assertEquals(setOf(1), panel())
        post(member(2))
        awaitStored("One message")
        groupWaitGoesBy()

        await("they were not removed") { panel().isEmpty() }
        assertEquals(listOf("One message"), stored().map { it.title })
    }

    @Test
    fun aSummaryThatComesAfterItsGroupIsNotStored() {
        setLevel(CHAT, Filtered)
        connect()

        post(member(2))
        post(summary(CHAT, 1))
        awaitStored("One message")
        assertEquals("they did not wait", setOf(1, 2), panel())
        groupWaitGoesBy()

        await("they were not removed at once") { panel().isEmpty() }
        assertEquals(listOf("One message"), stored().map { it.title })
    }

    @Test
    fun aBurstLeavesAllAtOnceAfterTheLastOfIt() {
        setLevel(CHAT, Filtered)
        connect()
        val ids = (2..6).toList()

        post(summary(CHAT, 1))
        ids.forEach { id ->
            goesBy(STEP_MS)
            post(member(id, title = "Message $id"))
        }
        awaitStored(*ids.map { "Message $it" }.toTypedArray())
        goesBy(STEP_MS)
        assertEquals("they left while more were coming", (1..6).toSet(), panel())
        goesBy(REST_MS)

        await("they were not removed") { panel().isEmpty() }
        assertEquals(ids.map { "Message $it" }.toSet(), stored().map { it.title }.toSet())
    }

    @Test
    fun aSecondMessageInAKnownGroupLeavesWithTheUpdatedSummary() {
        setLevel(CHAT, Filtered)
        connect()
        val first = post(member(2, title = "First"))
        val oldSummary = post(summary(CHAT, 1))
        awaitStored("First")
        groupWaitGoesBy()
        await("the first ones were not removed") { panel().isEmpty() }
        service.onNotificationRemoved(first)
        service.onNotificationRemoved(oldSummary)

        post(member(3, title = "Second"))
        post(summary(CHAT, 1))
        awaitStored("First", "Second")
        groupWaitGoesBy()

        await("the second ones were not removed") { panel().isEmpty() }
        assertEquals(setOf("First", "Second"), stored().map { it.title }.toSet())
    }

    @Test
    fun aMessageThatArrivesDuringTheWaitStartsItAgain() {
        setLevel(CHAT, Filtered)
        connect()
        post(summary(CHAT, 1))
        goesBy(STEP_MS)

        post(member(2))
        awaitStored("One message")
        goesBy(STEP_MS)
        assertEquals("the wait did not start again", setOf(1, 2), panel())
        goesBy(REST_MS)

        await("they were not removed") { panel().isEmpty() }
        assertEquals(listOf("One message"), stored().map { it.title })
    }

    @Test
    fun aMessageThatCanNotBeStoredStaysAndSoDoesItsSummary() {
        setLevel(CHAT, Filtered)
        connect()
        SytDatabase.open(app).run {
            openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER no_insert BEFORE INSERT ON filtered_notifications WHEN NEW.title = 'Unlucky' " +
                    "BEGIN SELECT RAISE(ABORT, 'no'); END",
            )
            close()
        }

        post(member(2, title = "Unlucky"))
        post(member(3))
        post(summary(CHAT, 1))
        await("the failure was not logged") { "could not be stored" in DiagnosticLog.current.readAll() }
        awaitStored("One message")
        goesBy(GROUP_WAIT_MS * 10)

        await("the stored one was not removed") { 3 !in panel() }
        assertEquals(setOf(1, 2), panel())
    }

    @Test
    fun aSummaryLeftForItsGroupGoesAfterTheWaitOnceTheLastOfItLeaves() {
        setLevel(CHAT, Filtered)
        connect()
        val ongoing = post(member(1, flags = Notification.FLAG_ONGOING_EVENT))
        post(summary(CHAT, 2))
        groupWaitGoesBy()
        assertEquals(setOf(1, 2), panel())

        withdraw(ongoing)
        assertEquals("it did not wait for what may take its place", setOf(2), panel())
        goesBy(STEP_MS)
        post(member(3))
        awaitStored("One message")
        groupWaitGoesBy()

        await("they were not removed") { panel().isEmpty() }
        assertEquals(listOf("One message"), stored().map { it.title })
    }

    @Test
    fun aRemovalDoesNotStartTheWaitAgain() {
        setLevel(CHAT, Filtered)
        connect()
        val ongoing = post(member(1, flags = Notification.FLAG_ONGOING_EVENT))
        post(summary(CHAT, 2))
        goesBy(STEP_MS)

        withdraw(ongoing)
        assertEquals("the summary did not wait", setOf(2), panel())
        goesBy(REST_MS)

        await("the wait started again") { panel().isEmpty() }
    }

    @Test
    fun whatStaysDoesNotPostponeWhatLeaves() {
        setLevel(CHAT, Filtered)
        connect()
        post(member(2))
        post(summary(CHAT, 3))
        awaitStored("One message")
        goesBy(STEP_MS)

        post(member(1, title = "Playing", flags = Notification.FLAG_ONGOING_EVENT))
        goesBy(REST_MS)

        await("the message waited again") { panel() == setOf(1, 3) }
    }

    /** Makes storing what is titled "Unlucky" fail. */
    private fun failStoringUnlucky() {
        SytDatabase.open(app).run {
            openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER no_insert BEFORE INSERT ON filtered_notifications WHEN NEW.title = 'Unlucky' " +
                    "BEGIN SELECT RAISE(ABORT, 'no'); END",
            )
            close()
        }
    }

    private fun awaitTheFailure() =
        await("the failure was not logged") { "could not be stored" in DiagnosticLog.current.readAll() }

    @Test
    fun anUpdateThatCanNotBeStoredIsNotRemovedByTheVersionBeingStored() {
        setLevel(CHAT, Filtered)
        connect()
        failStoringUnlucky()

        post(notification(CHAT, 1, title = "First"))
        post(notification(CHAT, 1, title = "Unlucky"))
        awaitTheFailure()
        goesBy(GROUP_WAIT_MS * 10)

        assertEquals(setOf(1), panel())
    }

    @Test
    fun anUpdateOfAGroupThatCanNotBeStoredIsNotRemovedByTheVersionBeingStored() {
        setLevel(CHAT, Filtered)
        connect()
        failStoringUnlucky()

        post(member(1, title = "First"))
        post(member(1, title = "Unlucky"))
        awaitTheFailure()
        goesBy(GROUP_WAIT_MS * 10)

        assertEquals(setOf(1), panel())
    }

    @Test
    fun aLevelThatGoesFromIgnoredToFilteredDuringAStoreDoesNotDiscardUnsaved() {
        setLevel(CHAT, Filtered)
        setLevel(NEWS, Ignored)
        connect()
        failStoringUnlucky()
        shadowOf(Looper.getMainLooper()).idle()
        setLevel(NEWS, Filtered)
        // The new levels wait in the main looper, ahead of the end of the store that starts now.
        awaitUntil("the new levels did not arrive") { !shadowOf(Looper.getMainLooper()).isIdle }

        post(notification(CHAT, 1))
        post(notification(NEWS, 2, title = "Unlucky"))
        awaitTheFailure()
        goesBy(GROUP_WAIT_MS * 10)

        await("the stored one was not removed") { 1 !in panel() }
        assertEquals(setOf(2), panel())
    }

    @Test
    fun oneWithdrawnDuringTheWaitIsNotLoggedAsRemoved() {
        setLevel(CHAT, Filtered)
        connect()
        val message = post(member(2))
        awaitStored("One message")

        withdraw(message)
        groupWaitGoesBy()

        assertFalse("$CHAT, level filtered: stored and removed" in DiagnosticLog.current.readAll())
    }

    @Test
    fun aGroupWhoseSummaryGoesWhileItsAppIsNormalStartsOver() {
        setLevel(CHAT, Filtered)
        connect()
        val message = post(member(2))
        val old = post(summary(CHAT, 1))
        awaitStored("One message")
        groupWaitGoesBy()
        await("they were not removed") { panel().isEmpty() }

        setLevel(CHAT, Normal)
        setLevel("com.example.later", Ignored)
        show(notification("com.example.later", 98))
        await("the levels were not read again") { 98 !in panel() }
        service.onNotificationRemoved(message)
        service.onNotificationRemoved(old)
        setLevel(CHAT, Filtered)
        setLevel("com.example.last", Ignored)
        show(notification("com.example.last", 97))
        await("the levels were not read once more") { 97 !in panel() }

        post(summary(CHAT, 3, title = "Alone"))
        groupWaitGoesBy()

        await("the lone summary was not stored") { "Alone" in stored().map { it.title } }
    }

    @Test
    fun connectingAgainForgetsTheGroups() {
        setLevel(CHAT, Filtered)
        connect()
        post(member(2))
        awaitStored("One message")
        groupWaitGoesBy()
        await("it was not removed") { panel().isEmpty() }

        service.onListenerConnected()
        setLevel("com.example.later", Ignored)
        show(notification("com.example.later", 98))
        await("the levels were not read again") { 98 !in panel() }
        post(summary(CHAT, 3, title = "Alone"))
        groupWaitGoesBy()

        await("the lone summary was not stored") { "Alone" in stored().map { it.title } }
    }

    @Test
    fun theLogSaysHowFarApartTheArrivalsOfAGroupAre() {
        setLevel(CHAT, Filtered)
        connect()

        post(summary(CHAT, 1))
        goesBy(STEP_MS)
        post(member(2))

        await("the arrivals were not logged") {
            val log = DiagnosticLog.current.readAll()
            "level filtered, group summary: arrived in its group, first" in log &&
                "level filtered: arrived in its group, $STEP_MS ms after the previous one" in log
        }
    }

    @Test
    fun whatIsNotInAGroupLeavesAtOnce() {
        setLevel(CHAT, Filtered)
        connect()

        post(notification(CHAT, 1))

        await("it waited") { panel().isEmpty() }
    }

    @Test
    fun anAppSetToNormalDuringTheWaitKeepsItsGroup() {
        setLevel(CHAT, Filtered)
        connect()
        post(member(2))
        post(summary(CHAT, 1))
        awaitStored("One message")

        setLevel(CHAT, Normal)
        // Once this one goes, the listener has read the new level.
        setLevel("com.example.later", Ignored)
        show(notification("com.example.later", 98))
        await("the levels were not read again") { 98 !in panel() }
        goesBy(GROUP_WAIT_MS * 10)

        assertEquals(setOf(1, 2), panel())
    }

    @Test
    fun aGroupSummaryStaysWhileSomeOfItsGroupIsInThePanel() {
        setLevel(CHAT, Filtered)
        connect()

        val ongoing = post(member(1, flags = Notification.FLAG_ONGOING_EVENT))
        post(summary(CHAT, 2))
        groupWaitGoesBy()
        assertEquals(setOf(1, 2), panel())

        withdraw(ongoing)
        groupWaitGoesBy()

        await("the summary was not removed") { panel().isEmpty() }
        assertTrue(stored().isEmpty())
    }

    @Test
    fun aSummaryWithNothingElseInItsGroupIsStoredLikeAnyOther() {
        setLevel(CHAT, Filtered)
        connect()

        val alone = post(summary(CHAT, 1, title = "Only one"))
        groupWaitGoesBy()
        await("it was not removed") { panel().isEmpty() && stored().map { it.title } == listOf("Only one") }

        // Once its summary is gone, the group starts over.
        service.onNotificationRemoved(alone)
        val message = post(member(2))
        awaitStored("One message")
        groupWaitGoesBy()
        await("the message was not removed") { panel().isEmpty() }
        service.onNotificationRemoved(message)
        val second = post(summary(CHAT, 3))
        groupWaitGoesBy()
        await("the second summary was not removed") { panel().isEmpty() }
        service.onNotificationRemoved(second)
        post(summary(CHAT, 4, title = "Alone again"))
        groupWaitGoesBy()

        await("the lone summary was not stored") { "Alone again" in stored().map { it.title } }
        assertEquals(setOf("Only one", "One message", "Alone again"), stored().map { it.title }.toSet())
    }

    @Test
    fun contentThatCanNotBeReadStaysInThePanelAndOnlyAppAndKindAreLogged() {
        setLevel(CHAT, Filtered)
        connect()
        val broken = notification(CHAT, 1)
        broken.notification.extras.putCharSequence(Notification.EXTRA_TITLE, Unreadable())

        post(broken)
        post(notification(CHAT, 2))

        await("the readable one was not removed") { 2 !in panel() }
        assertEquals(setOf(1), panel())
        assertEquals(1, stored().size)
        val log = DiagnosticLog.current.readAll()
        assertTrue(log.contains("Notification of $CHAT, level filtered: could not be read (BadParcelableException)"))
        assertFalse(log.contains(SECRET_TEXT))
    }

    @Test
    @Config(shadows = [RevokedAccessShadow::class])
    fun losingTheAccessHalfWayDoesNotCrash() {
        setLevel(CHAT, Ignored)
        val message = show(notification(CHAT, 1))
        (shadowOf(service) as RevokedAccessShadow).isRevoked = true
        service.onListenerConnected()
        await("the levels were not read") { "Notification access lost" in DiagnosticLog.current.readAll() }

        service.onNotificationPosted(message)

        await("the failed removal was not logged") {
            "Notification of $CHAT, level ignored: not removed, access lost" in DiagnosticLog.current.readAll()
        }
    }

    @Test
    fun theLinesAreStoredRatherThanTheTextThatCountsThem() {
        val built = Notification.Builder(app, "channel")
            .setContentText("2 new messages")
            .setStyle(Notification.InboxStyle().addLine("Ana: hi").addLine("Leo: bye"))
            .build()

        assertEquals("Ana: hi\nLeo: bye", built.bodyText())
    }

    @Test
    fun theExpiredOnesAreDeletedWhenItConnects() {
        runBlocking {
            val postedAt = app.clock.instant().toEpochMilli()
            app.notificationRepository.saveFiltered(FilteredNotificationEntity("old", CHAT, "Old", "", postedAt, postedAt))
        }
        app.clock.set(app.clock.instant().plus(Duration.ofDays(7)))

        service.onListenerConnected()

        await("the expired one was not deleted") { stored().isEmpty() }
    }

    @Test
    fun oneThatWasAlreadyOlderThanTheRetentionIsKeptFromWhenItIsStored() {
        val posted = notification(CHAT, 1)
        posted.notification.`when` = app.clock.instant().minus(Duration.ofDays(30)).toEpochMilli()
        show(posted)
        setLevel(CHAT, Filtered)

        connect()

        await("it was not taken off the panel") { panel().isEmpty() }
        assertEquals(1, stored().size)
    }

    @Test
    fun aFailureDeletingTheExpiredDoesNotCountAsNotStored() {
        runBlocking {
            val postedAt = app.clock.instant().toEpochMilli()
            app.notificationRepository.saveFiltered(FilteredNotificationEntity("old", CHAT, "Old", "", postedAt, postedAt))
        }
        app.clock.set(app.clock.instant().plus(Duration.ofDays(7)))
        SytDatabase.open(app).run {
            openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER no_delete BEFORE DELETE ON filtered_notifications BEGIN SELECT RAISE(ABORT, 'no'); END",
            )
            close()
        }
        setLevel(CHAT, Filtered)
        connect()

        post(notification(CHAT, 1, text = "new"))

        await("it was not taken off the panel") { panel().isEmpty() }
        assertTrue(stored().any { it.text == "new" })
        val log = DiagnosticLog.current.readAll()
        assertTrue("Could not delete the expired notifications" in log)
        assertFalse("could not be stored" in log)
    }

    @Test
    fun whatOpensItIsKeptWithWhatIsStored() {
        setLevel(CHAT, Filtered)
        connect()
        val link = PendingIntent.getActivity(app, 0, Intent(Intent.ACTION_VIEW), PendingIntent.FLAG_IMMUTABLE)
        val posted = notification(CHAT, 1)
        posted.notification.contentIntent = link

        val key = post(posted).key

        await("it was not stored") { stored().size == 1 && app.notificationRepository.linkOf(key) == link }
    }

    @Test
    fun anUpdateReplacesWhatWasStored() {
        setLevel(CHAT, Filtered)
        connect()

        post(notification(CHAT, 1, text = "one"))
        post(notification(CHAT, 1, text = "two"))

        await("the update was not stored") { stored().map { it.text } == listOf("two") && panel().isEmpty() }
    }

    private class Sent(val sender: String?, val text: String, val minute: Long)

    /** A chat notification as messaging apps post it, with plain text that only says the last of its messages. */
    private fun chat(vararg messages: Sent, isGroup: Boolean = false): Posted {
        val style = Notification.MessagingStyle(Person.Builder().setName("Me").build()).setGroupConversation(isGroup)
        messages.forEach { sent ->
            val sender = sent.sender?.let { Person.Builder().setName(it).build() }
            style.addMessage(sent.text, app.clock.instant().toEpochMilli() + sent.minute * 60_000, sender)
        }
        val built = Notification.Builder(app, "channel").setStyle(style).setContentTitle("Ana")
            .setContentText(messages.last().text)
            .setWhen(app.clock.instant().toEpochMilli())
            .build()
        return Posted(CHAT, 1, built)
    }

    /** Posts [posted] and waits until it is stored and off the panel. */
    private fun postAndAwait(posted: Posted, text: String) {
        post(posted)
        await("\"$text\" was not stored, but ${stored().map { it.text }}") {
            panel().isEmpty() && stored().map { it.text } == listOf(text)
        }
    }

    @Test
    fun anUpdateWithOnlyTheNewMessageAddsIt() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Ana", "one", 0)), "one")
        postAndAwait(chat(Sent("Ana", "two", 1)), "one\ntwo")
        postAndAwait(chat(Sent("Ana", "three", 2)), "one\ntwo\nthree")
    }

    @Test
    fun anUpdateThatResendsTheConversationDoesNotDuplicateIt() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Ana", "ok", 0)), "ok")
        postAndAwait(chat(Sent("Ana", "ok", 0), Sent("Ana", "ok", 1)), "ok\nok")
        postAndAwait(chat(Sent("Ana", "ok", 0), Sent("Ana", "ok", 1), Sent("Ana", "bye", 2)), "ok\nok\nbye")
    }

    @Test
    fun aGroupChatSaysWhoWroteEachMessage() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Ana", "hi", 0), isGroup = true), "Ana: hi")
        postAndAwait(chat(Sent("Leo", "hey", 1), Sent(null, "yo", 2), isGroup = true), "Ana: hi\nLeo: hey\nMe: yo")
    }

    @Test
    fun aMessageWithoutTextSaysSo() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Ana", "", 0)), "(mensaje sin texto)")
    }

    @Test
    fun anExpiredConversationIsNotBroughtBack() {
        setLevel(CHAT, Filtered)
        connect()
        postAndAwait(chat(Sent("Ana", "old", 0)), "old")
        app.clock.set(app.clock.instant().plus(Duration.ofDays(7)))

        postAndAwait(chat(Sent("Ana", "new", 1)), "new")
    }

    @Test
    fun whoWroteAndWhatIsNeverLogged() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Secret sender", SECRET_TEXT, 0), isGroup = true), "Secret sender: $SECRET_TEXT")
        await("it was not logged") { "stored and removed" in DiagnosticLog.current.readAll() }

        val log = DiagnosticLog.current.readAll()
        assertFalse("Secret" in log)
    }

    @Test
    fun anUpdateWithoutMessagesDoesNotReplaceAConversation() {
        setLevel(CHAT, Filtered)
        connect()

        postAndAwait(chat(Sent("Ana", "one", 0)), "one")
        postAndAwait(notification(CHAT, 1, text = "missed call"), "one\nmissed call")
    }

    @Test
    fun whatWasAlreadyThereIsProcessedWhenItConnectsAndWhenALevelChanges() {
        setLevel(CHAT, Filtered)
        show(notification(CHAT, 1))
        show(notification(NEWS, 2))

        service.onListenerConnected()

        await("the one already there was not removed") { panel() == setOf(2) }
        assertEquals(1, stored().size)

        setLevel(NEWS, Ignored)

        await("the one of the new level was not removed") { panel().isEmpty() }
        assertEquals(1, stored().size)
    }

    @Test
    fun theLogSaysAppLevelAndResultButNeverTitleOrText() {
        setLevel(CHAT, Filtered)
        setLevel(NEWS, Ignored)
        connect()

        post(notification(CHAT, 1))
        post(notification(NEWS, 2))
        post(notification(CHAT, 3, flags = Notification.FLAG_ONGOING_EVENT))
        await("they were not removed") { panel() == setOf(3) }

        val log = DiagnosticLog.current.readAll()
        assertTrue(log.contains("Notification of $CHAT, level filtered: stored and removed"))
        assertTrue(log.contains("Notification of $NEWS, level ignored: removed"))
        assertTrue(log.contains("Notification of $CHAT, level filtered: left"))
        assertFalse(log.contains(SECRET_TITLE))
        assertFalse(log.contains(SECRET_TEXT))
        assertFalse(stored().toString().contains("Secret"))
    }

    @Test
    fun itTellsTheAppWhetherItIsConnected() {
        service.onListenerConnected()
        assertTrue(app.isNotificationListenerConnected)

        service.onListenerDisconnected()

        assertFalse(app.isNotificationListenerConnected)
    }

    @Test
    fun aStyleWithOnlyMessagesGivesThemAll() {
        val person = android.app.Person.Builder().setName("Ana").build()
        val style = Notification.MessagingStyle(person).addMessage("first", 1, person).addMessage("last", 2, person)
        val built = Notification.Builder(app, "channel").setStyle(style).build()
        built.extras.remove(Notification.EXTRA_TEXT)

        assertEquals(listOf("first", "last"), built.conversationMessages("").map { it.text })
    }

    private fun settingsShowsTheNotice(): Boolean {
        val notice = hasText(app.getString(R.string.settings_notification_access_off))
        return compose.onAllNodes(notice).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun settingsWarnsAboutTheMissingAccessOnlyWhileSomeAppIsNotNormal() {
        setLevel(CHAT, Filtered)

        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.waitUntil(WAIT_MS) { settingsShowsTheNotice() }
            compose.onNode(hasText(app.getString(R.string.settings_notification_access_give))).performScrollTo().performClick()

            val asked = shadowOf(app).nextStartedActivity
            assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, asked.action)

            setLevel(CHAT, Normal)
            compose.waitUntil(WAIT_MS) { !settingsShowsTheNotice() }
        }
    }

    @Test
    fun thereIsNoNoticeWithTheAccessGiven() {
        setLevel(CHAT, Filtered)
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, NotificationService::class.java), true)

        assertFalse(Notice.NotificationAccessOff in pendingNotices(app, DiagnosticLog.current, NotificationLevels(mapOf(Target.App(CHAT) to Filtered))))
    }

    @Test
    fun theNoticeOfTheMissingAccessShowsOnceTheInitialChoiceIsMade() {
        assertFalse(Notice.NotificationAccessOff in pendingNotices(app, DiagnosticLog.current, NotificationLevels()))

        confirm()

        val levels = runBlocking { app.notificationRepository.levels.first() }
        assertTrue(Notice.NotificationAccessOff in pendingNotices(app, DiagnosticLog.current, levels))
    }

    @Test
    fun theLauncherWarnsAboutTheMissingAccess() {
        setLevel(CHAT, Ignored)

        ActivityScenario.launch(LauncherActivity::class.java).use {
            val notice = hasText(app.getString(R.string.launcher_notice_notification_access_off))
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(notice).fetchSemanticsNodes().isNotEmpty() }
        }
    }
}
