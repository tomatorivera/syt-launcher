package tomatorivera.syt.launcher.diagnostics

import android.content.SharedPreferences
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * The app's own log, kept in rotating files inside [directory].
 *
 * Entries are written in order by a single background thread, so callers never wait for the disk.
 * Failures of the log itself never reach the callers: they go to logcat only, because the log has
 * no other place to record them. Callers must not pass private data (see docs/agents/coding-standards.md).
 *
 * @param crashDirectory where each crash is saved in its own file, apart from the log so rotation never removes it.
 * @param tag logcat tag every saved entry is mirrored with.
 * @param maxFileBytes size after which the active file is rotated.
 * @param maxFiles most files kept in total, the active one included; the oldest is discarded.
 */
class DiagnosticLog(
    private val directory: File,
    private val crashDirectory: File,
    private val preferences: SharedPreferences,
    private val clock: Clock,
    private val tag: String,
    private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
    private val maxFiles: Int = DEFAULT_MAX_FILES,
) {
    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "syt-log").apply { isDaemon = true }
    }

    // The stored flag is read on the writer thread, so creating the log never waits for the disk.
    private val storedVerbose: Future<Boolean> = writer.submit<Boolean> { preferences.getBoolean(KEY_VERBOSE, false) }

    @Volatile
    private var chosenVerbose: Boolean? = null

    // DEBUG entries logged before the stored flag is loaded (a few milliseconds after start-up) are dropped.
    private val verboseNow: Boolean
        get() = chosenVerbose ?: (storedVerbose.isDone && storedVerbose.get())

    /** Whether `DEBUG` entries are saved. Survives restarts. The getter may wait for the stored value. */
    var isVerbose: Boolean
        get() = chosenVerbose ?: storedVerbose.get(FLUSH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        set(value) {
            chosenVerbose = value
            preferences.edit().putBoolean(KEY_VERBOSE, value).apply()
        }

    fun error(component: LogComponent, message: String, throwable: Throwable? = null) =
        log(LogLevel.ERROR, component, message, throwable)

    fun warn(component: LogComponent, message: String, throwable: Throwable? = null) =
        log(LogLevel.WARN, component, message, throwable)

    fun info(component: LogComponent, message: String, throwable: Throwable? = null) =
        log(LogLevel.INFO, component, message, throwable)

    fun debug(component: LogComponent, message: String, throwable: Throwable? = null) =
        log(LogLevel.DEBUG, component, message, throwable)

    fun log(level: LogLevel, component: LogComponent, message: String, throwable: Throwable? = null) {
        try {
            if (level == LogLevel.DEBUG && !verboseNow) return
            val instant = clock.instant()
            mirrorToLogcat(level, component, message, throwable)
            writer.execute { append(format(instant, level, component, message, throwable)) }
        } catch (e: Throwable) {
            Log.e(tag, "Could not log an entry", e)
        }
    }

    /**
     * Saves a crash in its own file, right now and on the calling thread: the process is about to die,
     * so the background writer can't be trusted. Keeps the newest [MAX_CRASHES] and marks the crash as unseen.
     */
    fun recordCrash(thread: Thread, throwable: Throwable) {
        try {
            crashDirectory.mkdirs()
            val instant = clock.instant()
            val file = uniqueCrashFile(CRASH_NAME_FORMAT.format(instant.atOffset(ZoneOffset.UTC)))
            file.writeText(
                "${TIME_FORMAT.format(instant.atZone(clock.zone))} Uncaught exception on thread \"${thread.name}\"\n" +
                    stackTrace(throwable),
            )
            crashFilesOldestFirst().dropLast(MAX_CRASHES).forEach { it.delete() }
            preferences.edit().putBoolean(KEY_CRASH_UNSEEN, true).commit()
        } catch (e: Throwable) {
            // Whatever goes wrong here, the dying app must still reach the previous handler.
            Log.e(tag, "Could not save the crash", e)
        }
    }

    /** The most recent saved crash, or null if there is none. */
    fun readLastCrash(): String? =
        try {
            crashFilesOldestFirst().lastOrNull()?.readText()
        } catch (e: Exception) {
            Log.e(tag, "Could not read the last crash", e)
            null
        }

    /** Whether a crash happened that nobody has looked at yet. */
    val hasUnseenCrash: Boolean
        get() = preferences.getBoolean(KEY_CRASH_UNSEEN, false)

    /** Marks every saved crash as seen, so Settings stops warning about it. */
    fun markCrashesSeen() {
        preferences.edit().putBoolean(KEY_CRASH_UNSEEN, false).apply()
    }

    /** Deletes the whole log and every saved crash. */
    fun clear() {
        flush()
        try {
            logFilesOldestFirst().forEach { it.delete() }
            crashFilesOldestFirst().forEach { it.delete() }
        } catch (e: Exception) {
            Log.e(tag, "Could not clear the log", e)
        }
        markCrashesSeen()
    }

    /** Blocks until every entry logged so far has reached the disk. */
    fun flush() {
        try {
            writer.submit {}.get(FLUSH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.e(tag, "Could not flush the log", e)
        }
    }

    /** The last [count] lines of the log, oldest first. */
    fun readLastLines(count: Int): List<String> {
        val lines = readAllLines()
        return if (lines.size <= count) lines else lines.subList(lines.size - count, lines.size)
    }

    /** The whole log, oldest line first. */
    fun readAll(): String = readAllLines().joinToString("\n")

    /**
     * The whole log as lines, oldest first, with every entry logged before the call. It waits for the writer thread,
     * which does the reading so no rotation happens meanwhile: don't call it from the main thread.
     */
    fun readAllLines(): List<String> =
        try {
            writer.submit<List<String>> { logFilesOldestFirst().flatMap { it.readLines() } }
                .get(FLUSH_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.e(tag, "Could not read the log", e)
            emptyList()
        }

    private fun mirrorToLogcat(level: LogLevel, component: LogComponent, message: String, throwable: Throwable?) {
        val text = "${component.name}: $message"
        if (throwable == null) Log.println(level.priority, tag, text) else logcat(level, text, throwable)
    }

    private fun logcat(level: LogLevel, text: String, throwable: Throwable) {
        when (level) {
            LogLevel.ERROR -> Log.e(tag, text, throwable)
            LogLevel.WARN -> Log.w(tag, text, throwable)
            LogLevel.INFO -> Log.i(tag, text, throwable)
            LogLevel.DEBUG -> Log.d(tag, text, throwable)
        }
    }

    private fun format(
        instant: Instant,
        level: LogLevel,
        component: LogComponent,
        message: String,
        throwable: Throwable?,
    ): String {
        val time = TIME_FORMAT.format(instant.atZone(clock.zone))
        val head = "$time ${level.label.padEnd(LEVEL_WIDTH)} ${component.name.padEnd(COMPONENT_WIDTH)} $message"
        if (throwable == null) return head + "\n"
        return head + "\n" + stackTrace(throwable)
    }

    private fun stackTrace(throwable: Throwable): String =
        StringWriter().also { throwable.printStackTrace(PrintWriter(it)) }.toString().trimEnd() + "\n"

    // The suffix goes after the newest one already used for this instant, so a pruned file never makes a newer crash sort older.
    private fun uniqueCrashFile(time: String): File {
        val used = crashFilesOldestFirst().filter { it.name.startsWith("crash-$time-") }
        val next = used.maxOfOrNull { it.name.removeSuffix(".txt").substringAfterLast('-').toInt() }?.plus(1) ?: 0
        return crashFile(time, next)
    }

    // UTC and zero-padded, so sorting the names sorts the crashes in time even across time zone or DST changes.
    private fun crashFile(time: String, suffix: Int) = File(crashDirectory, "crash-$time-%03d.txt".format(suffix))

    private fun crashFilesOldestFirst(): List<File> =
        crashDirectory.listFiles { file -> file.isFile && file.name.startsWith("crash-") }
            .orEmpty()
            .sortedBy { it.name }

    // Runs on the writer thread only.
    private fun append(text: String) {
        try {
            directory.mkdirs()
            val active = activeFile()
            if (active.length() >= maxFileBytes) {
                rotate()
                // A failed rename must not let the active file grow without bound: discard it instead.
                if (active.length() >= maxFileBytes && !active.delete()) {
                    Log.e(tag, "Could not rotate or discard ${active.name}; dropping an entry")
                    return
                }
            }
            active.appendText(text)
        } catch (e: Exception) {
            Log.e(tag, "Could not write to the log", e)
        }
    }

    private fun rotate() {
        File(directory, fileName(maxFiles - 1)).delete()
        for (index in maxFiles - 2 downTo 0) {
            val from = File(directory, fileName(index))
            val to = File(directory, fileName(index + 1))
            if (from.exists() && to.exists()) to.delete()
            if (from.exists() && !from.renameTo(to)) {
                Log.e(tag, "Could not rotate ${from.name}")
            }
        }
    }

    private fun activeFile() = File(directory, fileName(0))

    private fun logFilesOldestFirst(): List<File> =
        (maxFiles - 1 downTo 0).map { File(directory, fileName(it)) }.filter { it.isFile }

    private fun fileName(index: Int) = if (index == 0) "syt.log" else "syt.$index.log"

    companion object {
        const val DEFAULT_MAX_FILE_BYTES = 1_000_000L
        const val DEFAULT_MAX_FILES = 5

        const val MAX_CRASHES = 10

        private const val KEY_VERBOSE = "verbose"
        private const val KEY_CRASH_UNSEEN = "crash_unseen"
        private const val LEVEL_WIDTH = 5
        private const val COMPONENT_WIDTH = 13
        private const val FLUSH_TIMEOUT_SECONDS = 10L
        private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
        private val CRASH_NAME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")

        @Volatile
        private var installed: DiagnosticLog? = null

        /** The app-wide log. Set once by the `Application`; available from anywhere in the app module. */
        val current: DiagnosticLog
            get() = checkNotNull(installed) { "DiagnosticLog is not installed" }

        fun install(log: DiagnosticLog) {
            installed = log
        }
    }
}
