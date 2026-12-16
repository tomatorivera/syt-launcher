package tomatorivera.syt.launcher

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.ManualBlock
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ManualBlockRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val repository get() = app.manualBlockRepository
    private val start = LocalDateTime.of(2026, 12, 15, 10, 0)
    private val instagram = Target.App("com.instagram.android")

    private fun stored() = runBlocking { repository.manualBlocks.first() }

    @Test
    fun aCreatedBlockComesBackWithItsTargetsAndTimesAndTheLogMentionsIt() = runBlocking {
        val id = repository.create(setOf(instagram), start, start.plusHours(2))

        assertEquals(listOf(ManualBlock(id, setOf(instagram), start, start.plusHours(2))), stored())
        assert(DiagnosticLog.current.readAll().contains("Manual block $id created"))
    }

    @Test
    fun aBlockKeepsItsDomainsNextToItsApps() = runBlocking {
        val targets = setOf(instagram, Target.Domain("youtube.com"), Target.App("youtube.com"))

        val id = repository.create(targets, start, start.plusHours(2))

        assertEquals(listOf(ManualBlock(id, targets, start, start.plusHours(2))), stored())
    }

    @Test
    fun extendingMovesTheEndAndLogsIt() = runBlocking {
        val id = repository.create(setOf(instagram), start, start.plusHours(2))

        repository.extend(id, start.plusHours(5))

        assertEquals(start.plusHours(5), stored().single().end)
        assert(DiagnosticLog.current.readAll().contains("Manual block $id extended"))
    }

    @Test
    fun deletingTheEndedOnesLeavesTheOthersAndLogsTheEnd() = runBlocking {
        val ended = repository.create(setOf(instagram), start, start.plusHours(1))
        val running = repository.create(setOf(instagram), start, start.plusHours(3))

        repository.deleteEnded(start.plusHours(2))

        assertEquals(listOf(running), stored().map { it.id })
        assert(DiagnosticLog.current.readAll().contains("Manual block $ended ended"))
    }

    @Test
    fun anAttemptCausedByAManualBlockComesBackWithIt() = runBlocking {
        val attempt = BlockedAttempt(
            instagram, start,
            listOf(BlockCause.ByRule(1, "Night"), BlockCause.ByManualBlock(4, start.plusHours(2))),
        )

        app.blockedAttempts.record(attempt)

        assertEquals(listOf(attempt), app.blockedAttempts.all())
    }
}
