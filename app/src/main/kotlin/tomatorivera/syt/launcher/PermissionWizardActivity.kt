package tomatorivera.syt.launcher

import android.content.Context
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
import androidx.core.content.edit

private const val PREFERENCES = "permission_wizard"
private const val KEY_OFFERED = "offered"

/** Remembers that the wizard was offered, so it doesn't come up by itself again. */
fun markPermissionWizardOffered(context: Context) {
    context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit { putBoolean(KEY_OFFERED, true) }
}

/** Whether to bring up the wizard: only the first time it is asked, and only if some permission is missing. */
fun takePermissionWizardOffer(context: Context): Boolean {
    if (context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(KEY_OFFERED, false)) return false
    markPermissionWizardOffered(context)
    return missingPermissions(context).isNotEmpty()
}

private fun missingPermissions(context: Context): List<SystemPermission> =
    permissionStatuses(context).filter { it.state == PermissionState.Missing }.map { it.permission }

/** Goes through the missing permissions one at a time. Each step can be skipped, and is left once it is granted. */
class PermissionWizardActivity : ComponentActivity() {
    // Read again on coming back from Android's settings.
    private var missing by mutableStateOf<List<SystemPermission>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SytTheme {
                missing?.let { permissions ->
                    Wizard(
                        missing = permissions,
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
    onOpen: (SystemPermission) -> Unit,
    onOpenAppInfo: () -> Unit,
    onClose: () -> Unit,
) {
    var skipped by rememberSaveable { mutableStateOf(emptyList<SystemPermission>()) }
    val step = missing.firstOrNull { it !in skipped }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.wizard_title), style = MaterialTheme.typography.headlineMedium)
            if (step == null) {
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
