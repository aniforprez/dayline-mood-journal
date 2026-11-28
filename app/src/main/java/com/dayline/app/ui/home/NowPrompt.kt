package com.dayline.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.day.TimelineGutter
import com.dayline.app.ui.day.TimelineLineCenter
import com.dayline.app.ui.day.TimelinePosition
import com.dayline.app.ui.day.fixedSp
import com.dayline.app.ui.day.timelineLine
import com.dayline.app.ui.day.timelineLineColor
import com.dayline.app.ui.mood.MoodLevel
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette

private val MinTouchTarget = 48.dp
private val RingSize = 14.dp
private val RingStroke = 2.dp
private val PromptTopGap = Spacing.Xs
private val PromptBottomGap = Spacing.Sm
private val PromptCorner = 18.dp
private val PromptBorder = 1.dp
private val PromptTopPadding = Spacing.Sm
private val PromptSidePadding = Spacing.Xs
private val LabelSidePadding = Spacing.Sm
private val FaceSize = 26.dp
private val FaceDiscSize = 44.dp

/**
 * Home's "now" node on the timeline: a ring on the line, level with the question, and beside it a light
 * rounded border around "How are you feeling now?" and the five faces, each on a soft disc of its mood's
 * colour. The border is as wide as an entry card: it starts where a card starts, after the gutter, and ends
 * where a card ends. A face adds a check-in for now; it never shows a selection. [position] says whether the
 * line continues above or below the ring.
 */
@Composable
fun NowRow(
    position: TimelinePosition,
    onCheckIn: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val labelStyle = DaylineType.sectionLabel
    val ringCenterY =
        with(LocalDensity.current) {
            // The ring is level with the middle of the question's first line.
            (PromptTopGap + PromptBorder + PromptTopPadding + labelStyle.lineHeight.toDp() / 2).toPx()
        }
    Box(modifier.testTag("nowNode").timelineLine(position, timelineLineColor) { ringCenterY }) {
        Column(
            Modifier
                .padding(start = TimelineGutter, top = PromptTopGap, bottom = PromptBottomGap)
                .fillMaxWidth()
                .testTag("nowPrompt")
                .border(PromptBorder, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(PromptCorner))
                .padding(
                    start = PromptSidePadding,
                    end = PromptSidePadding,
                    top = PromptTopPadding,
                    bottom = Spacing.Xs,
                ),
        ) {
            Text(
                text = stringResource(R.string.home_feeling_now),
                style = labelStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = LabelSidePadding),
            )
            // Never shows a selection: a tap adds a check-in and the snackbar confirms it.
            Row(Modifier.fillMaxWidth()) {
                MoodLevels.all.forEach { mood ->
                    MoodButton(mood, onClick = { onCheckIn(mood.level) }, modifier = Modifier.weight(1f))
                }
            }
        }
        val ringOffset = TimelineLineCenter - RingSize / 2
        val ringTop = with(LocalDensity.current) { ringCenterY.toDp() - RingSize / 2 }
        Box(
            Modifier
                .offset(x = ringOffset, y = ringTop)
                .testTag("nowRing")
                .size(RingSize)
                .background(MaterialTheme.colorScheme.background, CircleShape)
                .border(RingStroke, MaterialTheme.colorScheme.primary, CircleShape),
        )
    }
}

@Composable
private fun MoodButton(
    mood: MoodLevel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.home_check_in_as, stringResource(mood.nameRes))
    val flights = LocalFaceFlights.current
    var disc by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        modifier =
            modifier
                .heightIn(min = MinTouchTarget)
                .clickable(role = Role.Button) {
                    // The flight starts from where this face is, once the check-in is written.
                    disc?.takeIf { it.isAttached }?.let { flights?.faceTapped(mood.level, it.boundsInRoot()) }
                    onClick()
                }.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(FaceDiscSize)
                .testTag("nowFace${mood.level}")
                .onGloballyPositioned { disc = it }
                .background(moodPalette().of(mood.level).soft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = mood.emoji,
                // Fixed size: a larger font setting must not push five faces past the width of the border.
                fontSize = fixedSp(FaceSize),
                textAlign = TextAlign.Center,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}
