package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.Target

/**
 * The essential apps (Phone, Messages, Settings, the launcher and syt itself), which can never be a target.
 * Their packages depend on what the user has set as default, so [refresh] reads them again from the system; it is
 * called when the control service connects, when packages change and when the phone is unlocked.
 */
class EssentialApps(private val context: Context) {
    /** The last set read; until the first [refresh] it only holds syt, which is known without asking the system. */
    @Volatile
    var targets: Set<Target> = ownTargets()
        private set

    /**
     * Reads the essential packages from the system, keeps them and returns them. Call it off the main thread. It is
     * synchronized because several refreshes can run at once (connecting, unlocking, a package change): without it, one
     * that read the system earlier could store its result after a later one and leave the older set.
     */
    @Synchronized
    fun refresh(): Set<Target> {
        val packages = buildSet {
            addAll(ownPackages())
            addAll(phoneAndMessages())
            resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))?.let(::add)
            androidSettings()?.let(::add)
        }
        val fresh = packages.map { Target.App(it) }.toSet()
        if (fresh != targets) {
            DiagnosticLog.current.info(LogComponent.Rules, "Essential apps recalculated: ${packages.sorted().joinToString()}")
        }
        targets = fresh
        return fresh
    }

    /** The apps of calls and messages the user has set as default. Call it off the main thread. */
    fun phoneAndMessages(): Set<String> = listOfNotNull(
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
        Telephony.Sms.getDefaultSmsPackage(context),
    ).toSet()

    /** Android's Settings. Call it off the main thread. */
    fun androidSettings(): String? = resolvePackage(Intent(Settings.ACTION_SETTINGS))

    private fun resolvePackage(intent: Intent): String? =
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

    private fun ownTargets(): Set<Target> = ownPackages().map { Target.App(it) }.toSet()

    /** syt in both of its builds. */
    private fun ownPackages(): Set<String> {
        val base = context.packageName.removeSuffix(TEST_BUILD_SUFFIX)
        return setOf(base, base + TEST_BUILD_SUFFIX)
    }

    private companion object {
        const val TEST_BUILD_SUFFIX = ".dev"
    }
}
