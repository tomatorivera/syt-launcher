package tomatorivera.syt.launcher.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.R
import tomatorivera.syt.launcher.rules.Target

/** The size of the icons of apps and sites in the lists. */
val TARGET_ICON = 40.dp

/** The name of a group of items. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = SytColors.Tertiary,
        style = SytType.Small.copy(fontWeight = FontWeight.Medium),
        modifier = modifier.padding(top = 32.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A short explanation under or over what it is about. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = SytColors.Tertiary) {
    Text(text, modifier = modifier, color = color, style = SytType.Small)
}

/** That what it is under or next to is waiting for a change to be applied. */
@Composable
fun PendingNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = SytColors.Blue, style = SytType.Small)
}

/** An icon of the design, which the text next to it already names unless it has a [description]. */
@Composable
fun SytIcon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    tint: Color = SytColors.Secondary,
    size: Dp = 22.dp,
    description: String? = null,
) {
    Icon(painterResource(icon), description, modifier.size(size), tint = tint)
}

/**
 * One item of a list: what leads it, its name, what else there is to say about it and, at the end, its controls. It
 * grows with its text, and as a whole it does [onClick], if it has one.
 */
@Composable
fun ItemRow(
    title: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    minHeight: Dp = 60.dp,
    titleColor: Color = SytColors.Text,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    leading: (@Composable () -> Unit)? = null,
    details: @Composable () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val click = onClick?.let { Modifier.clickable(role = Role.Button, onClick = it) } ?: Modifier
    Row(
        modifier.fillMaxWidth().then(click).defaultMinSize(minHeight = minHeight).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = verticalAlignment,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, style = SytType.RowTitle)
            details()
        }
        trailing()
    }
}

/** The icon of a target: the app's own, or a globe for a site. */
@Composable
fun TargetIcon(target: Target, modifier: Modifier = Modifier, size: Dp = TARGET_ICON) {
    when (target) {
        is Target.App -> AppIcon(target.packageName, activityName = null, size, modifier)
        is Target.Domain -> IconSquare(size, modifier) { SytIcon(R.drawable.ic_globe, tint = SytColors.Text, size = size / 2) }
    }
}

/** The icons of the first [targets], one over the other. */
@Composable
fun StackedIcons(targets: List<Target>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
        targets.take(MAX_STACKED).forEach { target ->
            Box(Modifier.background(SytColors.Background, RoundedCornerShape(12.dp)).padding(2.dp)) { TargetIcon(target) }
        }
    }
}

private const val MAX_STACKED = 4

@Composable
fun SytSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = SytColors.White,
            checkedTrackColor = SytColors.BlueFill,
            uncheckedThumbColor = SytColors.Secondary,
            uncheckedTrackColor = SytColors.Outline,
            uncheckedBorderColor = SytColors.Outline,
        ),
    )
}

/** The box of a row that is checked and unchecked as a whole. */
@Composable
fun SytCheckbox(checked: Boolean, enabled: Boolean = true) {
    Checkbox(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        colors = CheckboxDefaults.colors(checkedColor = SytColors.BlueFill, checkmarkColor = SytColors.White),
    )
}
