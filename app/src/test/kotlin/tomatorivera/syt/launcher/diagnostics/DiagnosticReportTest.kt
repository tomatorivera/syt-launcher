package tomatorivera.syt.launcher.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportTest {

    private val appInfo = AppInfo(
        appName = "syt dev",
        versionName = "0.1.0-dev",
        versionCode = 7,
        isTestBuild = true,
        buildDate = "2026-12-14",
        manufacturer = "motorola",
        model = "moto g52",
        androidVersion = "13",
        apiLevel = 33,
    )

    private fun report(
        info: AppInfo = appInfo,
        lastCrash: String? = null,
        lines: List<String> = listOf("line 1", "line 2"),
        fullLog: Boolean = false,
    ) = buildReport(ReportData(info, verbose = true, lastCrash = lastCrash, logLines = lines, fullLog = fullLog))

    @Test
    fun hasTheSixSectionsInOrder() {
        val titles = report().lines().filter { it.startsWith("== ") }

        assertEquals(
            listOf(
                "== App ==",
                "== Dispositivo ==",
                "== Permisos y servicios ==",
                "== Configuración ==",
                "== Último crash ==",
                "== Log ==",
            ),
            titles,
        )
    }

    @Test
    fun describesTheAppAndTheDevice() {
        val text = report()

        assertTrue(text.contains("Versión: 0.1.0-dev (7)"))
        assertTrue(text.contains("Edición: de prueba"))
        assertTrue(text.contains("Compilada: 2026-12-14"))
        assertTrue(text.contains("Fabricante: motorola"))
        assertTrue(text.contains("Modelo: moto g52"))
        assertTrue(text.contains("Android: 13 (API 33)"))
        assertTrue(report(appInfo.copy(isTestBuild = false)).contains("Edición: diaria"))
    }

    @Test
    fun saysNoPermissionsYetAndShowsVerboseMode() {
        val text = report()

        assertTrue(text.contains("Todavía no hay ninguno."))
        assertTrue(text.contains("Modo detallado: sí"))
    }

    @Test
    fun includesTheLastCrashOrSaysNone() {
        assertTrue(report(lastCrash = "java.lang.RuntimeException: boom\n\tat X").contains("java.lang.RuntimeException: boom\n\tat X"))
        assertTrue(report().contains("== Último crash ==\nninguno\n"))
    }

    @Test
    fun theLogHeadingIsFixedAndTheModeGoesBelowIt() {
        assertTrue(report().contains("== Log ==\nModo: últimas 2 líneas\n"))
        assertTrue(report(fullLog = true).contains("== Log ==\nModo: completo\n"))
    }
}
