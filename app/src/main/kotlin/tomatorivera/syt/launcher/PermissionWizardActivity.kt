package tomatorivera.syt.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.SytButton
import tomatorivera.syt.launcher.ui.SytButtonKind
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge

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
        enableSytEdgeToEdge()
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
                        isChoicePending = !choiceMade,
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
    isChoicePending: Boolean,
    onChoose: () -> Unit,
    onOpen: (SystemPermission) -> Unit,
    onOpenAppInfo: () -> Unit,
    onClose: () -> Unit,
) {
    var skipped by rememberSaveable { mutableStateOf(emptyList<SystemPermission>()) }
    var choiceSkipped by rememberSaveable { mutableStateOf(false) }
    // What was missing when the wizard was opened, for the progress: granted steps stay counted.
    val opened by rememberSaveable { mutableStateOf(missing) }
    val step = missing.firstOrNull { it !in skipped }
    val permissionSteps = opened + missing.filter { it !in opened }
    val hasChoiceStep = isChoicePending && SystemPermission.Notifications !in skipped
    val stepCount = permissionSteps.size + if (hasChoiceStep) 1 else 0
    when {
        step == null && isChoiceOffered && !choiceSkipped -> Step(
            progress = stepCount - 1 to stepCount,
            icon = R.drawable.ic_bell,
            title = stringResource(R.string.wizard_choose_title),
            purpose = stringResource(R.string.wizard_choose_purpose),
        ) {
            SytButton(stringResource(R.string.wizard_choose_apps), onChoose)
            SkipButton { choiceSkipped = true }
        }
        step == null -> Step(
            progress = null,
            icon = R.drawable.ic_check,
            title = stringResource(R.string.wizard_title),
            purpose = stringResource(R.string.wizard_done),
        ) {
            SytButton(stringResource(R.string.wizard_close), onClose)
        }
        else -> Step(
            progress = permissionSteps.indexOf(step) to stepCount,
            icon = step.icon,
            title = stringResource(step.title),
            purpose = stringResource(step.purpose),
        ) {
            if (step.isRestrictedSetting) {
                Hint(stringResource(R.string.settings_service_restricted_hint))
                SytButton(
                    stringResource(R.string.settings_service_restricted),
                    onOpenAppInfo,
                    kind = SytButtonKind.Outlined,
                )
            }
            SytButton(stringResource(R.string.permission_open_setting), { onOpen(step) })
            SkipButton { skipped = skipped + step }
        }
    }
}

/** One step, with its position among [progress]'s steps over it. */
@Composable
private fun Step(
    progress: Pair<Int, Int>?,
    icon: Int,
    title: String,
    purpose: String,
    actions: @Composable ColumnScope.() -> Unit,
) {
    SytScreen(
        bottom = {
            SytIcon(icon, tint = SytColors.Text, size = 56.dp)
            Text(title, Modifier.padding(top = 20.dp).semantics { heading() }, style = SytType.StepTitle)
            Text(purpose, Modifier.padding(top = 12.dp), color = SytColors.Secondary, style = SytType.StepBody)
            Column(Modifier.padding(top = 56.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = actions)
        },
    ) {
        progress?.let { (index, count) -> Progress(index, count) }
    }
}

@Composable
private fun Progress(index: Int, count: Int) {
    val description = stringResource(R.string.wizard_progress, index + 1, count)
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(count) {
            val color = if (it <= index) SytColors.Text else SytColors.Track
            Box(Modifier.weight(1f).height(3.dp).background(color, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun SkipButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.wizard_skip), color = SytColors.Secondary, style = SytType.BodyStrong)
    }
}
