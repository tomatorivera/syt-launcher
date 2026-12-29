package tomatorivera.syt.launcher

import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tomatorivera.syt.launcher.data.FilteredNotificationEntity

private const val WAIT_MS = 5_000L

@RunWith(RobolectricTestRunner::class)
@Config(application = TestSytApplication::class)
class NotificationRepositoryTest {
    private val app get() = ApplicationProvider.getApplicationContext<SytApplication>()

    @Test
    fun aChangeStartedOnTheMainThreadDoesNotNeedItToLetTheNextOneIn() {
        val repository = app.notificationRepository
        val now = app.clock.instant().toEpochMilli()
        val main = CoroutineScope(Dispatchers.Main.immediate)

        // It is halfway when this returns, and the main thread stays busy from then on.
        main.launch { repository.purgeExpired() }
        runBlocking {
            withTimeout(WAIT_MS) { repository.saveFiltered(FilteredNotificationEntity("k", "com.example", "Ana", "hi", now, now)) }
        }

        assertEquals(listOf("k"), runBlocking { repository.filtered(Instant.EPOCH).first() }.map { it.key })
        main.cancel()
    }
}
