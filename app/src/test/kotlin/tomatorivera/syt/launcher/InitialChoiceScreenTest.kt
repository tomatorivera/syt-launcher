package tomatorivera.syt.launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTelephony
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.ui.SEARCH_FIELD_TAG
import tomatorivera.syt.launcher.rules.NotificationLevel.Filtered
import tomatorivera.syt.launcher.rules.NotificationLevel.Ignored
import tomatorivera.syt.launcher.rules.NotificationLevel.Normal
import tomatorivera.syt.launcher.rules.SetNotificationLevel
import tomatorivera.syt.launcher.rules.Target

private const val WAIT_MS = 10_000L
private const val PHONE = "com.example.phone"
private const val MESSAGES = "com.example.messages"
private const val CLOCK = "com.example.clock"
private const val SETTINGS = "com.android.settings"
private const val CHAT = "com.instagram.android"
private const val NEWS = "com.twitter.android"

private val app get() = ApplicationProvider.getApplicationContext<TestSytApplication>()

private fun level(packageName: String) =
    runBlocking { app.notificationRepository.levels.first().of(Target.App(packageName)) }

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class, qualifiers = "w400dp-h1600dp")
class InitialChoiceScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun essentialAppsAndClock() {
        app.apps = app.apps + listOf(
            InstalledApp(PHONE, "Phone", "$PHONE.Main"),
            InstalledApp(MESSAGES, "Messages", "$MESSAGES.Main"),
            InstalledApp(CLOCK, "Clock", "$CLOCK.Main"),
            InstalledApp(SETTINGS, "Settings", "$SETTINGS.Main"),
        )
        val settings = ComponentName(SETTINGS, "$SETTINGS.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(settings)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            settings,
            IntentFilter(Settings.ACTION_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
        shadowOf(app.getSystemService(TelecomManager::class.java)).setDefaultDialer(PHONE)
        ShadowTelephony.ShadowSms.setDefaultSmsPackage(MESSAGES)
        val alarms = ComponentName(CLOCK, "$CLOCK.Alarms")
        shadowOf(app.packageManager).addActivityIfNotPresent(alarms)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            alarms,
            IntentFilter(AlarmClock.ACTION_SHOW_ALARMS).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
    }

    private fun waitFor(text: String) =
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun confirmAndWait() {
        click(app.getString(R.string.choice_confirm))
        awaitUntil("the choice was not stored") {
            shadowOf(Looper.getMainLooper()).idle()
            runBlocking { app.notificationRepository.levels.first().isInitialChoiceMade }
        }
    }

    @Test
    fun comesWithPhoneMessagesSettingsAndClockMarkedAndAppliesWhatIsLeftMarked() {
        ActivityScenario.launch(InitialChoiceActivity::class.java).use {
            waitFor("Clock")
            compose.onNodeWithText("Phone").assertIsOn()
            compose.onNodeWithText("Messages").assertIsOn()
            compose.onNodeWithText("Clock").assertIsOn()
            compose.onNodeWithText("Settings").assertIsOn()
            compose.onNodeWithText("Instagram").assertIsOff()
            val ownLabel = TestSytApplication.FAKE_APPS.single { it.packageName == app.packageName }.label
            compose.onNodeWithText(ownLabel).assertDoesNotExist()

            click("Clock")
            click("Instagram")
            confirmAndWait()
        }

        assertEquals(
            listOf(Normal, Normal, Filtered, Normal, Filtered),
            listOf(PHONE, MESSAGES, CLOCK, CHAT, NEWS).map(::level),
        )
    }

    @Test
    fun theSearchNarrowsTheAppsAndKeepsWhatIsMarked() {
        ActivityScenario.launch(InitialChoiceActivity::class.java).use {
            waitFor("Clock")
            click("Instagram")

            compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("CLÓCK")
            compose.onNodeWithText("Clock").assertIsOn()
            compose.onNodeWithText("Instagram").assertDoesNotExist()
            compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("nothing like this")
            waitFor("No hay resultados.")

            compose.onNodeWithTag(SEARCH_FIELD_TAG).performTextReplacement("")
            compose.onNodeWithText("Instagram").assertIsOn()
        }
    }

    @Test
    fun whatIsMarkedSurvivesTheProcessBeingClosed() {
        val first = Robolectric.buildActivity(InitialChoiceActivity::class.java).setup()
        waitFor("Clock")
        click("Clock")
        click("Instagram")
        val saved = Bundle()
        first.pause().stop().saveInstanceState(saved).destroy()

        // A new controller has no view model left, as after the process is closed.
        Robolectric.buildActivity(InitialChoiceActivity::class.java).setup(saved).use {
            waitFor("Clock")
            compose.onNodeWithText("Clock").assertIsOff()
            compose.onNodeWithText("Instagram").assertIsOn()
        }
    }

    @Test
    fun anAppWithALevelAlreadyChosenCanNotBeMarked() {
        runBlocking { app.configChanges.submit(SetNotificationLevel(Target.App(NEWS), Ignored)) }

        ActivityScenario.launch(InitialChoiceActivity::class.java).use {
            waitFor("X (Ignorada)")
            compose.onNodeWithText("X (Ignorada)").assertIsNotEnabled().assertIsOff()
            confirmAndWait()
        }

        assertEquals(Ignored, level(NEWS))
    }

    @Test
    fun theLevelsScreenOffersItOnlyUntilItIsMade() {
        val offer = app.getString(R.string.settings_notifications_initial_choice)
        ActivityScenario.launch(NotificationLevelsActivity::class.java).use { scenario ->
            waitFor(offer)
            compose.onNodeWithText(offer).performScrollTo().performClick()
            compose.waitForIdle()
            scenario.onActivity {
                assertEquals(InitialChoiceActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }

            runBlocking { app.configChanges.confirmInitialNotificationChoice(setOf(Target.App(CHAT))) }

            val notifying = hasContentDescription("Normal para Instagram") and isSelected()
            compose.waitUntil(WAIT_MS) { compose.onAllNodes(notifying).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(offer).assertDoesNotExist()
        }
    }

    @Test
    fun theWizardOffersItOnceTheAccessIsGiven() {
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, NotificationService::class.java), true)
        val offer = app.getString(R.string.wizard_choose_apps)

        ActivityScenario.launch(PermissionWizardActivity::class.java).use { scenario ->
            waitFor(app.getString(R.string.permission_accessibility))
            repeat(3) { click(app.getString(R.string.wizard_skip)) }
            waitFor(offer)

            click(offer)

            scenario.onActivity {
                assertEquals(InitialChoiceActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }
            click(app.getString(R.string.wizard_skip))
            waitFor(app.getString(R.string.wizard_done))
        }
    }

    @Test
    fun theLevelsListShowsTheAppsThatNotifyFirst() {
        runBlocking { app.configChanges.confirmInitialNotificationChoice(setOf(Target.App(NEWS))) }

        ActivityScenario.launch(NotificationLevelsActivity::class.java).use {
            waitFor("Clock")
            val top = { label: String -> compose.onNodeWithText(label).getBoundsInRoot().top }
            compose.waitUntil(WAIT_MS) { top("X") < top("chrome") }
        }
    }
}
