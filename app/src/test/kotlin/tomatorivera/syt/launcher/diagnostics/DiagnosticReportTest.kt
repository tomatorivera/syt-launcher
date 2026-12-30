package tomatorivera.syt.launcher.diagnostics

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tomatorivera.syt.launcher.rules.BlockDuringRule
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.RuleType
import tomatorivera.syt.launcher.rules.Target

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
        permissions: List<PermissionReport> = emptyList(),
        exactAlarms: Boolean = true,
        doNotDisturbActive: Boolean = false,
        nextReevaluation: LocalDateTime? = null,
        rules: RulesSummary = RulesSummary(emptyMap<RuleType, Int>(), 0),
        essentialPackages: Set<String> = emptySet(),
        manualBlockEnds: List<LocalDateTime> = emptyList(),
        reasonPromptCount: Int = 0,
        domainTargets: Int = 0,
        chromeAddressBarRead: Boolean? = null,
        notificationLevels: Map<NotificationLevel, Int> = emptyMap(),
        defaultNotificationLevel: NotificationLevel = NotificationLevel.Normal,
    ) = buildReport(
        ReportData(
            info,
            verbose = true,
            permissions = permissions,
            exactAlarmsAllowed = exactAlarms,
            doNotDisturbActive = doNotDisturbActive,
            nextReevaluation = nextReevaluation,
            rules = rules,
            notificationLevels = notificationLevels,
            defaultNotificationLevel = defaultNotificationLevel,
            essentialPackages = essentialPackages,
            domainTargets = domainTargets,
            chromeAddressBarRead = chromeAddressBarRead,
            manualBlockEnds = manualBlockEnds,
            pendingChangeDues = emptyList(),
            undoableChangeCount = 0,
            reasonPromptCount = reasonPromptCount,
            minReasonLength = 50,
            lastCrash = lastCrash,
            logLines = lines,
            fullLog = fullLog,
        ),
    )

    @Test
    fun saysWhichNotificationLevelTheAppsWithoutOneHave() {
        assertTrue(report().contains("Nivel de notificación por defecto: Normal"))

        val text = report(
            notificationLevels = mapOf(NotificationLevel.Normal to 3),
            defaultNotificationLevel = NotificationLevel.Filtered,
        )

        assertTrue(text.contains("Nivel de notificación por defecto: Filtrada"))
        assertTrue(text.contains("Apps con notificaciones normales elegidas: 3"))
    }

    @Test
    fun countsTheAppsByNotificationLevel() {
        val text = report(notificationLevels = mapOf(NotificationLevel.Filtered to 2, NotificationLevel.Ignored to 1))

        assertTrue(text.contains("Apps con notificaciones filtradas: 2"))
        assertTrue(text.contains("Apps con notificaciones ignoradas: 1"))
    }

    @Test
    fun countsTheDomainTargetsWithoutNamingThem() {
        assertTrue(report(domainTargets = 3).contains("Sitios como objetivo: 3"))
        assertTrue(report(reasonPromptCount = 2).contains("Objetivos con pedido de razón: 2"))
        assertTrue(report().contains("Mínimo de caracteres de la razón: 50"))
    }

    @Test
    fun saysWhetherTheLastReadOfTheChromeBarWorked() {
        assertTrue(report().contains("Barra de direcciones de Chrome: sin lecturas"))
        assertTrue(report(chromeAddressBarRead = true).contains("Barra de direcciones de Chrome: la última lectura funcionó"))
        assertTrue(report(chromeAddressBarRead = false).contains("Barra de direcciones de Chrome: la última lectura no encontró la barra"))
    }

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
    fun showsTheExactAlarmsAndTheNextReevaluation() {
        assertTrue(report().contains("Alarmas exactas: permitidas"))
        assertTrue(report(exactAlarms = false).contains("Alarmas exactas: no permitidas"))
        assertTrue(report().contains("Próxima reevaluación: ninguna"))
        assertTrue(report(nextReevaluation = LocalDateTime.of(2026, 12, 15, 17, 0)).contains("Próxima reevaluación: 2026-12-15T17:00"))
    }

    @Test
    fun listsEveryPermissionWithItsState() {
        val permissions = listOf(PermissionReport("Servicio de control", "Falta"), PermissionReport("Pantalla de inicio", "Activo"))

        val text = report(permissions = permissions)

        assertTrue(text.contains("== Permisos y servicios ==\nServicio de control: Falta\nPantalla de inicio: Activo\n"))
    }

    @Test
    fun summarisesTheRulesByTypeAndHowManyAreActiveWithoutNames() {
        val rule = { id: Long, name: String, active: Boolean ->
            BlockDuringRule(id, name, active, setOf(Target.App("com.secret.app")), emptyList())
        }
        val text = report(rules = summarize(listOf(rule(1, "Secret night", true), rule(2, "Secret work", false))))

        assertTrue(text.contains("Reglas: 2 (1 activas)\n  BlockDuring: 2\n"))
        assertFalse(text.contains("Secret"))
        assertFalse(text.contains("com.secret.app"))
    }

    @Test
    fun saysThereAreNoRulesWhenThereAreNone() {
        assertTrue(report().contains("Reglas: 0 (0 activas)\n"))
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

    @Test
    fun listsTheEssentialPackagesSorted() {
        val text = report(essentialPackages = setOf("com.b.phone", "com.a.home"))

        assertTrue(text.contains("Apps esenciales: com.a.home, com.b.phone"))
    }

    @Test
    fun countsTheManualBlocksInProgressWithTheirEndsAndNoAppNames() {
        val text = report(manualBlockEnds = listOf(LocalDateTime.of(2026, 12, 15, 18, 0), LocalDateTime.of(2026, 12, 16, 9, 30)))

        assertTrue(text.contains("Bloqueos manuales en curso: 2 (hasta 2026-12-15T18:00, 2026-12-16T09:30)"))
    }

    @Test
    fun saysWhenThereAreNoManualBlocks() {
        assertTrue(report().contains("Bloqueos manuales en curso: 0"))
    }

    @Test
    fun saysWhetherDoNotDisturbIsOnAndHowManyRulesOfThatTypeThereAre() {
        val rules = RulesSummary(mapOf(RuleType.DoNotDisturb to 2, RuleType.BlockDuring to 1), 3)

        val on = report(doNotDisturbActive = true, rules = rules)

        assertTrue(on.contains("No molestar: activo"))
        assertTrue(on.contains("Reglas \"No molestar\": 2"))
        assertTrue(report().contains("No molestar: inactivo"))
        assertTrue(report().contains("Reglas \"No molestar\": 0"))
    }
}
