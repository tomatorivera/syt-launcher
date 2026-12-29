package tomatorivera.syt.launcher.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Reading what [DiagnosticLog] wrote back as entries. */
@RunWith(RobolectricTestRunner::class)
class LogEntriesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val directory = File(context.cacheDir, "log-entries-test")

    private fun log(maxFileBytes: Long = DiagnosticLog.DEFAULT_MAX_FILE_BYTES) = DiagnosticLog(
        directory = directory.apply { deleteRecursively() },
        crashDirectory = File(directory, "crashes"),
        preferences = context.getSharedPreferences("log-entries-test", Context.MODE_PRIVATE),
        clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC),
        tag = "test",
        maxFileBytes = maxFileBytes,
    )

    @Test
    fun readsTheTimeLevelComponentAndMessageOfWhatTheLogWrites() {
        val log = log()
        log.warn(LogComponent.Alarms, "Inexact alarm")

        val entry = parseLog(log.readAllLines()).single()

        assertEquals(LogEntry(0, "2026-12-15 10:00:00.000", LogLevel.WARN, LogComponent.Alarms, "Inexact alarm"), entry)
    }

    @Test
    fun aStackTraceStaysInItsEntry() {
        val log = log()
        val cause = IllegalArgumentException("first line\nsecond line of the message")
        log.error(LogComponent.Database, "Could not save", IllegalStateException("outer", cause))
        log.info(LogComponent.App, "after")

        val (failed, after) = parseLog(log.readAllLines())

        assertEquals("Could not save", failed.message)
        assertTrue(failed.details.startsWith("java.lang.IllegalStateException: outer\n\tat "))
        assertTrue(failed.details.contains("Caused by: java.lang.IllegalArgumentException: first line\nsecond line of the message\n"))
        assertEquals("after", after.message)
        assertEquals("", after.details)
    }

    @Test
    fun entriesAreReadAcrossTheRotatedFiles() {
        val log = log(maxFileBytes = 150)
        repeat(6) { log.info(LogComponent.App, "entry $it") }
        log.flush()
        assertTrue(directory.listFiles { file -> file.name.endsWith(".log") }.orEmpty().size > 1)

        val messages = parseLog(log.readAllLines()).map { it.message }

        assertEquals((0..5).map { "entry $it" }, messages)
    }

    @Test
    fun aLineThatCannotBeInterpretedIsShownAsItIs() {
        val lines = listOf(
            "java.lang.RuntimeException: with no entry before",
            "2026-12-15 10:00:00.000 INFO  App           good",
            "half a li",
            "2026-12-15 10:0",
            "2026-12-15 10:00:00.000 INFO  Unknown       from another version",
        )

        val entries = parseLog(lines)

        assertEquals(lines.map { it.substringAfter("App           ") }, entries.map { it.message })
        assertNull(entries[0].level)
        assertEquals(LogLevel.INFO, entries[1].level)
        assertEquals("", entries[1].details)
        assertTrue(entries.drop(2).all { it.level == null && it.component == null })
    }

    @Test
    fun aLineStartingWithADateAndTimeIsNeverPartOfAStackTrace() {
        val lines = listOf(
            "2026-12-15 10:00:00.000 ERROR Database      Could not save",
            "java.lang.IllegalStateException: outer",
            "\tat Some.method(Some.kt:1)",
            "2026-12-15 10:00:01.000 INF",
            "2026-12-15 10:00:02.000 INFO  Unknown       from another version",
        )

        val entries = parseLog(lines)

        assertEquals(listOf("Could not save", lines[3], lines[4]), entries.map { it.message })
        assertEquals(lines.subList(1, 3).joinToString("\n"), entries.first().details)
    }

    @Test
    fun readingWhileTheLogRotatesGivesEveryKeptEntryUpToTheNewest() {
        val log = log(maxFileBytes = 200)
        log.info(LogComponent.App, "entry 0")
        val written = AtomicInteger(0)
        val reading = AtomicBoolean(true)
        val writing = thread {
            while (reading.get()) {
                val next = written.get() + 1
                log.info(LogComponent.App, "entry $next")
                log.flush()
                written.set(next)
            }
        }

        try {
            repeat(500) {
                val newestBefore = written.get()

                val numbers = parseLog(log.readAllLines()).map { it.message.removePrefix("entry ").toInt() }

                assertTrue("read $numbers after $newestBefore", numbers.isNotEmpty() && numbers.last() >= newestBefore)
                assertEquals((numbers.first()..numbers.last()).toList(), numbers)
            }
        } finally {
            reading.set(false)
            writing.join()
        }
    }

    private fun entries(count: Int, level: LogLevel = LogLevel.INFO, component: LogComponent = LogComponent.App) =
        List(count) { LogEntry(it, "time", level, component, "$level $component $it") }

    @Test
    fun onlyTheNewest200AreShownNewestFirst() {
        val shown = latestEntries(entries(250), level = null, component = null)

        assertEquals(200, shown.size)
        assertEquals("INFO App 249", shown.first().message)
        assertEquals("INFO App 50", shown.last().message)
    }

    @Test
    fun theFiltersApplyToTheWholeLogBeforeTheLimit() {
        val all = entries(1, LogLevel.ERROR, LogComponent.Alarms) +
            entries(1, LogLevel.ERROR, LogComponent.Database) +
            entries(1, LogLevel.INFO, LogComponent.Alarms) +
            entries(300)

        fun messages(level: LogLevel?, component: LogComponent?) = latestEntries(all, level, component).map { it.message }

        assertEquals(listOf("ERROR Database 0", "ERROR Alarms 0"), messages(LogLevel.ERROR, null))
        assertEquals(listOf("INFO Alarms 0", "ERROR Alarms 0"), messages(null, LogComponent.Alarms))
        assertEquals(listOf("ERROR Alarms 0"), messages(LogLevel.ERROR, LogComponent.Alarms))
        assertEquals(emptyList<String>(), messages(LogLevel.DEBUG, LogComponent.Alarms))
    }
}
