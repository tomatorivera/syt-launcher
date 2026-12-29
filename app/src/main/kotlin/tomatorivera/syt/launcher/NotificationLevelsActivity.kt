package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import tomatorivera.syt.launcher.rules.NotificationLevel

/** Where the notification level of each app is chosen. */
class NotificationLevelsActivity : ComponentActivity() {
    private val viewModel: NotificationLevelsViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.notificationLevelsViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SytTheme { NotificationLevelsScreen(viewModel) } }
    }
}

@Composable
private fun NotificationLevelsScreen(viewModel: NotificationLevelsViewModel) {
    val state by viewModel.state.collectAsState()
    Surface(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.safeDrawingPadding().padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = stringResource(R.string.settings_notifications),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            items(state?.apps.orEmpty(), key = { it.app.packageName }) { app ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(app.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NotificationLevel.entries.forEach { level ->
                            val name = stringResource(level.label)
                            val description = stringResource(R.string.notification_level_of, name, app.label)
                            FilterChip(
                                selected = app.level == level,
                                onClick = { viewModel.setLevel(app.app, level) },
                                enabled = !app.isLocked,
                                label = { Text(name) },
                                modifier = Modifier.semantics { contentDescription = description },
                            )
                        }
                    }
                    if (app.isLocked) {
                        Text(stringResource(R.string.settings_rule_pending), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
