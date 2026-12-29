package tomatorivera.syt.launcher

import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.ManualBlockError
import tomatorivera.syt.launcher.rules.Target

private const val WAIT_MS = 10_000L
private val INSTAGRAM = Target.App("com.instagram.android")

private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()

private fun storedBlocks() = runBlocking { app.manualBlockRepository.manualBlocks.first() }

private fun at(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, 15, hour, minute)

private fun startBlock(end: LocalDateTime) = runBlocking { app.manualBlockRepository.create(setOf(INSTAGRAM), at(10), end) }

/** The clock of [TestSytApplication] is fixed at 10:00 on 2026-12-15 until a test moves it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class NewManualBlockScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ManualBlockActivity>()

    private fun pickInstagram() {
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val activity = compose.activity
        val pickerIntent = shadowOf(activity).nextStartedActivityForResult.intent
        assertEquals(AppPickerActivity::class.java.name, pickerIntent.component?.className)
        shadowOf(activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent().putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android")),
        )
        compose.waitForIdle()
    }

    @Test
    fun showsHowLongItLastsBeforeConfirmingAndStartsTheBlockNow() {
        pickInstagram()
        compose.onNodeWithText("Hasta hoy a las 11:00, dentro de 1 h").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Iniciar bloqueo").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedBlocks().isNotEmpty() }

        assertEquals(listOf(ManualBlock(1, setOf(INSTAGRAM), at(10), at(11))), storedBlocks())
    }

    @Test
    fun aBlockAcceptsSitesNextToApps() {
        compose.onNodeWithText("Elegir apps y sitios").performScrollTo().performClick()
        val pickerIntent = shadowOf(compose.activity).nextStartedActivityForResult.intent
        shadowOf(compose.activity).receiveResult(
            pickerIntent,
            Activity.RESULT_OK,
            Intent()
                .putExtra(AppPickerActivity.EXTRA_PACKAGES, arrayOf("com.instagram.android"))
                .putExtra(AppPickerActivity.EXTRA_DOMAINS, arrayOf("youtube.com")),
        )
        compose.waitForIdle()
        compose.onNodeWithText("Sitio: youtube.com").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Iniciar bloqueo").performScrollTo().performClick()
        compose.waitUntil(WAIT_MS) { storedBlocks().isNotEmpty() }

        assertEquals(setOf<Target>(INSTAGRAM, Target.Domain("youtube.com")), storedBlocks().single().targets)
    }

    @Test
    fun withoutAppsItShowsWhatIsMissingAndStoresNothing() {
        compose.onNodeWithText("Iniciar bloqueo").performScrollTo().performClick()

        compose.onNodeWithText("Falta elegir al menos una app o un sitio.").performScrollTo().assertIsDisplayed()
        assertEquals(emptyList<ManualBlock>(), storedBlocks())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ManualBlocksSectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<SettingsActivity>()

    private val clock get() = ApplicationProvider.getApplicationContext<TestSytApplication>().clock
    private val alarms get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Test
    fun listsTheBlocksInProgressWithTheirEndAndOnlyOffersToExtendThem() {
        startBlock(at(18))
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Hasta hoy a las 18:00")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithText("Hasta hoy a las 18:00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Extender").performScrollTo().assertIsDisplayed()
        listOf("Cancelar", "Borrar", "Quitar", "Detener").forEach {
            assertEquals(it, 0, compose.onAllNodes(hasText(it)).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun newManualBlockOpensTheScreen() {
        compose.onNodeWithText("Nuevo bloqueo manual").performScrollTo().performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(ManualBlockActivity::class.java.name, started.component?.className)
        assertEquals(ManualBlock.NEW_ID, started.getLongExtra(ManualBlockActivity.EXTRA_BLOCK_ID, -1))
    }

    @Test
    fun extendOpensTheScreenOfThatBlock() {
        val id = startBlock(at(18))
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Extender")).fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithText("Extender").performScrollTo().performClick()

        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(id, started.getLongExtra(ManualBlockActivity.EXTRA_BLOCK_ID, -1))
    }

    @Test
    fun whenTheBlockEndsItsAlarmFiresAndItLeavesTheList() {
        startBlock(at(11))
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("Hasta hoy a las 11:00")).fetchSemanticsNodes().isNotEmpty() }
        val alarm = requireNotNull(alarms.nextScheduledAlarm) { "No alarm is set" }
        assertEquals(Instant.parse("2026-12-15T11:00:00Z").toEpochMilli(), alarm.triggerAtTime)

        clock.set(Instant.ofEpochMilli(alarm.triggerAtTime))
        requireNotNull(alarm.operation).send()
        shadowOf(Looper.getMainLooper()).idle()

        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText("No hay bloqueos manuales en curso.")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(emptyList<ManualBlock>(), storedBlocks())
        awaitUntil("the end to be logged") { DiagnosticLog.current.readAll().contains("because the alarm fired") }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ExtendManualBlockScreenTest {
    private val clock get() = ApplicationProvider.getApplicationContext<TestSytApplication>().clock

    @Test
    fun extendingMovesTheEndAndKeepsTheTargets() {
        val id = startBlock(at(12))
        val viewModel = viewModelOf(id)
        awaitUntilLoaded(viewModel)

        assertEquals(LocalTime.of(13, 0), viewModel.time)
        viewModel.save()
        awaitUntil("the extension to be saved") {
            shadowOf(Looper.getMainLooper()).idle()
            viewModel.saved
        }

        assertEquals(at(13), storedBlocks().single().end)
        assertEquals(setOf(INSTAGRAM), storedBlocks().single().targets)
    }

    @Test
    fun anEarlierEndIsRejectedSoABlockCannotBeShortened() {
        val id = startBlock(at(12))
        val viewModel = viewModelOf(id)
        awaitUntilLoaded(viewModel)

        viewModel.onTimeChange(LocalTime.of(11, 0))
        viewModel.save()

        assertEquals(listOf(ManualBlockError.EndNotLater), viewModel.errors)
        assertEquals(at(12), storedBlocks().single().end)
    }

    private fun viewModelOf(id: Long) = ManualBlockViewModel(
        id, app.manualBlockRepository, app.installedApps, app.essentialApps, clock, app.configChanges, announce = {},
    )

    private fun awaitUntilLoaded(viewModel: ManualBlockViewModel) {
        awaitUntil("the block to be loaded") {
            shadowOf(Looper.getMainLooper()).idle()
            viewModel.targets.isNotEmpty()
        }
    }
}
