package tomatorivera.syt.launcher.diagnostics

/**
 * One entry of the log as the viewer shows it. A line that can't be interpreted is an entry of its own, with null
 * [time], [level] and [component] and the whole line as [message].
 *
 * @param position where the entry is in the log, to tell equal ones apart.
 * @param details the stack trace, and any other line that belongs to it; empty when there is none.
 */
data class LogEntry(
    val position: Int,
    val time: String?,
    val level: LogLevel?,
    val component: LogComponent?,
    val message: String,
    val details: String = "",
)

/** How many entries the viewer shows. */
const val VIEWED_LOG_ENTRIES = 200

// As DiagnosticLog writes them; the level and the component are padded with spaces.
private val HEAD = Regex("""(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3}) +(\w+) +(\w+) +(.*)""")

// How every entry starts, even one that was cut short: no line of a stack trace does.
private val STARTS_WITH_TIME = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}.*""")

// The first line of a stack trace is the exception's class, with its message; the rest are indented or say what caused it.
private val TRACE_LINE = Regex("""(\s+\S.*)|((Caused by|Suppressed): .*)|([A-Za-z_$][\w$]*(\.[A-Za-z_$][\w$]*)+(: .*)?)""")

/** Groups the lines of the log, oldest first, into entries. */
fun parseLog(lines: List<String>): List<LogEntry> {
    val entries = mutableListOf<LogEntry>()
    val details = StringBuilder()
    fun closeDetails() {
        if (details.isEmpty()) return
        entries[entries.lastIndex] = entries.last().copy(details = details.toString())
        details.clear()
    }
    lines.forEach { line ->
        val head = headOf(line, entries.size)
        // Once a trace has started, a line of any shape is the rest of a message of many lines.
        val continuesEntry = !STARTS_WITH_TIME.matches(line) && entries.lastOrNull()?.level != null &&
            (details.isNotEmpty() || TRACE_LINE.matches(line))
        if (continuesEntry) {
            if (details.isNotEmpty()) details.append('\n')
            details.append(line)
        } else {
            closeDetails()
            entries.add(head ?: LogEntry(entries.size, time = null, level = null, component = null, message = line))
        }
    }
    closeDetails()
    return entries
}

private fun headOf(line: String, position: Int): LogEntry? {
    val (time, levelLabel, componentName, message) = HEAD.matchEntire(line)?.destructured ?: return null
    val level = LogLevel.entries.firstOrNull { it.label == levelLabel } ?: return null
    val component = LogComponent.entries.firstOrNull { it.name == componentName } ?: return null
    return LogEntry(position, time, level, component, message)
}

/**
 * The newest [VIEWED_LOG_ENTRIES] of the [entries] that pass the filters, newest first. A null filter lets
 * everything through; a line that couldn't be interpreted only passes without filters.
 */
fun latestEntries(entries: List<LogEntry>, level: LogLevel?, component: LogComponent?): List<LogEntry> =
    entries.asReversed().asSequence()
        .filter { (level == null || it.level == level) && (component == null || it.component == component) }
        .take(VIEWED_LOG_ENTRIES)
        .toList()
