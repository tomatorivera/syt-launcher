package tomatorivera.syt.launcher.ui

import androidx.compose.ui.graphics.Color

/** The colors of the design: black, white and grays, with blue only for actions and progress. */
object SytColors {
    val Background = Color.Black
    val White = Color.White
    val Text = Color(0xFFEDEDED)
    val Secondary = Color(0xFFA1A1A1)
    val Tertiary = Color(0xFF8F8F8F)
    val Blocked = Color(0xFF767676)

    /** Menus, dialogs, icon squares. */
    val Surface = Color(0xFF1A1A1A)
    val Disabled = Color(0xFF1F1F1F)
    val Track = Color(0xFF2E2E2E)
    val Outline = Color(0xFF333333)

    /** Blue text and icons. */
    val Blue = Color(0xFF52A8FF)

    /** Blue surfaces, under white text. */
    val BlueFill = Color(0xFF006BFF)

    /** A blue dark enough to be a background for white text. */
    val BlueSurface = Color(0xFF0A2A4D)

    // The design has no red: these are only for what went wrong.
    val Error = Color(0xFFFF6166)
    val ErrorSurface = Color(0xFF3C1618)
    val OnErrorSurface = Color(0xFFFFB2B4)
}
