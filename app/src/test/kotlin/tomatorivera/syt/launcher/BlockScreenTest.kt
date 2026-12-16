package tomatorivera.syt.launcher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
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
            compose.onNodeWithText("Causa: Night, Work").assertIsDisplayed()
            compose.onNodeWithText("Se libera a las 17:00").assertIsDisplayed()
        }
    }

    @Test
    fun saysTomorrowWhenTheReleaseIsOnAnotherDay() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 16, 9, 0))).use {
            compose.onNodeWithText("Se libera mañana a las 09:00").assertIsDisplayed()
        }
    }

    @Test
    fun saysThereIsNoReleaseWhenItDoesNotComeWithinTheWeek() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null)).use {
            compose.onNodeWithText("No se libera en la próxima semana").assertIsDisplayed()
        }
    }

    @Test
    fun saysItIsReleasedWhenDoNotDisturbIsTurnedOffIfNothingElseBlocks() {
        ActivityScenario.launch<BlockScreenActivity>(intent(null, awaitsDoNotDisturb = true)).use {
            compose.onNodeWithText("Se libera al desactivar No molestar").assertIsDisplayed()
        }
    }

    @Test
    fun saysNotBeforeTheTimeOfTheOtherBlockWhenThereIsOne() {
        ActivityScenario.launch<BlockScreenActivity>(intent(LocalDateTime.of(2026, 12, 15, 17, 0), awaitsDoNotDisturb = true)).use {
            compose.onNodeWithText("Se libera al desactivar No molestar y no antes de las 17:00").assertIsDisplayed()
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

    private fun assertHomeStarted() {
        val home = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_MAIN, home.action)
        assertTrue(home.hasCategory(Intent.CATEGORY_HOME))
    }
}
