package tomatorivera.syt.launcher.diagnostics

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

/** Everything the report is made of. */
data class ReportData(
    val appInfo: AppInfo,
    val verbose: Boolean,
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
        appendLine("Todavía no hay ninguno.")
        appendLine()
        appendLine("== Configuración ==")
        appendLine("Modo detallado: ${if (data.verbose) "sí" else "no"}")
        appendLine()
        appendLine("== Último crash ==")
        appendLine(data.lastCrash?.trimEnd() ?: "ninguno")
        appendLine()
        appendLine("== Log ==")
        appendLine("Modo: $logMode")
        data.logLines.forEach { appendLine(it) }
    }
}
