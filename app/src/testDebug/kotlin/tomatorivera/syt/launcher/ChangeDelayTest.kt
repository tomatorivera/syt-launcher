package tomatorivera.syt.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** A loosening change waits one minute in the test build (RF-85). */
class ChangeDelayTest {
    @Test
    fun theWaitIsTheOneOfThisBuild() {
        assertEquals(1L, BuildConfig.CHANGE_DELAY_MINUTES)
    }
}
