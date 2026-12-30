package tomatorivera.syt.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tomatorivera.syt.launcher.data.AppIconRequest
import tomatorivera.syt.launcher.sytApplication

/** The tag of an app's icon once it is on screen. */
fun appIconTag(packageName: String) = "app-icon-$packageName"

private val BLACK_AND_WHITE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** The rounded square an app or site icon sits in. */
@Composable
fun IconSquare(size: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size / 4)).background(SytColors.Surface),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * The real icon of an app, in black and white. It takes its place before the icon is read, so nothing moves when it
 * arrives. It says nothing to accessibility services: the app's name goes next to it.
 */
@Composable
fun AppIcon(
    packageName: String,
    activityName: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    iconAlpha: Float = 1f,
) {
    val cache = LocalContext.current.sytApplication.appIcons
    val version by cache.version.collectAsStateWithLifecycle()
    val request = AppIconRequest(packageName, activityName, with(LocalDensity.current) { size.roundToPx() })
    IconSquare(size, modifier) {
        key(request) {
            val icon by produceState(cache.cached(request), version) { value = cache.load(request) }
            icon?.let {
                val image = remember(it) { it.asImageBitmap() }
                Image(
                    image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().testTag(appIconTag(packageName)),
                    alpha = iconAlpha,
                    colorFilter = BLACK_AND_WHITE,
                )
            }
        }
    }
}
