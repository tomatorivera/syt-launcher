package tomatorivera.syt.launcher.ui

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The text sizes of the design, in the system's font. Colors are chosen where each is used. */
object SytType {
    /** The time on the home screen. */
    val Clock = style(60.sp, 64.sp, FontWeight.Bold, (-2.4).sp)

    /** The one thing a full screen says. */
    val Hero = style(40.sp, 44.sp, FontWeight.Bold, (-1.4).sp)

    /** The name of a screen. */
    val Title = style(32.sp, 38.sp, FontWeight.Bold, (-0.8).sp)

    /** A number that is the point of its screen. */
    val Number = style(56.sp, 64.sp, FontWeight.Bold, (-2).sp)

    /** The name of a step of the permission wizard, and what it says of it. */
    val StepTitle = style(36.sp, 40.sp, FontWeight.Bold, (-1.2).sp)
    val StepBody = style(17.sp, 25.sp)

    /** The name of an item of a list. */
    val RowTitle = style(17.sp, 22.sp, FontWeight.Medium)

    /** A question. */
    val Question = style(34.sp, 38.sp, FontWeight.Bold, (-1.1).sp)

    /** A favorite app. */
    val Favorite = style(34.sp, 40.sp, FontWeight.Bold, (-1).sp)

    /** An app in a list. */
    val AppName = style(22.sp, 28.sp, FontWeight.Bold, (-0.4).sp)

    /** What is being written. */
    val Input = style(20.sp, 28.sp)

    /** The title of an item, as a notification. */
    val ItemTitle = style(19.sp, 24.sp, FontWeight.Bold, (-0.3).sp)

    val Body = style(16.sp, 22.sp)
    val BodyStrong = style(16.sp, 22.sp, FontWeight.Medium)
    val Secondary = style(15.sp, 21.sp)

    /** The name of a screen over its list. */
    val Header = style(15.sp, 20.sp, FontWeight.Medium)
    val Small = style(14.sp, 20.sp)
    val Caption = style(13.sp, 18.sp)

    private fun style(
        size: TextUnit,
        line: TextUnit,
        weight: FontWeight = FontWeight.Normal,
        spacing: TextUnit = 0.sp,
    ) = TextStyle(
        fontSize = size,
        lineHeight = line,
        fontWeight = weight,
        letterSpacing = spacing,
        // By default Compose cuts the space above the first line and below the last, and the design keeps it.
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}
