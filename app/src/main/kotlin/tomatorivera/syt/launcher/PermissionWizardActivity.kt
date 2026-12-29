package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

fun missingPermissions(context: Context): List<SystemPermission> =
    permissionStatuses(context).filter { it.state == PermissionState.Missing }.map { it.permission }

/** Goes through the missing permissions one at a time. Each step can be skipped, and is left once it is granted. */
class PermissionWizardActivity : ComponentActivity() {
    // Read again on coming back from Android's settings.
    private var missing by mutableStateOf<List<SystemPermission>?>(null)

    // Null until it is read, off the main thread.
    private var isChoiceMade by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            sytApplication.notificationRepository.levels.collect { isChoiceMade = it.isInitialChoiceMade }
        }
        setContent {
            SytTheme {
                val permissions = missing
                val choiceMade = isChoiceMade
                if (permissions != null && choiceMade != null) {
                    Wizard(
                        missing = permissions,
                        // Once the access it needs is given.
                        isChoiceOffered = !choiceMade && SystemPermission.Notifications !in permissions,
                        onChoose = { startActivity(Intent(this, InitialChoiceActivity::class.java)) },
                        onOpen = { openSystemSettings(it.settingsIntent(this)) },
                        onOpenAppInfo = { openSystemSettings(appInfoIntent(this)) },
                        onClose = ::finish,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        missing = missingPermissions(this)
    }
}

@Composable
private fun Wizard(
    missing: List<SystemPermission>,
    isChoiceOffered: Boolean,
    onChoose: () -> Unit,
    onOpen: (SystemPermission) -> Unit,
    onOpenAppInfo: () -> Unit,
    onClose: () -> Unit,
) {
    var skipped by rememberSaveable { mutableStateOf(emptyList<SystemPermission>()) }
    var choiceSkipped by rememberSaveable { mutableStateOf(false) }
    val step = missing.firstOrNull { it !in skipped }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.wizard_title), style = MaterialTheme.typography.headlineMedium)
            if (step == null && isChoiceOffered && !choiceSkipped) {
                Text(stringResource(R.string.wizard_choose_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.wizard_choose_purpose))
                Button(onClick = onChoose, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.wizard_choose_apps))
                }
                TextButton(onClick = { choiceSkipped = true }) { Text(stringResource(R.string.wizard_skip)) }
            } else if (step == null) {
                Text(stringResource(R.string.wizard_done))
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wizard_close)) }
            } else {
                Text(stringResource(step.title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(step.purpose))
                PermissionButtons(step, PermissionState.Missing, onOpen, onOpenAppInfo)
                TextButton(onClick = { skipped = skipped + step }) { Text(stringResource(R.string.wizard_skip)) }
            }
        }
    }
}
