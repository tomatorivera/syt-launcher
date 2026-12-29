package tomatorivera.syt.launcher

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeParseException
import tomatorivera.syt.launcher.data.storedName
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.AllowOnlyRule
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.DoNotDisturbRule
import tomatorivera.syt.launcher.rules.DomainParse
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.ScheduledSlot
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.TimeSlot
import tomatorivera.syt.launcher.rules.parseDomain

/**
 * Parses a test rule from its one-line form: `name;target,target;slot,slot[;type]`. A target is a package name, or a web
 * domain written `site:youtube.com` (normalized as the app does it).
 * A slot is `HH:mm-HH:mm` (it crosses midnight when the end is before the start), optionally followed by
 * `@` and its days (`mon`, `tue`, `wed`, `thu`, `fri`, `sat`, `sun`) joined with `+`; without days it applies every day.
 * The type is `block` ("Bloquear en", the default), `allow` ("Permitir solo en") or `dnd` ("No molestar", which has no
 * slots, so its slot part stays empty: `name;package;;dnd`). The rule is active.
 * Returns null if the text doesn't have that shape.
 */
fun parseTestRule(spec: String): Rule? {
    val parts = spec.split(';')
    if (parts.size != MIN_PARTS && parts.size != MIN_PARTS + 1) return null
    val name = parts[0].trim()
    val targets = parseTestTargets(parts[1]) ?: return null
    val slots = parts[2].split(',').filter(String::isNotBlank).map { parseSlot(it.trim()) ?: return null }
    val type = parts.getOrNull(MIN_PARTS)?.trim() ?: TYPE_BLOCK
    return when (type) {
        TYPE_BLOCK -> BlockDuringRule(Rule.NEW_ID, name, true, targets, slots)
        TYPE_ALLOW -> AllowOnlyRule(Rule.NEW_ID, name, true, targets, slots)
        TYPE_DND -> if (slots.isEmpty()) DoNotDisturbRule(Rule.NEW_ID, name, true, targets) else null
        else -> null
    }
}

/** Targets separated by commas: a package name, or `site:` and a domain. Null if some domain isn't valid. */
private fun parseTestTargets(text: String): Set<Target>? =
    text.split(',').map(String::trim).filter(String::isNotEmpty).map { token ->
        if (token.startsWith(SITE_PREFIX)) {
            (parseDomain(token.removePrefix(SITE_PREFIX)) as? DomainParse.Valid)?.domain ?: return null
        } else {
            Target.App(token)
        }
    }.toSet()

private fun parseSlot(text: String): ScheduledSlot? {
    val (times, daysText) = text.split('@').let { it.first() to it.getOrNull(1) }
    if (text.count { it == '@' } > 1) return null
    val range = times.split('-')
    if (range.size != 2) return null
    val days = if (daysText == null) ScheduledSlot.EVERY_DAY else parseDays(daysText) ?: return null
    return try {
        ScheduledSlot(TimeSlot(LocalTime.parse(range[0]), LocalTime.parse(range[1])), days)
    } catch (e: DateTimeParseException) {
        DiagnosticLog.current.error(LogComponent.Rules, "Could not read a time of the test rule", e)
        null
    }
}

private fun parseDays(text: String): Set<DayOfWeek>? {
    val days = text.split('+').filter(String::isNotBlank).map { name -> DAY_NAMES[name.trim().lowercase()] ?: return null }
    return days.toSet()
}

private val DAY_NAMES = mapOf(
    "mon" to DayOfWeek.MONDAY,
    "tue" to DayOfWeek.TUESDAY,
    "wed" to DayOfWeek.WEDNESDAY,
    "thu" to DayOfWeek.THURSDAY,
    "fri" to DayOfWeek.FRIDAY,
    "sat" to DayOfWeek.SATURDAY,
    "sun" to DayOfWeek.SUNDAY,
)

private const val SITE_PREFIX = "site:"
private const val MIN_PARTS = 3
private const val TYPE_BLOCK = "block"
private const val TYPE_ALLOW = "allow"
private const val TYPE_DND = "dnd"

/** A manual block as the test command gives it: the [targets] and the [minutes] from now until it ends. */
data class TestManualBlock(val targets: Set<Target>, val minutes: Long)

/** Parses the `target,target` of a test reason prompt (targets as in [parseTestRule]). Returns null if it isn't valid. */
fun parseTestReasonTargets(spec: String): Set<Target>? = parseTestTargets(spec)?.takeIf { it.isNotEmpty() }

/** Parses a test manual block from `target,target;minutes` (targets as in [parseTestRule]). Returns null if the text doesn't have that shape. */
fun parseTestManualBlock(spec: String): TestManualBlock? {
    val parts = spec.split(';')
    if (parts.size != 2) return null
    val targets = parseTestTargets(parts[0]) ?: return null
    val minutes = parts[1].trim().toLongOrNull() ?: return null
    return TestManualBlock(targets, minutes)
}

/** An app and its notification level, written `package;normal|filtered|ignored`; null when it can't be read. */
fun parseTestNotificationLevel(spec: String): Pair<Target.App, NotificationLevel>? {
    val parts = spec.split(";").map { it.trim() }
    if (parts.size != 2 || parts[0].isEmpty()) return null
    val level = NotificationLevel.entries.firstOrNull { it.storedName == parts[1] } ?: return null
    return Target.App(parts[0]) to level
}
