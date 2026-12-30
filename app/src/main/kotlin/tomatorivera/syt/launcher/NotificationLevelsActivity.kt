package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.NotificationLevel
import tomatorivera.syt.launcher.rules.SearchIndex
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SearchField
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytLazyScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.TargetIcon
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

/** Where the notification level of each app is chosen. */
class NotificationLevelsActivity : ComponentActivity() {
    private val viewModel: NotificationLevelsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.notificationLevelsViewModel() } }
    }

    private val changesViewModel: ChangesViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.changesViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        setContent { SytTheme { NotificationLevelsScreen(viewModel, changesViewModel, onBack = ::finish) } }
    }

    // In case the alarm for a pending change didn't arrive, or arrives late.
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { sytApplication.configChanges.applyDue() }
    }
}

/** The test tag of the list of the notification levels. */
const val LEVELS_LIST_TAG = "levels_list"

@Composable
private fun NotificationLevelsScreen(
    viewModel: NotificationLevelsViewModel,
    changesViewModel: ChangesViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val query = viewModel.query
    val index = remember(state?.apps) { state?.apps?.let { apps -> SearchIndex(apps) { it.label } } }
    val apps = remember(index, query) { index?.matching(query) }
    SytLazyScreen(Modifier.testTag(LEVELS_LIST_TAG)) {
        item {
            BackBar(onBack)
            ScreenTitle(stringResource(R.string.settings_notifications), Modifier.padding(top = 12.dp, bottom = 14.dp))
            TopicChanges(changesViewModel, ChangeTopic.Notifications)
            NotificationsSection(viewModel)
            SearchField(
                query,
                viewModel::onQueryChange,
                placeholder = stringResource(R.string.search_apps),
                modifier = Modifier.padding(vertical = 8.dp),
            )
            if (apps?.isEmpty() == true) Hint(stringResource(R.string.search_no_results))
        }
        items(apps.orEmpty(), key = { it.app.packageName }) { app -> LevelRow(app, viewModel) }
    }
}

@Composable
private fun LevelRow(app: AppNotificationLevel, viewModel: NotificationLevelsViewModel) {
    // The levels go under the name when there is no room for both.
    FlowRow(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).widthIn(min = 150.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TargetIcon(app.app)
            Column {
                Text(app.label, style = SytType.RowTitle)
                if (app.isWaiting) {
                    Text(stringResource(R.string.settings_rule_pending), color = SytColors.Blue, style = SytType.Small)
                }
            }
        }
        Row(Modifier.selectableGroup()) {
            NotificationLevel.entries.forEach { level ->
                val description = stringResource(R.string.notification_level_of, stringResource(level.label), app.label)
                LevelButton(level, isSelected = app.level == level, description) {
                    viewModel.setLevel(app.app, level)
                }
            }
        }
    }
}

@Composable
private fun LevelButton(level: NotificationLevel, isSelected: Boolean, description: String, onClick: () -> Unit) {
    val tint = when {
        !isSelected -> SytColors.Blocked
        level == NotificationLevel.Normal -> SytColors.Blue
        else -> SytColors.Text
    }
    Box(
        Modifier.size(44.dp)
            .background(if (isSelected) SytColors.Track else Color.Transparent, RoundedCornerShape(10.dp))
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        SytIcon(level.icon, tint = tint, size = 20.dp)
    }
}
