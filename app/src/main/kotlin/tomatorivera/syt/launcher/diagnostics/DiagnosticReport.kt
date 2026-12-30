package tomatorivera.syt.launcher.diagnostics

import java.time.LocalDateTime
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.Rule
import tomatorivera.syt.launcher.rules.RuleType

/** What the app and the phone are, for the report. */
data class AppInfo(
    val appName: String,
    val versionName: String,
    val versionCode: Int,
    val isTestBuild: Boolean,
    val buildDate: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
)

/** How many rules there are, by type, and how many are active. It never holds names of rules or of apps. */
data class RulesSummary(val countsByType: Map<RuleType, Int>, val active: Int) {
    val total: Int get() = countsByType.values.sum()
}

fun summarize(rules: List<Rule>) = RulesSummary(
    countsByType = rules.groupingBy { it.type }.eachCount(),
    active = rules.count { it.isActive },
)

/** A permission or service as the report names it, and how it stands. */
data class PermissionReport(val name: String, val state: String)

/** Everything the report is made of. */
data class ReportData(
    val appInfo: AppInfo,
    val verbose: Boolean,
    val permissions: List<PermissionReport>,
    val exactAlarmsAllowed: Boolean,
    /** Whether Android's Do Not Disturb is on right now, in any mode. */
    val doNotDisturbActive: Boolean,
    /** When the control service will next reevaluate the app in the foreground, or null if it has no reason to. */
    val nextReevaluation: LocalDateTime?,
    val rules: RulesSummary,
    /** How many apps have each level chosen; never which. */
    val notificationLevels: Map<NotificationLevel, Int>,
    /** The level of the apps with none chosen. */
    val defaultNotificationLevel: NotificationLevel,
    /** The packages that can never be blocked, as detected now. They are apps, not targets of the user's rules. */
    val essentialPackages: Set<String>,
    /** How many different web domains the rules and manual blocks target; never which. */
    val domainTargets: Int,
    /** Whether the last read of Chrome's address bar found it; null if it never read it. */
    val chromeAddressBarRead: Boolean?,
    /** The end of each manual block in progress; nothing about which apps they block. */
    val manualBlockEnds: List<LocalDateTime>,
    /** When each pending change applies; nothing about what it changes. */
    val pendingChangeDues: List<LocalDateTime>,
    /** How many tightening changes are still inside their undo window. */
    val undoableChangeCount: Int,
    /** How many targets require a reason; never which, nor the reasons. */
    val reasonPromptCount: Int,
    val minReasonLength: Int,
    val lastCrash: String?,
    val logLines: List<String>,
    val fullLog: Boolean,
)

/**
 * Builds the plain-text diagnostic report. Later phases edit this function to add their permissions,
 * services and configuration summary.
 */
fun buildReport(data: ReportData): String {
    val app = data.appInfo
    val edition = if (app.isTestBuild) "de prueba" else "diaria"
    val logMode = if (data.fullLog) "completo" else "últimas ${data.logLines.size} líneas"
    return buildString {
        appendLine("== App ==")
        appendLine("Nombre: ${app.appName}")
        appendLine("Versión: ${app.versionName} (${app.versionCode})")
        appendLine("Edición: $edition")
        appendLine("Compilada: ${app.buildDate}")
        appendLine()
        appendLine("== Dispositivo ==")
        appendLine("Fabricante: ${app.manufacturer}")
        appendLine("Modelo: ${app.model}")
        appendLine("Android: ${app.androidVersion} (API ${app.apiLevel})")
        appendLine()
        appendLine("== Permisos y servicios ==")
        data.permissions.forEach { appendLine("${it.name}: ${it.state}") }
        appendLine("Alarmas exactas: ${if (data.exactAlarmsAllowed) "permitidas" else "no permitidas"}")
        appendLine("No molestar: ${if (data.doNotDisturbActive) "activo" else "inactivo"}")
        appendLine()
        appendLine("== Configuración ==")
        appendLine("Modo detallado: ${if (data.verbose) "sí" else "no"}")
        appendLine("Reglas: ${data.rules.total} (${data.rules.active} activas)")
        data.rules.countsByType.toSortedMap().forEach { (type, count) -> appendLine("  ${type.name}: $count") }
        appendLine("Reglas \"No molestar\": ${data.rules.countsByType[RuleType.DoNotDisturb] ?: 0}")
        appendLine("Bloqueos manuales en curso: ${data.manualBlockEnds.size}" + manualBlockEndsText(data.manualBlockEnds))
        appendLine("Cambios pendientes: ${data.pendingChangeDues.size}" + pendingDuesText(data.pendingChangeDues))
        appendLine("Cambios que se pueden deshacer: ${data.undoableChangeCount}")
        appendLine("Objetivos con pedido de razón: ${data.reasonPromptCount}")
        appendLine("Mínimo de caracteres de la razón: ${data.minReasonLength}")
        appendLine("Nivel de notificación por defecto: ${levelText(data.defaultNotificationLevel)}")
        appendLine("Apps con notificaciones normales elegidas: ${data.notificationLevels[NotificationLevel.Normal] ?: 0}")
        appendLine("Apps con notificaciones filtradas: ${data.notificationLevels[NotificationLevel.Filtered] ?: 0}")
        appendLine("Apps con notificaciones ignoradas: ${data.notificationLevels[NotificationLevel.Ignored] ?: 0}")
        appendLine("Sitios como objetivo: ${data.domainTargets}")
        appendLine("Barra de direcciones de Chrome: ${chromeBarText(data.chromeAddressBarRead)}")
        appendLine("Apps esenciales: ${data.essentialPackages.sorted().joinToString().ifEmpty { "ninguna" }}")
        appendLine("Próxima reevaluación: ${data.nextReevaluation ?: "ninguna"}")
        appendLine()
        appendLine("== Último crash ==")
        appendLine(data.lastCrash?.trimEnd() ?: "ninguno")
        appendLine()
        appendLine("== Log ==")
        appendLine("Modo: $logMode")
        data.logLines.forEach { appendLine(it) }
    }
}

private fun manualBlockEndsText(ends: List<LocalDateTime>): String =
    if (ends.isEmpty()) "" else " (hasta ${ends.sorted().joinToString()})"

private fun pendingDuesText(dues: List<LocalDateTime>): String =
    if (dues.isEmpty()) "" else " (se aplican ${dues.sorted().joinToString()})"

private fun chromeBarText(read: Boolean?): String =
    when (read) {
        true -> "la última lectura funcionó"
        false -> "la última lectura no encontró la barra"
        null -> "sin lecturas"
    }

private fun levelText(level: NotificationLevel): String =
    when (level) {
        NotificationLevel.Normal -> "Normal"
        NotificationLevel.Filtered -> "Filtrada"
        NotificationLevel.Ignored -> "Ignorada"
    }
