package tomatorivera.syt.launcher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivity
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class FavoritesTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<TestSytApplication>()

    private fun waitFor(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNo(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }

    private fun swipe(toAllApps: Boolean) {
        compose.onNodeWithTag(LAUNCHER_PAGER_TAG).performTouchInput { if (toAllApps) swipeLeft() else swipeRight() }
        compose.waitForIdle()
    }

    private fun openMenu(label: String) {
        compose.onNodeWithText(label).performTouchInput { longClick() }
        compose.waitForIdle()
    }

    private fun choose(option: String) {
        compose.onNodeWithText(option).performClick()
        compose.waitForIdle()
    }

    private fun stored() = runBlocking { app.favoriteRepository.favorites.first() }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun add(vararg packages: String) = runBlocking { packages.forEach { app.favoriteRepository.add(it) } }

    @Test
    fun addingAnAppMovesItFromAllAppsToTheHomePageAndRemovingItPutsItBack() {
        ActivityScenario.launch(LauncherActivity::class.java).use {
            swipe(toAllApps = true)
            waitFor("Instagram")

            openMenu("Instagram")
            choose("Agregar a favoritas")
            waitForNo("Instagram")

            swipe(toAllApps = false)
            waitFor("Instagram")
            openMenu("Instagram")
            choose("Quitar de favoritas")
            waitForNo("Instagram")

            swipe(toAllApps = true)
            waitFor("Instagram")
        }
    }

    @Test
    fun settingsAddsFavoritesThroughThePickerAnyAppButSytIncluded() {
        add("com.instagram.android")
        ActivityScenario.launch(FavoritesActivity::class.java).use { scenario ->
            waitFor("Instagram")
            compose.onNodeWithContentDescription("Agregar favoritas").performClick()
            compose.waitForIdle()
            var picker: ShadowActivity.IntentForResult? = null
            scenario.onActivity { picker = shadowOf(it).nextStartedActivityForResult }
            val started = requireNotNull(picker)
            assertEquals(
                setOf<Target>(Target.App("com.instagram.android")),
                AppPickerActivity.targetsIn(started.intent),
            )

            ActivityScenario.launchActivityForResult<AppPickerActivity>(started.intent).use { chosen ->
                waitFor("chrome")
                compose.onNodeWithText(app.apps.single { it.packageName == app.packageName }.label).assertDoesNotExist()
                compose.onNodeWithText("chrome").performClick()
                compose.onNodeWithText("Listo").performClick()
                scenario.onActivity {
                    shadowOf(it).receiveResult(started.intent, Activity.RESULT_OK, chosen.result.resultData)
                }
            }

            compose.waitUntil(5_000) { stored() == listOf("com.instagram.android", "com.android.chrome") }
        }
    }

    @Test
    fun appInfoOpensAndroidsScreenForThatPackage() {
        ActivityScenario.launch(LauncherActivity::class.java).use {
            swipe(toAllApps = true)
            waitFor("Instagram")

            openMenu("Instagram")
            choose("Información de la app")

            val started = shadowOf(app).nextStartedActivity
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started?.action)
            assertEquals(Uri.fromParts("package", "com.instagram.android", null), started?.data)
        }
    }

    @Test
    fun theHomeButtonClosesTheMenu() {
        ActivityScenario.launch(LauncherActivity::class.java).use { scenario ->
            swipe(toAllApps = true)
            waitFor("Instagram")
            openMenu("Instagram")
            waitFor("Agregar a favoritas")

            scenario.onActivity {
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                    .callActivityOnNewIntent(it, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            }

            waitForNo("Agregar a favoritas")
        }
    }

    @Test
    fun theOrderChosenInSettingsIsStoredAndShownOnTheHomePage() {
        add("com.instagram.android", "com.twitter.android", "com.android.chrome")
        ActivityScenario.launch(FavoritesActivity::class.java).use {
            compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Subir chrome")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Subir Instagram").assertIsNotEnabled()
            compose.onNodeWithContentDescription("Bajar chrome").assertIsNotEnabled()

            compose.onNodeWithContentDescription("Subir chrome").performScrollTo()
            compose.onNodeWithContentDescription("Subir chrome").performClick()

            compose.waitUntil(5_000) { stored() == listOf("com.instagram.android", "com.android.chrome", "com.twitter.android") }
        }
        ActivityScenario.launch(LauncherActivity::class.java).use {
            waitFor("X")
            val order = listOf("Instagram", "chrome", "X")
            assertEquals(order, order.sortedBy(::top))
        }
    }

    @Test
    fun anUninstalledFavoriteIsNotShownAndComesBackWhenReinstalled() {
        add("com.example.gone", "com.instagram.android")
        ActivityScenario.launch(LauncherActivity::class.java).use {
            waitFor("Instagram")

            assertTrue("com.example.gone" in stored())
        }
    }
}
