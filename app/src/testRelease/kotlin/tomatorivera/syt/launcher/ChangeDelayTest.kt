package tomatorivera.syt.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** A loosening change waits 24 hours in the daily build (RF-52). */
class ChangeDelayTest {
    @Test
    fun theWaitIsTheOneOfThisBuild() {
        assertEquals(24L * 60, BuildConfig.CHANGE_DELAY_MINUTES)
    }
}
