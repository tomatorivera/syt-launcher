package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import tomatorivera.syt.launcher.ui.AppIcon
import tomatorivera.syt.launcher.ui.IconSquare
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytType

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
                    ReasonScreen(it, appLabel, viewModel, onHome = ::goHome, onNewTab = { openNewTab(LogComponent.ReasonScreen) })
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
            DiagnosticLog.current.error(LogComponent.ReasonScreen, "Reason screen opened without its target")
            finish()
            return
        }
        appLabel = when (target) {
            is Target.App -> labelOf(target.packageName, LogComponent.ReasonScreen)
            is Target.Domain -> target.name
        }
        viewModel.show(target)
        DiagnosticLog.current.info(LogComponent.ReasonScreen, "Reason screen shown for ${target.logName}")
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
    target: Target,
    appLabel: String,
    viewModel: ReasonScreenViewModel,
    onHome: () -> Unit,
    onNewTab: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        // The safe drawing insets include the keyboard, so it never covers the field or the buttons; what doesn't fit
        // above it scrolls.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                when (target) {
                    is Target.App -> AppIcon(target.packageName, activityName = null, 48.dp)
                    is Target.Domain -> IconSquare(48.dp) {
                        Icon(painterResource(R.drawable.ic_globe), contentDescription = null, Modifier.size(24.dp))
                    }
                }
                Text(
                    stringResource(R.string.reason_title, appLabel),
                    style = SytType.Question,
                    modifier = Modifier.padding(top = 18.dp),
                )
                ReasonField(viewModel)
            }
            Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (target is Target.Domain) {
                    SytButton(
                        stringResource(R.string.block_open_new_tab),
                        onClick = onNewTab,
                        icon = R.drawable.ic_plus,
                        kind = SytButtonKind.Outlined,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedIconButton(
                        onClick = onHome,
                        modifier = Modifier.size(52.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SytColors.Outline),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_house),
                            stringResource(R.string.block_home),
                            Modifier.size(20.dp),
                            tint = SytColors.Text,
                        )
                    }
                    SytButton(
                        stringResource(R.string.reason_enter),
                        onClick = viewModel::enter,
                        kind = SytButtonKind.Accent,
                        enabled = viewModel.canEnter,
                    )
                }
            }
        }
    }
}

/** Where the reason is written, how far it is from the minimum and what is wrong with it. */
@Composable
private fun ReasonField(viewModel: ReasonScreenViewModel) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val label = stringResource(R.string.reason_label)
    BasicTextField(
        value = viewModel.text,
        onValueChange = viewModel::onTextChange,
        textStyle = SytType.Input.copy(color = SytColors.White),
        cursorBrush = SolidColor(SytColors.Blue),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        minLines = 2,
        maxLines = 6,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp)
            .focusRequester(focus)
            .semantics { contentDescription = label },
        decorationBox = { field ->
            Box {
                if (viewModel.text.isEmpty()) Text(label, color = SytColors.Tertiary, style = SytType.Input)
                field()
            }
        },
    )
    val minimum = viewModel.minLength
    if (minimum != null) {
        val written = (viewModel.length.toFloat() / minimum).coerceIn(0f, 1f)
        Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(2.dp).background(SytColors.Track)) {
            Box(Modifier.fillMaxWidth(written).fillMaxHeight().background(SytColors.Blue))
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) {
                if (viewModel.text.isNotBlank()) {
                    viewModel.errors.forEach { Text(errorText(it, minimum), color = SytColors.Tertiary, style = SytType.Small) }
                }
            }
            Text(
                stringResource(R.string.reason_counter, viewModel.length, minimum),
                color = SytColors.Tertiary,
                style = SytType.Small,
            )
        }
    }
    if (viewModel.saveFailed) {
        Text(
            stringResource(R.string.reason_save_failed),
            color = MaterialTheme.colorScheme.error,
            style = SytType.Small,
            modifier = Modifier.padding(top = 10.dp),
        )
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
