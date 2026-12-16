package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.annotation.StringRes
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent

/**
 * Shown on top of a blocked app or site (docs/adr/0002). It only offers going back to the Android home, and for a
 * site also opening a new tab in Chrome: no button skips the block, and Back does the same as going home.
 */
class BlockScreenActivity : ComponentActivity() {
    private var request by mutableStateOf<BlockRequest?>(null)

    // Only the newest request is measured: an older listener would fire on a later frame with an old event time.
    private var latencyListener: ViewTreeObserver.OnDrawListener? = null
    private var appLabel by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        show(intent)
        val now = sytApplication.clock
        setContent {
            SytTheme {
                request?.let { BlockScreen(appLabel, it, LocalDateTime.now(now), onHome = ::goHome, onNewTab = ::openNewTab) }
            }
        }
    }

    /** The screen is reused when it is already open and another block arrives. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent)
    }

    private fun show(intent: Intent) {
        val shown = BlockRequest.from(intent)
        if (shown == null) {
            DiagnosticLog.current.error(LogComponent.BlockScreen, "Block screen opened without its data")
            finish()
            return
        }
        request = shown
        appLabel = shown.domain ?: labelOf(shown.packageName)
        logLatencyAtNextFrame(shown)
    }

    private fun labelOf(packageName: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            DiagnosticLog.current.error(LogComponent.BlockScreen, "Could not read the name of $packageName", e)
            packageName
        }

    /**
     * Logs, once, how long it took from the event to the first frame drawn with this block. A frame is forced,
     * because a request equal to the one on screen would not make Compose draw by itself.
     */
    private fun logLatencyAtNextFrame(shown: BlockRequest) {
        val view = window.decorView
        latencyListener?.let(view.viewTreeObserver::removeOnDrawListener)
        val listener = object : ViewTreeObserver.OnDrawListener {
            private var logged = false

            override fun onDraw() {
                // Another frame can be drawn before the removal below runs.
                if (logged) return
                logged = true
                val latency = SystemClock.uptimeMillis() - shown.eventUptimeMillis
                DiagnosticLog.current.info(
                    LogComponent.BlockScreen,
                    "Block screen shown for ${shown.domain?.let { "site $it" } ?: shown.packageName} in $latency ms",
                )
                // A listener can't be removed while the draw is dispatching.
                view.post { view.viewTreeObserver.removeOnDrawListener(this) }
            }
        }
        latencyListener = listener
        view.viewTreeObserver.addOnDrawListener(listener)
        view.invalidate()
    }

    /** Opens a new tab in Chrome, which leaves the blocked site behind, and closes this screen. */
    private fun openNewTab() {
        try {
            startActivity(chromeNewTabIntent())
        } catch (e: ActivityNotFoundException) {
            DiagnosticLog.current.error(LogComponent.BlockScreen, "Could not open a new tab in Chrome", e)
            return
        }
        finish()
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

@Composable
private fun BlockScreen(appLabel: String, request: BlockRequest, now: LocalDateTime, onHome: () -> Unit, onNewTab: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            val title = if (request.domain != null) R.string.block_title_site else R.string.block_title
            Text(stringResource(title, appLabel), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.block_cause, request.causeNames.joinToString(", ")))
            Text(releaseText(request.releasesAt, request.awaitsDoNotDisturb, now))
            if (request.domain != null) {
                Button(onClick = onNewTab, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.block_open_new_tab)) }
            }
            Button(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.block_home)) }
        }
    }
}

private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")
private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM")

@Composable
private fun releaseText(releasesAt: LocalDateTime?, awaitsDoNotDisturb: Boolean, now: LocalDateTime): String {
    val strings = if (awaitsDoNotDisturb) ReleaseStrings.DoNotDisturb else ReleaseStrings.Schedule
    if (releasesAt == null) return stringResource(strings.none)
    val time = releasesAt.format(TIME_FORMAT)
    return when (releasesAt.toLocalDate()) {
        now.toLocalDate() -> stringResource(strings.today, time)
        now.toLocalDate().plusDays(1) -> stringResource(strings.tomorrow, time)
        else -> stringResource(strings.date, releasesAt.format(DATE_FORMAT), time)
    }
}

/** The texts that say when the block ends, for a release that only depends on time or one that also awaits Do Not Disturb. */
private enum class ReleaseStrings(
    @StringRes val none: Int,
    @StringRes val today: Int,
    @StringRes val tomorrow: Int,
    @StringRes val date: Int,
) {
    Schedule(
        R.string.block_no_release,
        R.string.block_releases_today,
        R.string.block_releases_tomorrow,
        R.string.block_releases_date,
    ),
    DoNotDisturb(
        R.string.block_releases_dnd,
        R.string.block_releases_dnd_today,
        R.string.block_releases_dnd_tomorrow,
        R.string.block_releases_dnd_date,
    ),
}
