package tomatorivera.syt.launcher

import android.content.res.Resources
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.rules.Target
import tomatorivera.syt.launcher.ui.Hint
import tomatorivera.syt.launcher.ui.SectionLabel
import tomatorivera.syt.launcher.ui.StackedIcons
import tomatorivera.syt.launcher.ui.SytColors
import tomatorivera.syt.launcher.ui.SytIcon
import tomatorivera.syt.launcher.ui.SytType

/** "2 apps y 1 sitio", "3 apps" or "1 sitio". */
fun Resources.targetsSummary(targets: Collection<Target>): String {
    val appCount = targets.count { it is Target.App }
    val siteCount = targets.size - appCount
    val apps = getQuantityString(R.plurals.targets_apps, appCount, appCount)
    val sites = getQuantityString(R.plurals.targets_sites, siteCount, siteCount)
    return when {
        siteCount == 0 -> apps
        appCount == 0 -> sites
        else -> getString(R.string.targets_both, apps, sites)
    }
}

/**
 * The apps and sites of a rule or a manual block: their icons, how many they are and each by name. [onPick] is null
 * when they can't be changed.
 */
@Composable
fun TargetsSection(targets: Set<Target>, labels: Map<String, String>, onPick: (() -> Unit)?) {
    val resources = LocalResources.current
    val named = targets.map { it to resources.targetText(it, labels) }.sortedBy { it.second }
    SectionLabel(stringResource(R.string.editor_apps))
    val click = onPick?.let { Modifier.clickable(role = Role.Button, onClick = it) } ?: Modifier
    Row(
        Modifier.fillMaxWidth().then(click).defaultMinSize(minHeight = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (named.isNotEmpty()) StackedIcons(named.map { it.first })
        val summary = when {
            named.isNotEmpty() -> resources.targetsSummary(targets)
            onPick != null -> stringResource(R.string.editor_choose_apps)
            else -> ""
        }
        Text(summary, Modifier.weight(1f), color = SytColors.Secondary, style = SytType.Secondary)
        if (onPick != null) {
            val description = if (named.isEmpty()) null else stringResource(R.string.editor_choose_apps)
            SytIcon(R.drawable.ic_pencil, tint = SytColors.Blue, description = description)
        }
    }
    named.forEach { Hint(it.second) }
}
