package tomatorivera.syt.launcher

import android.content.Intent
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tomatorivera.syt.launcher.data.FilteredNotificationEntity
import tomatorivera.syt.launcher.data.NotificationRepository
import tomatorivera.syt.launcher.data.SytDatabase
import tomatorivera.syt.launcher.rules.ConversationMessage

private const val INSTAGRAM = "com.instagram.android"
private const val X = "com.twitter.android"

/** The first page of the launcher, left of the home page. The clock of [TestSytApplication] starts at 10:00 on 2026-12-15, in UTC. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h1600dp")
class FilteredNotificationsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()
    private var scenario: ActivityScenario<LauncherActivity>? = null

    @Before
    fun use24Hours() {
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "24")
    }

    @After
    fun close() {
        scenario?.close()
    }

    private fun save(key: String, packageName: String, title: String, text: String, age: Duration = Duration.ZERO) =
        runBlocking {
            val postedAt = app.clock.instant().minus(age).toEpochMilli()
            app.notificationRepository.saveFiltered(FilteredNotificationEntity(key, packageName, title, text, postedAt, postedAt))
        }

    private fun stored(): List<String> =
        runBlocking { app.notificationRepository.filtered(Instant.EPOCH).first().map { it.title } }

    private fun open() {
        scenario = ActivityScenario.launch(LauncherActivity::class.java)
    }

    /** Towards the filtered notifications, which are left of the home page. */
    private fun swipeToFiltered() {
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeRight() }
        compose.waitForIdle()
    }

    private fun openList() {
        open()
        swipeToFiltered()
    }

    private fun shows(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String) = compose.waitUntil("$text to show", 5_000) { shows(text) }

    private fun waitForNoText(text: String) = compose.waitUntil("$text to go", 5_000) { !shows(text) }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun minuteGoesBy() {
        app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun theyShowNewestFirstWithAppTitleTextAndTime() {
        save("a", X, "Older title", "Older text", age = Duration.ofDays(1))
        save("b", INSTAGRAM, "Newer title", "Newer text", age = Duration.ofMinutes(5))

        openList()

        waitForText("Newer title")
        listOf("Instagram, 09:55", "Newer text", "Older title", "Older text").forEach { waitForText(it) }
        assertTrue(shows("X, 14 dic, 10:00") || shows("X, Dec 14, 10:00"))
        assertTrue(top("Newer title") < top("Older title"))
    }

    @Test
    fun anAppThatIsNotInstalledShowsItsPackage() {
        save("a", "com.example.gone", "Title", "Text")

        openList()

        compose.waitUntil(5_000) { compose.onAllNodes(hasText("com.example.gone, ", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun oneWithNeitherTitleNorTextSaysSo() {
        save("a", INSTAGRAM, "", "")

        openList()

        waitForText("Sin texto.")
    }

    @Test
    fun oneIsDiscarded() {
        save("a", INSTAGRAM, "Stays", "one", age = Duration.ofMinutes(1))
        save("b", INSTAGRAM, "Goes", "two")
        openList()
        waitForText("Goes")

        compose.onAllNodesWithContentDescription("Descartar la notificación de Instagram").onFirst().performClick()

        waitForNoText("Goes")
        assertEquals(listOf("Stays"), stored())
    }

    @Test
    fun allAreDiscardedOnlyAfterConfirming() {
        save("a", INSTAGRAM, "First", "one")
        save("b", X, "Second", "two")
        openList()
        waitForText("First")

        compose.onNodeWithContentDescription("Descartar todas").performClick()
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(2, stored().size)

        compose.onNodeWithContentDescription("Descartar todas").performClick()
        compose.onNodeWithText("Descartar todas").performClick()

        waitForText("No hay notificaciones filtradas.")
        assertTrue(stored().isEmpty())
    }

    @Test
    fun withNoneTheListSaysSo() {
        openList()

        waitForText("No hay notificaciones filtradas.")
    }

    @Test
    fun theExpiredOnesAreDeletedWhenThePageIsShownAndNotBefore() {
        save("a", INSTAGRAM, "Old", "one")
        app.clock.set(app.clock.instant().plus(Duration.ofDays(7)))
        open()
        assertEquals("read before its page was shown", listOf("Old"), stored())

        swipeToFiltered()

        waitForText("No hay notificaciones filtradas.")
        assertTrue(stored().isEmpty())
    }

    @Test
    fun theFilteredOnesAreLeftOfTheHomePageAndAllAppsRightOfIt() {
        open()
        swipeToFiltered()
        waitForText("No hay notificaciones filtradas.")

        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { !shows("No hay notificaciones filtradas.") }
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { swipeLeft() }

        waitForText("Instagram")
    }

    @Test
    fun oneThatExpiresWithThePageOpenLeavesTheList() {
        save("a", INSTAGRAM, "Soon", "one", age = Duration.ofDays(7).minusMinutes(1))
        openList()
        waitForText("Soon")

        app.clock.set(app.clock.instant().plusSeconds(60))
        minuteGoesBy()

        waitForNoText("Soon")
    }

    @Test
    fun discardingAllKeepsWhatArrivedWithTheConfirmationOpen() {
        save("a", INSTAGRAM, "Listed", "one")
        save("u", INSTAGRAM, "Before the update", "two")
        openList()
        waitForText("Listed")
        compose.onNodeWithContentDescription("Descartar todas").performClick()
        app.clock.set(app.clock.instant().plusSeconds(1))
        save("u", INSTAGRAM, "Updated", "three")
        save("b", INSTAGRAM, "Arrived", "four")
        waitForText("Arrived")

        compose.onNodeWithText("Descartar todas").performClick()

        waitForNoText("Listed")
        assertEquals(setOf("Updated", "Arrived"), stored().toSet())
    }

    @Test
    fun theNameOfAnAppWithoutAnIconIsLookedUpOnce() {
        save("a", "com.example.hidden", "Title", "Text")
        val lookedUp = AtomicInteger()
        val ticks = MutableSharedFlow<Unit>(replay = 1)
        ticks.tryEmit(Unit)
        val viewModel = FilteredNotificationsViewModel(
            repository = app.notificationRepository,
            apps = MutableStateFlow(emptyList()),
            labelOf = { lookedUp.incrementAndGet(); "Hidden" },
            retentionDays = { app.notificationRetention.days },
            clock = app.clock,
            minuteTicks = ticks,
            is24HourFormat = { true },
            isFree = { true },
        )
        val observing = CoroutineScope(Dispatchers.Main).launch { viewModel.observe() }
        try {
            awaitList(viewModel, 1)
            save("b", "com.example.hidden", "Another", "Text")
            ticks.tryEmit(Unit)
            awaitList(viewModel, 2)

            assertEquals(1, lookedUp.get())
        } finally {
            observing.cancel()
        }
    }

    private fun awaitList(viewModel: FilteredNotificationsViewModel, size: Int) = awaitUntil("the list") {
        shadowOf(Looper.getMainLooper()).idle()
        viewModel.items?.size == size
    }

    @Test
    fun theRetentionIsNotFirstReadOnTheMainThread() {
        var readOnMain: Boolean? = null
        val database = SytDatabase.open(app)
        val repository = NotificationRepository(database.notificationDao(), app.clock) {
            readOnMain = Looper.getMainLooper().isCurrentThread
            7
        }

        runBlocking { repository.purgeExpired() }

        assertEquals(false, readOnMain)
        database.close()
    }

    @Test
    // Only the native graphics lay text out in lines.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everyMessageOfAChatIsShown() {
        val now = app.clock.instant()
        val messages = (1L..20L).map { ConversationMessage(null, "message $it", now.plusSeconds(it)) }
        runBlocking {
            val notification = FilteredNotificationEntity("a", INSTAGRAM, "Ana", "", now.toEpochMilli(), now.toEpochMilli())
            app.notificationRepository.savePosted(notification, messages)
        }

        openList()

        waitForText("Ana")
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("message 1\n", substring = true, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(20, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(19))
    }

    @Test
    fun discardingOneDoesNotDeleteWhatArrivedSinceItWasShown() {
        save("a", INSTAGRAM, "Title", "one")
        val shown = app.clock.instant().toEpochMilli()
        app.clock.set(app.clock.instant().plusSeconds(1))
        save("a", INSTAGRAM, "Title", "two")

        val item = FilteredItem("a", INSTAGRAM, "Instagram", "Title", "one", "10:00", false, shown, app = null)
        val discarding = app.filteredNotificationsViewModel().discard(item)
        awaitUntil("the discard") {
            shadowOf(Looper.getMainLooper()).idle()
            discarding.isCompleted
        }

        assertEquals(listOf("Title"), stored())
    }

    @Test
    fun aShorterRetentionAppliesAtOnce() {
        save("a", INSTAGRAM, "Two days old", "one", age = Duration.ofDays(2))
        openList()
        waitForText("Two days old")

        app.notificationRetention.setDays(1)

        waitForNoText("Two days old")
    }

    @Test
    fun savingOneDeletesTheExpired() {
        save("a", INSTAGRAM, "Old", "one")
        app.clock.set(app.clock.instant().plus(Duration.ofDays(7)))

        save("b", INSTAGRAM, "New", "two")

        assertEquals(listOf("New"), stored())
    }

    @Test
    fun theRetentionIsChosenInSettings() {
        ActivityScenario.launch(SettingsActivity::class.java).use {
            compose.onNodeWithText("Borrar filtradas").performScrollTo().performClick()
            compose.onNodeWithText("14 días").performClick()
            compose.waitForIdle()
        }

        assertEquals(14, app.notificationRetention.days.value)
    }

    @Test
    fun theHomeButtonReturnsFromTheList() {
        save("a", INSTAGRAM, "Title", "Text")
        openList()
        waitForText("Title")
        compose.onNodeWithContentDescription("Descartar todas").performClick()

        scenario?.onActivity {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(Intent.ACTION_MAIN))
        }
        compose.waitForIdle()

        waitForNoText("Title")
        waitForNoText("¿Descartar todas las notificaciones filtradas?")
        assertEquals(listOf("Title"), stored())
    }

    @Test
    fun aChatSaysWhoWroteEachMessageOnItsOwnLine() {
        val now = app.clock.instant()
        val messages = listOf(
            ConversationMessage("Nico", "Llevo el carbón", now.plusSeconds(1)),
            ConversationMessage("Juli", "Yo la ensalada", now.plusSeconds(2)),
        )
        runBlocking {
            val notification = FilteredNotificationEntity("a", INSTAGRAM, "Asado", "", now.toEpochMilli(), now.toEpochMilli())
            app.notificationRepository.savePosted(notification, messages)
        }

        openList()

        waitForText("Nico Llevo el carbón\nJuli Yo la ensalada")
    }
}
