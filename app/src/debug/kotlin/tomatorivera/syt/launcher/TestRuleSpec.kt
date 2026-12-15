package tomatorivera.syt.launcher

import java.time.LocalTime
import java.time.format.DateTimeParseException
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot

/**
 * Parses a test rule from its one-line form: `name;package,package;HH:mm-HH:mm,HH:mm-HH:mm`.
 * The rule is active and its slots apply every day. Returns null if the text doesn't have that shape.
 */
fun parseTestRule(spec: String): BlockDuringRule? {
    val parts = spec.split(';')
    if (parts.size != PARTS) return null
    val (name, packages, slotTexts) = parts
    return try {
        BlockDuringRule(
            id = Rule.NEW_ID,
            name = name.trim(),
            isActive = true,
            targets = packages.split(',').map(String::trim).filter(String::isNotEmpty).map { Target.App(it) }.toSet(),
            slots = slotTexts.split(',').filter(String::isNotBlank).map { text ->
                val (start, end) = text.trim().split('-').also { if (it.size != 2) return null }
                ScheduledSlot.everyDay(TimeSlot(LocalTime.parse(start), LocalTime.parse(end)))
            },
        )
    } catch (e: DateTimeParseException) {
        DiagnosticLog.current.error(LogComponent.Rules, "Could not read a time of the test rule", e)
        null
    }
}

private const val PARTS = 3
