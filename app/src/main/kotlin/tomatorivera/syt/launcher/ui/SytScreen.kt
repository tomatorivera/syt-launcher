package tomatorivera.syt.launcher.ui

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tomatorivera.syt.launcher.R

/** Edge to edge with light system bar icons: the app is black whatever the system's theme. */
fun ComponentActivity.enableSytEdgeToEdge() =
    enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))

private val SIDE = 24.dp

// The space between an icon of 20 dp and the edge of its touch target.
private val EDGE = 14.dp

/** For an icon button at an end of a row: the icon, not its touch target, lines up with the edge of the screen. */
fun Modifier.toEdge() = offset(x = EDGE)

/** The big name of a screen. */
@Composable
fun ScreenTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = SytType.Title,
        modifier = modifier.semantics { heading() },
    )
}

/** The way back, with the actions of the screen at the other end. */
@Composable
fun BackBar(onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // The icon, not its touch target, lines up with the text below.
        SytIconButton(
            R.drawable.ic_arrow_left,
            stringResource(R.string.back),
            onBack,
            Modifier.offset(x = -EDGE),
            tint = SytColors.Text,
            iconSize = 22.dp,
        )
        Row(Modifier.weight(1f).toEdge(), horizontalArrangement = Arrangement.End, content = actions)
    }
}

/**
 * A screen that scrolls as a whole. [bottom] sits at the end of the screen while there is room, and after the content
 * when there isn't, so a large font or the keyboard never hides anything.
 */
@Composable
fun SytScreen(bottom: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight).padding(horizontal = SIDE, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(content = content)
                bottom?.let { Column(Modifier.padding(top = 24.dp, bottom = 16.dp), content = it) }
            }
        }
    }
}

/** A screen with a long list, with [bottom] always at the end of the screen. */
@Composable
fun SytLazyScreen(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            LazyColumn(
                state = state,
                modifier = modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = SIDE, vertical = 8.dp),
                content = content,
            )
            bottom?.let { Column(Modifier.padding(horizontal = SIDE, vertical = 16.dp), content = it) }
        }
    }
}
