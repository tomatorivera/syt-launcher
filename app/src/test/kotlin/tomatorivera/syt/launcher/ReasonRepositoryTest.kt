package tomatorivera.syt.launcher

import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.ReasonPrompt
import tomatorivera.syt.launcher.rules.Target

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class ReasonRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<SytApplication>()
    private val repository = app.reasonRepository
    private val instagram = Target.App("com.instagram.android")
    private val youtube = Target.Domain("youtube.com")

    @Test
    fun marksAndMinimumReachTheRestrictions(): Unit = runBlocking {
        assertEquals(50, app.restrictions.first().minReasonLength)

        repository.mark(setOf(instagram, youtube))
        repository.mark(setOf(youtube))
        repository.setMinLength(20)

        val restrictions = app.restrictions.first()
        assertEquals(listOf(ReasonPrompt(instagram), ReasonPrompt(youtube)), restrictions.reasonPrompts)
        assertEquals(20, restrictions.minReasonLength)

        repository.unmark(instagram)

        assertEquals(listOf(ReasonPrompt(youtube)), repository.prompts.first())
    }

    @Test
    fun aMinimumOutOfRangeIsRejected(): Unit = runBlocking {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.setMinLength(9) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.setMinLength(501) } }
        assertEquals(50, repository.minLength.first())
    }

    @Test
    fun reasonsAreKeptByDayAndSurviveRemovingTheMark(): Unit = runBlocking {
        val today = Reason(instagram, "answer a friend", LocalDateTime.of(2026, 12, 15, 9, 30))
        repository.mark(setOf(instagram))
        repository.save(Reason(youtube, "an older one", LocalDateTime.of(2026, 12, 14, 23, 59)))
        repository.save(today)

        repository.unmarkAll()

        assertEquals(listOf(today), repository.reasonsOn(LocalDate.of(2026, 12, 15)))
    }
}
