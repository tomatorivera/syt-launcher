package tomatorivera.syt.launcher.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CrashHandlerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private var now = Instant.parse("2026-12-14T08:03:12.345Z")
    private val clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant(): Instant = now
    }
    private val crashes by lazy { File(temp.root, "crashes") }

    private fun newLog(crashDirectory: File = crashes) = DiagnosticLog(
        File(temp.root, "log"),
        crashDirectory,
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", Context.MODE_PRIVATE),
        clock,
        "syt-test",
    )

    @Test
    fun savesTheFullCrashAndThenCallsThePreviousHandler() {
        val log = newLog()
        val delegated = AtomicReference<Throwable>()
        val handler = CrashHandler(log) { _, error -> delegated.set(error) }
        val error = IllegalStateException("boom")

        handler.uncaughtException(Thread.currentThread(), error)

        val crash = requireNotNull(log.readLastCrash())
        assertTrue(crash.contains("Uncaught exception on thread \"${Thread.currentThread().name}\""))
        assertTrue(crash.contains("java.lang.IllegalStateException: boom"))
        assertTrue(crash.contains("at tomatorivera.syt.launcher.diagnostics.CrashHandlerTest"))
        assertTrue(crash.startsWith("2026-12-14 08:03:12.345"))
        assertSame(error, delegated.get())
        assertTrue(log.hasUnseenCrash)
    }

    @Test
    fun stillCallsThePreviousHandlerWhenTheCrashCannotBeSaved() {
        val blocker = temp.newFile("not-a-folder")
        val log = newLog(File(blocker, "crashes"))
        val delegated = AtomicReference<Throwable>()
        val error = RuntimeException("boom")

        CrashHandler(log) { _, e -> delegated.set(e) }.uncaughtException(Thread.currentThread(), error)

        assertSame(error, delegated.get())
        assertNull(log.readLastCrash())
    }

    @Test
    fun keepsOnlyTheTenNewestCrashes() {
        val log = newLog()

        repeat(11) {
            now = now.plusSeconds(1)
            log.recordCrash(Thread.currentThread(), RuntimeException("crash $it"))
        }

        assertEquals(10, crashes.listFiles().orEmpty().size)
        assertTrue(requireNotNull(log.readLastCrash()).contains("crash 10"))
        assertFalse(crashes.listFiles().orEmpty().any { it.readText().contains("crash 0") })
    }

    @Test
    fun crashesWithinTheSameInstantAreAllKept() {
        val log = newLog()

        log.recordCrash(Thread.currentThread(), RuntimeException("first"))
        log.recordCrash(Thread.currentThread(), RuntimeException("second"))

        assertEquals(2, crashes.listFiles().orEmpty().size)
        assertTrue(requireNotNull(log.readLastCrash()).contains("second"))
    }

    @Test
    fun noCrashMeansNothingToRead() {
        val log = newLog()

        assertNull(log.readLastCrash())
        assertFalse(log.hasUnseenCrash)
    }

    @Test
    fun rotatingTheLogDoesNotTouchCrashes() {
        val log = DiagnosticLog(
            File(temp.root, "log"), crashes,
            ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", Context.MODE_PRIVATE),
            clock, "syt-test", maxFileBytes = 100, maxFiles = 2,
        )
        log.recordCrash(Thread.currentThread(), RuntimeException("kept"))

        repeat(100) { log.info(LogComponent.App, "entry $it") }
        log.flush()

        assertTrue(requireNotNull(log.readLastCrash()).contains("kept"))
    }

    @Test
    fun theNewestCrashWinsEvenWhenManyShareTheSameInstant() {
        val log = newLog()

        repeat(12) { log.recordCrash(Thread.currentThread(), RuntimeException("crash $it")) }

        assertEquals(10, crashes.listFiles().orEmpty().size)
        assertTrue(requireNotNull(log.readLastCrash()).contains("crash 11"))
    }

    @Test
    fun aClockFailureWhileSavingStillReachesThePreviousHandler() {
        val failing = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId) = this
            override fun instant(): Instant = throw StackOverflowError()
        }
        val log = DiagnosticLog(
            File(temp.root, "log"), crashes,
            ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", Context.MODE_PRIVATE),
            failing, "syt-test",
        )
        val delegated = AtomicReference<Throwable>()
        val error = RuntimeException("boom")

        CrashHandler(log) { _, e -> delegated.set(e) }.uncaughtException(Thread.currentThread(), error)

        assertSame(error, delegated.get())
    }

    @Test
    fun installingTwiceDoesNotStackHandlers() {
        val original = Thread.getDefaultUncaughtExceptionHandler()
        val delegated = AtomicReference<Throwable>()
        val first = Thread.UncaughtExceptionHandler { _, e -> delegated.set(e) }
        try {
            Thread.setDefaultUncaughtExceptionHandler(first)
            CrashHandler.install(newLog())
            CrashHandler.install(newLog())

            val installed = requireNotNull(Thread.getDefaultUncaughtExceptionHandler())
            installed.uncaughtException(Thread.currentThread(), RuntimeException("once"))

            assertEquals(1, crashes.listFiles().orEmpty().size)
            assertEquals("once", delegated.get().message)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }
}
