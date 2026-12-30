package tomatorivera.syt.launcher.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How much a button stands out. */
enum class SytButtonKind(val container: Color, val content: Color, val border: Color? = null) {
    /** The main action of a screen. */
    Light(SytColors.Text, SytColors.Background),

    /** An action that moves forward. */
    Accent(SytColors.BlueFill, SytColors.White),

    Outlined(Color.Transparent, SytColors.Text, SytColors.Outline),
}

// What every button of the design shares.
private val BUTTON_HEIGHT = 52.dp
private val BUTTON_SHAPE = RoundedCornerShape(10.dp)

private fun outline(color: Color) = BorderStroke(1.dp, color)

/** A full width button, with an icon before its text if it has one. It grows with the text. */
@Composable
fun SytButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    kind: SytButtonKind = SytButtonKind.Light,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = BUTTON_HEIGHT),
        enabled = enabled,
        shape = BUTTON_SHAPE,
        colors = ButtonDefaults.buttonColors(
            containerColor = kind.container,
            contentColor = kind.content,
            disabledContainerColor = SytColors.Disabled,
            disabledContentColor = SytColors.Tertiary,
        ),
        border = kind.border?.let(::outline),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The text already says what the button does.
            icon?.let { Icon(painterResource(it), contentDescription = null, modifier = Modifier.size(20.dp)) }
            Text(text, style = SytType.BodyStrong, textAlign = TextAlign.Center)
        }
    }
}

/** An outlined button with only an icon, as tall as [SytButton], to sit next to one. */
@Composable
fun SytOutlinedIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedIconButton(
        onClick = onClick,
        modifier = modifier.size(BUTTON_HEIGHT),
        shape = BUTTON_SHAPE,
        border = outline(SytColors.Outline),
    ) {
        Icon(painterResource(icon), description, Modifier.size(20.dp), tint = SytColors.Text)
    }
}

/** An icon that does something, with the 48 dp touch target of Material. */
@Composable
fun SytIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = SytColors.Tertiary,
    iconSize: Dp = 20.dp,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
        Icon(painterResource(icon), description, Modifier.size(iconSize), tint = if (enabled) tint else SytColors.Outline)
    }
}
