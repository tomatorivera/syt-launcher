package tomatorivera.syt.launcher

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.BlockCause
import tomatorivera.syt.launcher.rules.BlockedAttempt
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class BlockedAttemptRepositoryTest {
    @Test
    fun recordedAttemptsComeBackWithTargetTimeAndCauses() = runBlocking {
        val repository = ApplicationProvider.getApplicationContext<SytApplication>().blockedAttempts
        val attempt = BlockedAttempt(
            Target.App("com.instagram.android"),
            LocalDateTime.of(2026, 12, 15, 10, 0),
            listOf(BlockCause.ByRule(1, "Night"), BlockCause.ByRule(2, "Work")),
        )

        repository.record(attempt)

        assertEquals(listOf(attempt), repository.all())
    }

    @Test
    fun anAttemptOnADomainComesBackAsADomainEvenIfAnAppHasTheSameText() = runBlocking {
        val repository = ApplicationProvider.getApplicationContext<SytApplication>().blockedAttempts
        val at = LocalDateTime.of(2026, 12, 15, 10, 0)
        val onDomain = BlockedAttempt(Target.Domain("youtube.com"), at, listOf(BlockCause.ByRule(1, "Night")))
        val onApp = BlockedAttempt(Target.App("youtube.com"), at, listOf(BlockCause.ByRule(1, "Night")))

        repository.record(onDomain)
        repository.record(onApp)

        assertEquals(listOf(onDomain, onApp), repository.all())
    }
}
