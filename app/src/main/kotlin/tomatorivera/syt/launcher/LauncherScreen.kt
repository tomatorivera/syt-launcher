package tomatorivera.syt.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.Wallpaper

/** The pages, from left to right. */
private enum class LauncherPage { Home, AllApps, Notifications }

const val LAUNCHER_PAGER_TAG = "launcher-pager"

private const val BLOCKED_ALPHA = 0.38f

/** [homeRequests] changes each time the home button is pressed with the launcher already there. */
@Composable
fun LauncherScreen(
    viewModel: LauncherViewModel,
    notifications: FilteredNotificationsViewModel,
    homeRequests: Int,
    onOpenApp: (InstalledApp) -> Unit,
    onOpenNotification: (FilteredItem) -> Unit,
    onOpenAppInfo: (InstalledApp) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotice: (Notice) -> Unit,
) {
    val pager = rememberPagerState { LauncherPage.entries.size }
    val scope = rememberCoroutineScope()
    // The app whose long press menu is open, by package.
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    // What the list showed when discarding all was asked for, each a key and when it was stored.
    var discarding by rememberSaveable { mutableStateOf<List<Pair<String, Long>>?>(null) }
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) {
            menuFor = null
            discarding = null
            pager.scrollToPage(LauncherPage.Home.ordinal)
        }
    }
    // Always consumed: the home screen never closes.
    BackHandler {
        if (pager.currentPage != LauncherPage.Home.ordinal) {
            scope.launch { pager.animateScrollToPage(LauncherPage.Home.ordinal) }
        }
    }
    val actions = AppActions(
        menuFor = menuFor,
        blocked = viewModel.blocked,
        onMenu = { menuFor = it },
        onOpen = onOpenApp,
        onOpenInfo = onOpenAppInfo,
        onAddFavorite = viewModel::addFavorite,
        onRemoveFavorite = viewModel::removeFavorite,
    )
    Box(Modifier.fillMaxSize().wallpaper(viewModel.wallpaper)) {
        HorizontalPager(pager, Modifier.fillMaxSize().testTag(LAUNCHER_PAGER_TAG)) { page ->
            when (LauncherPage.entries[page]) {
                LauncherPage.Home -> HomePage(viewModel.time, viewModel.favorites, actions, onOpenSettings) {
                    viewModel.dayUsage?.let { DayUsageSummary(it) }
                    LauncherNotices(viewModel.notices, onOpenNotice)
                }
                LauncherPage.AllApps -> AllAppsPage(viewModel.allApps, actions)
                LauncherPage.Notifications -> FilteredNotificationsPage(
                    notifications,
                    onOpen = onOpenNotification,
                    onDiscardAll = {
                        discarding = notifications.items.orEmpty().map { it.key to it.storedAt }
                    },
                )
            }
        }
    }
    discarding?.let { shown ->
        DiscardAllDialog(
            onConfirm = {
                discarding = null
                notifications.discardAll(shown)
            },
            onDismiss = { discarding = null },
        )
    }
}

/**
 * The background chosen by the user: their image, or nothing so the system's wallpaper shows through, and over either
 * a dark veil so the white text can be read.
 */
@Composable
private fun Modifier.wallpaper(wallpaper: Wallpaper): Modifier {
    val image = wallpaper.image
    val painter = remember(image) { image?.let { BitmapPainter(it.asImageBitmap()) } }
    val picture = if (painter == null) this else paint(painter, contentScale = ContentScale.Crop)
    return picture.background(Color.Black.copy(alpha = wallpaper.veil / 100f))
}

/** What an app in either page does, and which one has its menu open. */
private class AppActions(
    val menuFor: String?,
    val blocked: Set<String>,
    val onMenu: (String?) -> Unit,
    val onOpen: (InstalledApp) -> Unit,
    val onOpenInfo: (InstalledApp) -> Unit,
    val onAddFavorite: (String) -> Unit,
    val onRemoveFavorite: (String) -> Unit,
)

@Composable
private fun HomePage(
    time: String,
    favorites: List<InstalledApp>,
    actions: AppActions,
    onOpenSettings: () -> Unit,
    belowTime: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 24.dp)) {
        Text(
            text = time,
            color = Color.White,
            style = MaterialTheme.typography.displayLarge,
            // Configuración takes a long press, on purpose: a tap does nothing.
            modifier = Modifier.padding(horizontal = 24.dp).combinedClickable(
                onLongClickLabel = stringResource(R.string.launcher_open_settings),
                onLongClick = onOpenSettings,
                onClick = {},
            ),
        )
        belowTime()
        LazyColumn(contentPadding = PaddingValues(vertical = 16.dp)) {
            items(favorites, key = { it.packageName }) { app -> AppName(app, isFavorite = true, actions) }
        }
    }
}

@Composable
private fun AllAppsPage(apps: List<InstalledApp>, actions: AppActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(vertical = 16.dp),
    ) {
        items(apps, key = { it.packageName }) { app -> AppName(app, isFavorite = false, actions) }
    }
}

/** An app as the launcher lists it: only its name. A long press opens its menu. */
@Composable
private fun AppName(app: InstalledApp, isFavorite: Boolean, actions: AppActions) {
    // A blocked app keeps its place and still opens: the block screen explains why.
    val isBlocked = app.packageName in actions.blocked
    val blockedDescription = stringResource(R.string.launcher_app_blocked)
    Box {
        Text(
            text = app.label,
            color = if (isBlocked) Color.White.copy(alpha = BLOCKED_ALPHA) else Color.White,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.launcher_app_menu),
                    onLongClick = { actions.onMenu(app.packageName) },
                    onClick = { actions.onOpen(app) },
                )
                .semantics { if (isBlocked) stateDescription = blockedDescription }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
        DropdownMenu(expanded = actions.menuFor == app.packageName, onDismissRequest = { actions.onMenu(null) }) {
            val label = if (isFavorite) R.string.launcher_remove_favorite else R.string.launcher_add_favorite
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                onClick = {
                    actions.onMenu(null)
                    if (isFavorite) actions.onRemoveFavorite(app.packageName) else actions.onAddFavorite(app.packageName)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.launcher_app_info)) },
                onClick = {
                    actions.onMenu(null)
                    actions.onOpenInfo(app)
                },
            )
        }
    }
}
