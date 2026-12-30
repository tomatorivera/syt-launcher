package tomatorivera.syt.launcher

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.ui.IconValue
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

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
        // The screen is black whatever Android's mode is, so its bars take light icons.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        show(intent)
        val now = sytApplication.clock
        setContent {
            SytTheme {
                request?.let { BlockScreen(appLabel, it, LocalDateTime.now(now), onHome = ::goHome, onNewTab = { openNewTab(LogComponent.BlockScreen) }) }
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
        appLabel = shown.domain ?: labelOf(shown.packageName, LogComponent.BlockScreen)
        logLatencyAtNextFrame(shown)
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
}

@Composable
private fun BlockScreen(appLabel: String, request: BlockRequest, now: LocalDateTime, onHome: () -> Unit, onNewTab: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        // What is said sits at the bottom, near the thumb; it scrolls when it doesn't fit.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Icon(painterResource(R.drawable.ic_lock), contentDescription = null, Modifier.size(36.dp), tint = SytColors.Secondary)
            val title = if (request.domain != null) R.string.block_title_site else R.string.block_title
            Text(stringResource(title, appLabel), style = SytType.Hero, modifier = Modifier.padding(top = 20.dp))
            FlowRow(
                modifier = Modifier.padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val release = release(request.releasesAt, request.awaitsDoNotDisturb, now)
                IconValue(release.icon, release.value, release.description)
                val causes = request.causeNames.joinToString(", ")
                IconValue(R.drawable.ic_shield, causes, stringResource(R.string.block_cause, causes))
            }
            Column(Modifier.padding(top = 64.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (request.domain != null) {
                    SytButton(
                        stringResource(R.string.block_open_new_tab),
                        onClick = onNewTab,
                        icon = R.drawable.ic_plus,
                        kind = SytButtonKind.Outlined,
                    )
                }
                SytButton(stringResource(R.string.block_home), onClick = onHome, icon = R.drawable.ic_house)
            }
        }
    }
}

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM")

/** When the block ends: [value] next to its [icon] on screen, and [description] said whole. */
private class Release(@DrawableRes val icon: Int, val value: String, val description: String)

@Composable
private fun release(releasesAt: LocalDateTime?, awaitsDoNotDisturb: Boolean, now: LocalDateTime): Release {
    val strings = if (awaitsDoNotDisturb) ReleaseStrings.DoNotDisturb else ReleaseStrings.Schedule
    val icon = if (awaitsDoNotDisturb) R.drawable.ic_moon else R.drawable.ic_lock_open
    if (releasesAt == null) {
        val none = stringResource(strings.none)
        return Release(icon, stringResource(strings.noneShown), none)
    }
    val time = releasesAt.format(rememberTimeFormatter())
    val date = releasesAt.format(DATE_FORMAT)
    val (description, moment) = when (releasesAt.toLocalDate()) {
        now.toLocalDate() -> stringResource(strings.today, time) to time
        now.toLocalDate().plusDays(1) ->
            stringResource(strings.tomorrow, time) to stringResource(R.string.block_moment_tomorrow, time)
        else -> stringResource(strings.date, date, time) to stringResource(R.string.block_moment_date, date, time)
    }
    val value = if (awaitsDoNotDisturb) stringResource(R.string.block_moment_after_dnd, moment) else moment
    return Release(icon, value, description)
}

/** The texts that say when the block ends, for a release that only depends on time or one that also awaits Do Not Disturb. */
private enum class ReleaseStrings(
    @StringRes val none: Int,
    @StringRes val noneShown: Int,
    @StringRes val today: Int,
    @StringRes val tomorrow: Int,
    @StringRes val date: Int,
) {
    Schedule(
        R.string.block_no_release,
        R.string.block_no_release_shown,
        R.string.block_releases_today,
        R.string.block_releases_tomorrow,
        R.string.block_releases_date,
    ),
    DoNotDisturb(
        R.string.block_releases_dnd,
        R.string.block_releases_dnd_shown,
        R.string.block_releases_dnd_today,
        R.string.block_releases_dnd_tomorrow,
        R.string.block_releases_dnd_date,
    ),
}
