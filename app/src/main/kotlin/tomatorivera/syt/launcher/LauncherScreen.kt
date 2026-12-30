package tomatorivera.syt.launcher

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.data.InstalledApp
import tomatorivera.syt.launcher.data.Wallpaper
import tomatorivera.syt.launcher.ui.AppIcon
import tomatorivera.syt.launcher.ui.ScreenHeader
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytType

/** The pages, from left to right. */
private enum class LauncherPage { Notifications, Home, AllApps }

const val LAUNCHER_PAGER_TAG = "launcher-pager"

private const val BLOCKED_ICON_ALPHA = 0.45f
private const val BEHIND_MENU_ALPHA = 0.25f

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
    val pager = rememberPagerState(initialPage = LauncherPage.Home.ordinal) { LauncherPage.entries.size }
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
    // The favorites sit at the bottom; when everything doesn't fit, as in landscape or with a large font, it scrolls.
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = time,
                color = SytColors.White,
                style = SytType.Clock,
                // One line: a long time, as with "a. m.", or a large font shrinks it instead.
                autoSize = TextAutoSize.StepBased(minFontSize = 32.sp, maxFontSize = SytType.Clock.fontSize, stepSize = 1.sp),
                maxLines = 1,
                softWrap = false,
                // Configuración takes a long press, on purpose: a tap does nothing.
                modifier = Modifier.combinedClickable(
                    onLongClickLabel = stringResource(R.string.launcher_open_settings),
                    onLongClick = onOpenSettings,
                    onClick = {},
                ),
            )
            belowTime()
        }
        // Apart from what is above also when the page scrolls.
        Column(Modifier.padding(top = 24.dp)) {
            favorites.forEach { app -> key(app.packageName) { FavoriteName(app, actions) } }
        }
    }
}

@Composable
private fun AllAppsPage(apps: List<InstalledApp>, actions: AppActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
    ) {
        item { ScreenHeader(stringResource(R.string.launcher_all_apps), Modifier.padding(bottom = 8.dp)) }
        items(apps, key = { it.packageName }) { app -> AppRow(app, actions) }
    }
}

/** A favorite: only its name, large. */
@Composable
private fun FavoriteName(app: InstalledApp, actions: AppActions) {
    AppEntry(app, isFavorite = true, actions) { isBlocked ->
        Text(
            text = app.label,
            color = if (isBlocked) SytColors.Blocked else SytColors.Text,
            style = SytType.Favorite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (isBlocked) Lock(20.dp)
    }
}

/** An app of the whole list: its icon and its name. */
@Composable
private fun AppRow(app: InstalledApp, actions: AppActions) {
    AppEntry(app, isFavorite = false, actions) { isBlocked ->
        AppIcon(
            app.packageName,
            app.activityName,
            40.dp,
            Modifier.padding(end = 4.dp),
            // The icon steps back, not its square.
            iconAlpha = if (isBlocked) BLOCKED_ICON_ALPHA else 1f,
        )
        Text(
            text = app.label,
            color = if (isBlocked) SytColors.Blocked else SytColors.Text,
            style = SytType.AppName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isBlocked) Lock(18.dp)
    }
}

/** The row says it is blocked, so the lock says nothing on its own. */
@Composable
private fun Lock(size: Dp) {
    Icon(painterResource(R.drawable.ic_lock), contentDescription = null, Modifier.size(size), tint = SytColors.Blocked)
}

/** What the rows of both pages do: open on a tap, their menu on a long press. */
@Composable
private fun AppEntry(
    app: InstalledApp,
    isFavorite: Boolean,
    actions: AppActions,
    content: @Composable RowScope.(isBlocked: Boolean) -> Unit,
) {
    // A blocked app keeps its place and still opens: the block screen explains why.
    val isBlocked = app.packageName in actions.blocked
    val blockedDescription = stringResource(R.string.launcher_app_blocked)
    // With a menu open, the other apps step back.
    val isBehindAMenu = actions.menuFor != null && actions.menuFor != app.packageName
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (isBehindAMenu) BEHIND_MENU_ALPHA else 1f)
                .combinedClickable(
                    onLongClickLabel = stringResource(R.string.launcher_app_menu),
                    onLongClick = { actions.onMenu(app.packageName) },
                    onClick = { actions.onOpen(app) },
                )
                .semantics { if (isBlocked) stateDescription = blockedDescription }
                .heightIn(min = if (isFavorite) 56.dp else 60.dp)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(isBlocked) }
        DropdownMenu(
            expanded = actions.menuFor == app.packageName,
            onDismissRequest = { actions.onMenu(null) },
            modifier = Modifier.width(260.dp),
            shape = RoundedCornerShape(12.dp),
        ) {
            val label = if (isFavorite) R.string.launcher_remove_favorite else R.string.launcher_add_favorite
            MenuItem(if (isFavorite) R.drawable.ic_star_off else R.drawable.ic_star, stringResource(label)) {
                actions.onMenu(null)
                if (isFavorite) actions.onRemoveFavorite(app.packageName) else actions.onAddFavorite(app.packageName)
            }
            MenuItem(R.drawable.ic_info, stringResource(R.string.launcher_app_info)) {
                actions.onMenu(null)
                actions.onOpenInfo(app)
            }
        }
    }
}

@Composable
private fun MenuItem(@DrawableRes icon: Int, text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = SytType.Body, color = SytColors.Text) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = SytColors.Secondary) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    )
}
