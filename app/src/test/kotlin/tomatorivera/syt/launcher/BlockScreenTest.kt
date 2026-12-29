package tomatorivera.syt.launcher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The clock of [TestSytApplication] is fixed at 2026-12-15 10:00. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class BlockScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SytApplication>()

    @Before
    fun installTheBlockedApp() {
        val info = ApplicationInfo().apply {
            packageName = "com.instagram.android"
            nonLocalizedLabel = "Instagram"
        }
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = "com.instagram.android"
            applicationInfo = info
        })
    }

    private fun intent(releasesAt: LocalDateTime?, awaitsDoNotDisturb: Boolean = false) = BlockRequest(
        "com.instagram.android", listOf("Night", "Work"), releasesAt, awaitsDoNotDisturb, SystemClock.uptimeMillis(),
    ).toIntent(app)

    @Test
    fun showsTheTargetTheCausesAndWhenItIsReleased() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0))).use {
            compose.onNodeWithText("Instagram está bloqueada").assertIsDisplayed()
            compose.onNodeWithContentDescription("Causa: Night, Work").assertIsDisplayed()
            compose.onNodeWithContentDescription("Se libera a las 17:00").assertIsDisplayed()
            // What is seen next to each icon.
            compose.onNodeWithText("Night, Work", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("17:00", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun saysTomorrowWhenTheReleaseIsOnAnotherDay() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 16, 9, 0))).use {
            compose.onNodeWithContentDescription("Se libera mañana a las 09:00").assertIsDisplayed()
            compose.onNodeWithText("mañana 09:00", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun saysThereIsNoReleaseWhenItDoesNotComeWithinTheWeek() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null)).use {
            compose.onNodeWithContentDescription("No se libera en la próxima semana").assertIsDisplayed()
        }
    }

    @Test
    fun saysItIsReleasedWhenDoNotDisturbIsTurnedOffIfNothingElseBlocks() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null, awaitsDoNotDisturb = true)).use {
            compose.onNodeWithContentDescription("Se libera al desactivar No molestar").assertIsDisplayed()
        }
    }

    @Test
    fun saysNotBeforeTheTimeOfTheOtherBlockWhenThereIsOne() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0), awaitsDoNotDisturb = true)).use {
            compose.onNodeWithContentDescription("Se libera al desactivar No molestar y no antes de las 17:00").assertIsDisplayed()
        }
    }

    @Test
    fun goingHomeOpensTheAndroidHomeAndClosesTheScreen() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0))).use { scenario ->
            compose.onNodeWithText("Volver al inicio").performClick()

            assertHomeStarted()
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
    }

    @Test
    fun backDoesTheSameAsGoingHome() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0))).use { scenario ->
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

            assertHomeStarted()
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
    }

    private fun siteIntent() = BlockRequest(
        "com.android.chrome", listOf("Night"), LocalDateTime.of(2026, 12, 15, 17, 0), false, SystemClock.uptimeMillis(),
        domain = "youtube.com",
    ).toIntent(app)

    @Test
    fun aSiteNamesTheDomainAndOffersANewTabBesidesGoingHome() {
        ActivityScenario.launch<BlockScreenActivity>(siteIntent()).use {
            compose.onNodeWithText("youtube.com está bloqueado").assertIsDisplayed()
            compose.onNodeWithText("Abrir pestaña nueva").assertIsDisplayed()
            compose.onNodeWithText("Volver al inicio").assertIsDisplayed()
        }
    }

    @Test
    fun theNewTabButtonOpensABlankPageInANewChromeTabAndClosesTheScreen() {
        ActivityScenario.launch<BlockScreenActivity>(siteIntent()).use { scenario ->
            compose.onNodeWithText("Abrir pestaña nueva").performClick()

            val opened = shadowOf(app).nextStartedActivity
            assertEquals(Intent.ACTION_VIEW, opened.action)
            assertEquals("com.android.chrome", opened.`package`)
            assertEquals("about:blank", opened.dataString)
            assertTrue(opened.getBooleanExtra("com.android.chrome.create_new_tab", false))
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
    }

    @Test
    fun anAppDoesNotOfferANewTab() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null)).use {
            compose.onNodeWithText("Abrir pestaña nueva").assertDoesNotExist()
        }
    }

    @Test
    fun theLatencyIsLoggedOnceEvenIfMoreFramesAreDrawnBeforeTheListenerIsRemoved() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null)).use { scenario ->
            scenario.onActivity { activity ->
                val view = activity.window.decorView
                repeat(3) {
                    view.invalidate()
                    view.viewTreeObserver.dispatchOnDraw()
                }
            }
            val log = tomatorivera.syt.launcher.diagnostics.DiagnosticLog.current.readAll()
            assertEquals(1, log.split("Block screen shown for com.instagram.android").size - 1)
        }
    }

    @Test
    fun theReleaseTimeFollowsThe12HourSetting() {
        Settings.System.putString(app.contentResolver, Settings.System.TIME_12_24, "12")

        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0))).use {
            compose.onNodeWithContentDescription("Se libera a las 5:00", substring = true).assertIsDisplayed()
            compose.onNodeWithContentDescription("PM", substring = true, ignoreCase = true).assertIsDisplayed()
        }
    }


    @Test
    @Config(qualifiers = "notnight")
    fun theStatusBarIconsStayLightOverTheBlackScreenWithAndroidInLightMode() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null)).use { it.onActivity(::assertLightIconsInTheBars) }
    }

    private fun assertHomeStarted() {
        val home = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, home.action)
        assertTrue(home.hasCategory(Intent.CATEGORY_HOME))
    }
}
