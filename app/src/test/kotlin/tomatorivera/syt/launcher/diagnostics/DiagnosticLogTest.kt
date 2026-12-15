package tomatorivera.syt.launcher.diagnostics

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
class DiagnosticLogTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val clock = Clock.fixed(Instant.parse("2026-12-14T08:03:12.345Z"), ZoneOffset.UTC)
    private val preferences: SharedPreferences =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test", Context.MODE_PRIVATE)

    private fun newLog(
        directory: File = File(temp.root, "log"),
        crashDirectory: File = File(temp.root, "crashes"),
        maxFileBytes: Long = DiagnosticLog.DEFAULT_MAX_FILE_BYTES,
        maxFiles: Int = DiagnosticLog.DEFAULT_MAX_FILES,
    ) = DiagnosticLog(directory, crashDirectory, preferences, clock, "syt-test", maxFileBytes, maxFiles)

    @Test
    fun writesEntriesWithTimeLevelComponentAndMessage() {
        val log = newLog()

        log.info(LogComponent.Diagnostics, "hello")

        assertEquals(listOf("2026-12-14 08:03:12.345 INFO  Diagnostics   hello"), log.readLastLines(10))
    }

    @Test
    fun savesTheFullStackTraceBelowTheEntry() {
        val log = newLog()

        log.error(LogComponent.Rules, "failed", IllegalStateException("boom"))

        val lines = log.readLastLines(100)
        assertTrue(lines[0].endsWith("ERROR Rules         failed"))
        assertEquals("java.lang.IllegalStateException: boom", lines[1])
        assertTrue(lines[2].contains("at tomatorivera.syt.launcher.diagnostics.DiagnosticLogTest"))
    }

    @Test
    fun dropsDebugUnlessVerbose() {
        val log = newLog()

        log.debug(LogComponent.App, "hidden")
        log.isVerbose = true
        log.debug(LogComponent.App, "shown")

        val text = log.readAll()
        assertFalse(text.contains("hidden"))
        assertTrue(text.contains("shown"))
    }

    @Test
    fun verboseModeSurvivesCreatingTheLogAgain() {
        newLog().isVerbose = true

        assertTrue(newLog().isVerbose)
    }

    @Test
    fun keepsEntriesInOrder() {
        val log = newLog()

        repeat(50) { log.info(LogComponent.App, "entry $it") }

        val messages = log.readLastLines(100).map { it.substringAfterLast(' ') }
        assertEquals((0 until 50).map { it.toString() }, messages)
    }

    @Test
    fun readsOnlyTheLastLinesOrTheWholeLog() {
        val log = newLog()
        repeat(10) { log.info(LogComponent.App, "entry $it") }

        assertEquals(3, log.readLastLines(3).size)
        assertTrue(log.readLastLines(3).last().endsWith("entry 9"))
        assertEquals(10, log.readAll().lines().size)
    }

    @Test
    fun rotatesKeepingFiveFilesAndDiscardingTheOldest() {
        val directory = File(temp.root, "log")
        val log = newLog(directory, maxFileBytes = 200, maxFiles = 5)

        repeat(200) { log.info(LogComponent.App, "entry %03d".format(it)) }
        log.flush()

        assertEquals(5, directory.listFiles().orEmpty().size)
        val messages = log.readAll().lines().map { it.substringAfterLast(' ') }.map { it.toInt() }
        assertEquals(199, messages.last())
        assertFalse(0 in messages)
        assertEquals(messages.sorted(), messages)
        assertEquals((messages.first()..messages.last()).toList(), messages)
    }

    @Test
    fun aFailedRotationNeverLetsTheActiveFileGrowWithoutBound() {
        val directory = temp.newFolder("log")
        // A directory with content cannot be replaced by a rename, so rotating into it fails.
        File(directory, "syt.1.log").mkdir()
        File(directory, "syt.1.log/keep").writeText("x")
        val log = newLog(directory, maxFileBytes = 300, maxFiles = 5)

        repeat(200) { log.info(LogComponent.App, "entry $it") }
        log.flush()

        assertTrue(File(directory, "syt.log").length() < 300 + 100)
        assertTrue(directory.listFiles().orEmpty().size <= 5)
    }

    @Test
    fun mirrorsSavedEntriesToLogcatWithTheTag() {
        val log = newLog()

        log.warn(LogComponent.Settings, "careful")
        log.debug(LogComponent.Settings, "not saved")
        log.flush()

        val mirrored = ShadowLog.getLogsForTag("syt-test")
        assertEquals(1, mirrored.size)
        assertEquals(Log.WARN, mirrored[0].type)
        assertEquals("Settings: careful", mirrored[0].msg)
    }

    @Test
    fun anUnwritableFolderDoesNotThrow() {
        val blocker = temp.newFile("not-a-folder")
        val log = newLog(File(blocker, "log"))

        log.info(LogComponent.App, "lost")

        assertEquals(emptyList<String>(), log.readLastLines(10))
    }

    @Test
    fun aDamagedFileDoesNotThrow() {
        val directory = temp.newFolder("log")
        File(directory, "syt.log").writeBytes(byteArrayOf(0xC3.toByte(), 0x28, 0xFF.toByte(), 0x0A))
        File(directory, "syt.1.log").mkdir()
        val log = newLog(directory)

        log.info(LogComponent.App, "still works")

        assertTrue(log.readAll().contains("still works"))
    }
}
