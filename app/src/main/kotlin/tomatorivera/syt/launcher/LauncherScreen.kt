package tomatorivera.syt.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp

/** The pages, from left to right. */
private enum class LauncherPage { Home, AllApps }

const val LAUNCHER_PAGER_TAG = "launcher-pager"

/** A fixed dark veil over the wallpaper, so the white text can be read on any picture. */
private val VEIL = Color.Black.copy(alpha = 0.55f)

/** [homeRequests] changes each time the home button is pressed with the launcher already there. */
@Composable
fun LauncherScreen(
    viewModel: LauncherViewModel,
    homeRequests: Int,
    onOpenApp: (InstalledApp) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val pager = rememberPagerState { LauncherPage.entries.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) pager.scrollToPage(LauncherPage.Home.ordinal)
    }
    // Always consumed: the home screen never closes.
    BackHandler {
        if (pager.currentPage != LauncherPage.Home.ordinal) {
            scope.launch { pager.animateScrollToPage(LauncherPage.Home.ordinal) }
        }
    }
    Box(Modifier.fillMaxSize().background(VEIL)) {
        HorizontalPager(pager, Modifier.fillMaxSize().testTag(LAUNCHER_PAGER_TAG)) { page ->
            when (LauncherPage.entries[page]) {
                LauncherPage.Home -> HomePage(viewModel.time, onOpenSettings)
                LauncherPage.AllApps -> AllAppsPage(viewModel.allApps, onOpenApp)
            }
        }
    }
}

@Composable
private fun HomePage(time: String, onOpenSettings: () -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Text(
            text = time,
            color = Color.White,
            style = MaterialTheme.typography.displayLarge,
            // Configuración takes a long press, on purpose: a tap does nothing.
            modifier = Modifier.combinedClickable(
                onLongClickLabel = stringResource(R.string.launcher_open_settings),
                onLongClick = onOpenSettings,
                onClick = {},
            ),
        )
    }
}

@Composable
private fun AllAppsPage(apps: List<InstalledApp>, onOpenApp: (InstalledApp) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        items(apps, key = { it.packageName }) { app -> AppName(app, onOpenApp) }
    }
}

/** An app as the launcher lists it: only its name. */
@Composable
private fun AppName(app: InstalledApp, onOpen: (InstalledApp) -> Unit) {
    Text(
        text = app.label,
        color = Color.White,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.fillMaxWidth().clickable { onOpen(app) }.padding(horizontal = 24.dp, vertical = 12.dp),
    )
}
