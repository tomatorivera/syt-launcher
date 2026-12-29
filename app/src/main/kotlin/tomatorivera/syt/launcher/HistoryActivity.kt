package tomatorivera.syt.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.LocalDate
import kotlinx.coroutines.launch
import tomatorivera.syt.launcher.rules.DayBlockedAttempts
import tomatorivera.syt.launcher.rules.Reason
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.rules.Week
import tomatorivera.syt.launcher.ui.BackBar
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.ScreenTitle
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytIconButton
import tomatorivera.syt.launcher.ui.SytLazyScreen
import tomatorivera.syt.launcher.ui.SytType
import tomatorivera.syt.launcher.ui.TargetIcon
import tomatorivera.syt.launcher.ui.enableSytEdgeToEdge
import tomatorivera.syt.launcher.ui.rememberTimeFormatter

/** The reasons written and the blocked attempts, week by week (RF-48, RF-49). */
class HistoryActivity : ComponentActivity() {
    private val viewModel: HistoryViewModel by viewModels {
        viewModelFactory { initializer { sytApplication.historyViewModel() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableSytEdgeToEdge()
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observe() } }
        setContent {
            SytTheme { HistoryScreen(viewModel, onBack = ::finish) }
        }
    }
}

/** "28 dic", as the design writes it: the phone's language would put a dot after the month. */
private fun dayOfMonth(date: LocalDate, months: Array<String>) = "${date.dayOfMonth} ${months[date.monthValue - 1]}"

/** The test tag of the attempts of the day at [index] of the week, Monday being 0. */
fun historyDayTag(index: Int) = "history_day_$index"

@Composable
private fun HistoryScreen(viewModel: HistoryViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val resources = LocalResources.current
    val time = rememberTimeFormatter()
    val months = stringArrayResource(R.array.month_abbreviations)
    val days = stringArrayResource(R.array.day_abbreviations)
    SytLazyScreen {
        item {
            BackBar(onBack)
            ScreenTitle(stringResource(R.string.history_title), Modifier.padding(top = 12.dp, bottom = 10.dp))
        }
        val current = state ?: return@SytLazyScreen
        val history = current.history
        item {
            WeekPicker(history.week, current.today, months, current.hasNextWeek, viewModel::showPreviousWeek, viewModel::showNextWeek)
        }
        item {
            Total(history.attempts.sumOf { it.count })
            AttemptsByDay(history.attempts, days)
        }
        if (history.targets.isNotEmpty()) {
            item { AllTargets(history.filter == null) { viewModel.filterBy(null) } }
            val most = history.attemptsByTarget.values.maxOrNull() ?: 0
            val targets = history.targets
                .map { Triple(it, resources.targetText(it, current.labels), history.attemptsByTarget[it] ?: 0) }
                .sortedWith(compareByDescending<Triple<Target, String, Int>> { it.third }.thenBy { it.second.lowercase() })
            items(targets) { (target, name, count) ->
                TargetCount(target, name, count, most, isSelected = history.filter == target) { viewModel.filterBy(target) }
            }
        }
        item { SectionLabel(stringResource(R.string.history_reasons)) }
        if (history.reasons.isEmpty()) {
            item { Hint(stringResource(R.string.history_reasons_empty)) }
        }
        items(history.reasons) { reason ->
            val moment = when (reason.at.toLocalDate()) {
                current.today -> resources.getString(R.string.history_today, reason.at.format(time))
                current.today.minusDays(1) -> resources.getString(R.string.history_yesterday, reason.at.format(time))
                else -> resources.getString(R.string.history_moment, dayOfMonth(reason.at.toLocalDate(), months), reason.at.format(time))
            }
            ReasonEntry(
                reason,
                moment,
                resources.targetText(reason.target, current.labels),
            )
        }
    }
}

@Composable
private fun WeekPicker(week: Week, today: LocalDate, months: Array<String>, hasNext: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    val first = week.monday
    val last = week.days.last()
    // The year is only said for a week that has nothing of the current one.
    val withYear = first.year != today.year && last.year != today.year
    fun said(date: LocalDate) = dayOfMonth(date, months) + if (withYear) " ${date.year}" else ""
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SytIconButton(
            R.drawable.ic_chevron_left,
            stringResource(R.string.history_previous_week),
            onPrevious,
            tint = SytColors.Text,
        )
        Text(
            stringResource(R.string.history_week, said(first), said(last)),
            Modifier.weight(1f),
            color = SytColors.Secondary,
            style = SytType.Body,
            textAlign = TextAlign.Center,
        )
        SytIconButton(
            R.drawable.ic_chevron_right,
            stringResource(R.string.history_next_week),
            onNext,
            tint = SytColors.Text,
            enabled = hasNext,
        )
    }
}

/** How many blocked attempts the week shown has. */
@Composable
private fun Total(count: Int) {
    val name = stringResource(R.string.history_blocked_attempts)
    Row(
        Modifier.padding(top = 18.dp).clearAndSetSemantics { contentDescription = "$name: $count" },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SytIcon(R.drawable.ic_ban, tint = SytColors.Text, size = 36.dp)
        Text(count.toString(), style = SytType.Number)
    }
}

@Composable
private fun AttemptsByDay(attempts: List<DayBlockedAttempts>, dayNames: Array<String>) {
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 14.dp)) {
        attempts.forEachIndexed { index, day ->
            Column(
                modifier = Modifier.weight(1f).testTag(historyDayTag(index)).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(dayNames[day.day.dayOfWeek.ordinal], color = SytColors.Tertiary, style = SytType.Caption)
                Text(day.count.toString(), style = SytType.ItemTitle)
            }
        }
    }
}

@Composable
private fun AllTargets(isSelected: Boolean, onClick: () -> Unit) {
    Text(
        stringResource(R.string.history_all_targets),
        Modifier.selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp).wrapContentHeight(),
        color = if (isSelected) SytColors.Blue else SytColors.Secondary,
        style = SytType.BodyStrong,
    )
}

/** A target of the week with its attempts against the [most] of any: choosing it shows only its own. */
@Composable
private fun TargetCount(target: Target, name: String, count: Int, most: Int, isSelected: Boolean, onClick: () -> Unit) {
    val color = if (isSelected) SytColors.Blue else SytColors.Text
    Row(
        Modifier.fillMaxWidth().selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TargetIcon(target)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, Modifier.weight(1f), color = color, style = SytType.BodyStrong)
                Text(count.toString(), color = color, style = SytType.BodyStrong)
            }
            Box(Modifier.fillMaxWidth().height(3.dp).background(SytColors.Disabled, RoundedCornerShape(2.dp))) {
                if (count > 0) {
                    Box(Modifier.fillMaxWidth(count.toFloat() / most).height(3.dp).background(color, RoundedCornerShape(2.dp)))
                }
            }
        }
    }
}

@Composable
private fun ReasonEntry(reason: Reason, time: String, targetName: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TargetIcon(reason.target)
        Column(Modifier.weight(1f)) {
            Text(reason.text, style = SytType.Body)
            Hint(stringResource(R.string.history_reason_header, targetName, time))
        }
    }
}
