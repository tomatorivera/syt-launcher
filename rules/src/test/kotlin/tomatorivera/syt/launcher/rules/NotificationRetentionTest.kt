package tomatorivera.syt.launcher.rules

import java.time.Instant
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotificationRetentionTest {
    private val now = Instant.parse("2026-12-15T10:00:00Z")

    @Test
    fun whatWasPostedTheRetentionAgoOrBeforeHasExpired() {
        assertEquals(Instant.parse("2026-12-08T10:00:00Z"), expiryCutoff(now, 7))
        assertEquals(Instant.parse("2026-12-14T10:00:00Z"), expiryCutoff(now, 1))
    }

    @Test
    fun theDefaultIsOneOfTheOptions() {
        assertTrue(DEFAULT_RETENTION_DAYS in RETENTION_DAY_OPTIONS)
    }
}
