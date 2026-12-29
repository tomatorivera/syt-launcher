package tomatorivera.syt.launcher

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.diagnostics.DiagnosticLog
import tomatorivera.syt.launcher.diagnostics.LogComponent
import tomatorivera.syt.launcher.rules.ReasonError
import tomatorivera.syt.launcher.rules.Target

/**
 * Shown on top of an app or site with a reason prompt when an entry into it starts (docs/adr/0002). The only way in is
 * writing a reason; Back and "Volver al inicio" leave. It closes as soon as it is no longer visible, so it is never
 * found stale: the control service asks again when the target comes back.
 */
class ReasonScreenActivity : ComponentActivity() {
    private val viewModel: ReasonScreenViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReasonScreenViewModel(sytApplication.reasonRepository, sytApplication.clock, DiagnosticLog.current)
            }
        }
    }

    private var appLabel by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.acceptedTargets.collect {
                    sytApplication.controlService?.onReasonAccepted(it)
                    finish()
                }
            }
        }
        show(intent)
        setContent {
            SytTheme {
                viewModel.target?.let {
                    ReasonScreen(appLabel, it is Target.Domain, viewModel, onHome = ::goHome, onNewTab = ::openNewTab)
                }
            }
        }
    }

    /** The screen is reused when it is already open and it is asked for again. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.target?.let { sytApplication.controlService?.onReasonScreenShown(it) }
    }

    // Paused is already no longer asking: it comes before the events of whatever takes the screen's place.
    override fun onPause() {
        sytApplication.controlService?.onReasonScreenHidden()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    private fun show(intent: Intent) {
        val target = targetIn(intent)
        if (target == null) {
            DiagnosticLog.current.error(LogComponent.BlockScreen, "Reason screen opened without its target")
            finish()
            return
        }
        appLabel = when (target) {
            is Target.App -> labelOf(target.packageName)
            is Target.Domain -> target.name
        }
        viewModel.show(target)
        DiagnosticLog.current.info(LogComponent.BlockScreen, "Reason screen shown for ${target.logName}")
    }

    private fun labelOf(packageName: String): String =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            DiagnosticLog.current.error(LogComponent.BlockScreen, "Could not read the name of $packageName", e)
            packageName
        }

    /** Opens a new tab in Chrome, which leaves the site behind, and closes this screen. */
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

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_DOMAIN = "domain"

        /** The intent that opens the screen to ask about [target], in its own task and out of recents. */
        fun intent(context: Context, target: Target): Intent {
            val intent = Intent(context, ReasonScreenActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            return when (target) {
                is Target.App -> intent.putExtra(EXTRA_PACKAGE, target.packageName)
                is Target.Domain -> intent.putExtra(EXTRA_DOMAIN, target.name)
            }
        }

        /** The target carried by [intent], or null if it carries none. */
        fun targetIn(intent: Intent): Target? =
            intent.getStringExtra(EXTRA_PACKAGE)?.let { Target.App(it) }
                ?: intent.getStringExtra(EXTRA_DOMAIN)?.let { Target.Domain(it) }
    }
}

@Composable
private fun ReasonScreen(
    appLabel: String,
    isSite: Boolean,
    viewModel: ReasonScreenViewModel,
    onHome: () -> Unit,
    onNewTab: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(modifier = Modifier.fillMaxSize()) {
        // The safe drawing insets include the keyboard, so it never covers the field or the buttons.
        Column(
            modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(stringResource(R.string.reason_title, appLabel), style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = viewModel.text,
                onValueChange = viewModel::onTextChange,
                label = { Text(stringResource(R.string.reason_label)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            viewModel.minLength?.let { minimum ->
                Text(stringResource(R.string.reason_counter, viewModel.length, minimum))
                if (viewModel.text.isNotBlank()) {
                    viewModel.errors.forEach { Text(errorText(it, minimum), color = MaterialTheme.colorScheme.error) }
                }
            }
            if (viewModel.saveFailed) {
                Text(stringResource(R.string.reason_save_failed), color = MaterialTheme.colorScheme.error)
            }
            Button(onClick = viewModel::enter, enabled = viewModel.canEnter, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.reason_enter))
            }
            if (isSite) {
                OutlinedButton(onClick = onNewTab, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.block_open_new_tab))
                }
            }
            OutlinedButton(onClick = onHome, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.block_home)) }
        }
    }
}

@Composable
private fun errorText(error: ReasonError, minLength: Int): String =
    when (error) {
        ReasonError.TooShort -> stringResource(R.string.reason_error_too_short, minLength)
        ReasonError.NoSpaces -> stringResource(R.string.reason_error_no_spaces)
        ReasonError.RepeatedCharacter -> stringResource(R.string.reason_error_repeated_character)
        ReasonError.DominantCharacter -> stringResource(R.string.reason_error_dominant_character)
        ReasonError.UsedToday -> stringResource(R.string.reason_error_used_today)
    }
