package com.dayline.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

val DaylineTypography = Typography()

/** Like Material's own styles: the extra line height is shared above and below the text, and nothing is trimmed. */
private fun style(
    size: TextUnit,
    line: TextUnit,
    weight: FontWeight,
) = TextStyle(
    fontSize = size,
    lineHeight = line,
    fontWeight = weight,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

/**
 * The text sizes of the style pass. They carry no colour: times and captions use `onSurfaceVariant` where they
 * are used. All sizes are sp, so they follow the user's font size.
 */
object DaylineType {
    /** A tab's title. */
    val tabTitle = style(28.sp, 36.sp, FontWeight.Normal)

    /** A pushed screen's title. */
    val screenTitle = style(22.sp, 28.sp, FontWeight.Normal)

    /** An entry's text. */
    val entryText = style(16.sp, 24.sp, FontWeight.Normal)

    /** A section's label, a day heading, a caption. */
    val sectionLabel = style(14.sp, 20.sp, FontWeight.Medium)

    /** The time of an entry or a check-in; shown muted. */
    val time = style(13.sp, 22.sp, FontWeight.Medium)

    /** The big day number of a date header. */
    val dateNumber = style(64.sp, 64.sp, FontWeight.Light)

    /** The weekday beside the day number. */
    val dateWeekday = style(20.sp, 26.sp, FontWeight.Normal)
}
