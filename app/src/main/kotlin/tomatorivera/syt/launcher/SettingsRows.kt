package tomatorivera.syt.launcher

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.RETENTION_DAY_OPTIONS
import tomatorivera.syt.launcher.ui.ItemRow
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** An entry of Settings: what it is about and how it stands, leading to where it is changed. */
@Composable
fun SettingsRow(@DrawableRes icon: Int, title: String, value: String?, onClick: () -> Unit) {
    ItemRow(title = title, onClick = onClick, minHeight = 56.dp, leading = { SytIcon(icon) }) {
        // Bounded, so that with a large font a long value doesn't squeeze the title.
        value?.let {
            Text(
                it,
                Modifier.widthIn(max = 130.dp),
                color = SytColors.Tertiary,
                style = SytType.Secondary,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
internal fun RulesRow(viewModel: RulesViewModel) {
    val rules by viewModel.rules.collectAsState()
    val context = LocalContext.current
    val active = rules.orEmpty().count { it.isActive }
    SettingsRow(
        R.drawable.ic_shield,
        stringResource(R.string.settings_rules),
        pluralStringResource(R.plurals.settings_rules_active, active, active),
    ) { context.startActivity(Intent(context, RulesActivity::class.java)) }
}

@Composable
internal fun ManualBlocksRow(viewModel: ManualBlocksViewModel) {
    val blocks by viewModel.manualBlocks.collectAsState()
    val context = LocalContext.current
    val time = rememberTimeFormatter()
    val loaded = blocks.orEmpty()
    val state = when (loaded.size) {
        0 -> null
        1 -> loaded.single().end.format(time)
        else -> stringResource(R.string.settings_manual_blocks_count, loaded.size)
    }
    SettingsRow(R.drawable.ic_ban, stringResource(R.string.settings_manual_blocks), state) {
        context.startActivity(Intent(context, ManualBlockActivity::class.java))
    }
}

@Composable
internal fun ReasonPromptsRow(viewModel: ReasonPromptsViewModel) {
    val targets by viewModel.targets.collectAsState()
    val context = LocalContext.current
    val summary = LocalResources.current.targetsSummary(targets.orEmpty())
    SettingsRow(R.drawable.ic_message_circle_question_mark, stringResource(R.string.settings_reason_prompts), summary) {
        context.startActivity(Intent(context, ReasonPromptsActivity::class.java))
    }
}

@Composable
internal fun FavoritesRow(viewModel: FavoritesViewModel) {
    val favorites by viewModel.favorites.collectAsState()
    val context = LocalContext.current
    SettingsRow(R.drawable.ic_star, stringResource(R.string.settings_favorites), favorites.size.toString()) {
        context.startActivity(Intent(context, FavoritesActivity::class.java))
    }
}

@Composable
internal fun WallpaperRow() {
    val context = LocalContext.current
    val wallpaper by context.sytApplication.wallpaperStore.wallpaper.collectAsState()
    val state = if (wallpaper.image != null) R.string.settings_wallpaper_row_own else R.string.settings_wallpaper_row_system
    SettingsRow(R.drawable.ic_image, stringResource(R.string.settings_wallpaper), stringResource(state)) {
        context.startActivity(Intent(context, WallpaperActivity::class.java))
    }
}

@Composable
internal fun HomeScreenRow(isHomeScreen: Boolean, onChoose: () -> Unit) {
    val state = if (isHomeScreen) R.string.settings_home_screen_active else R.string.settings_home_screen_inactive
    SettingsRow(R.drawable.ic_house, stringResource(R.string.settings_home_screen), stringResource(state), onChoose)
}

@Composable
internal fun NotificationLevelsRow(viewModel: NotificationLevelsViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val summary = state?.let { current ->
        if (current.isInitialChoiceMade) {
            current.apps.count { it.level == NotificationLevel.Normal }.toString()
        } else {
            stringResource(R.string.settings_notifications_choice_pending)
        }
    }
    SettingsRow(R.drawable.ic_bell, stringResource(R.string.settings_notifications_row), summary) {
        context.startActivity(Intent(context, NotificationLevelsActivity::class.java))
    }
}

/** How long filtered notifications are kept, chosen right here. */
@Composable
internal fun RetentionRow(viewModel: NotificationLevelsViewModel) {
    val retentionDays by viewModel.retentionDays.collectAsState()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val days = pluralStringResource(R.plurals.settings_notifications_retention_days, retentionDays, retentionDays)
    SettingsRow(R.drawable.ic_trash_2, stringResource(R.string.settings_notifications_retention_row), days) { choosing = true }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(stringResource(R.string.settings_notifications_retention)) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    RETENTION_DAY_OPTIONS.forEach { option ->
                        ItemRow(
                            title = pluralStringResource(R.plurals.settings_notifications_retention_days, option, option),
                            modifier = Modifier.selectable(selected = option == retentionDays, role = Role.RadioButton) {
                                choosing = false
                                viewModel.setRetentionDays(option)
                            },
                            minHeight = 48.dp,
                        ) { RadioButton(selected = option == retentionDays, onClick = null) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}

@Composable
internal fun HistoryRow() {
    val context = LocalContext.current
    val attempts by remember { context.sytApplication.attemptsThisWeek() }.collectAsStateWithLifecycle(null)
    SettingsRow(R.drawable.ic_history, stringResource(R.string.history_title), attempts?.toString()) {
        context.startActivity(Intent(context, HistoryActivity::class.java))
    }
}

@Composable
internal fun DiagnosticsRow(missing: Int) {
    val context = LocalContext.current
    val state = if (missing > 0) pluralStringResource(R.plurals.settings_diagnostics_missing, missing, missing) else null
    SettingsRow(R.drawable.ic_activity, stringResource(R.string.settings_diagnostics), state) {
        context.startActivity(Intent(context, DiagnosticsActivity::class.java))
    }
}
