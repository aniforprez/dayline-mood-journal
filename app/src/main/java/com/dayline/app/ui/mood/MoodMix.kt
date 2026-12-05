package com.dayline.app.ui.mood

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dayline.app.R
import com.dayline.app.ui.theme.Spacing
import com.dayline.app.ui.theme.moodPalette

private val BarHeight = 14.dp
private val BarCorner = 7.dp
private val FaceWidth = 32.dp

/** The bodyLarge (16sp) emoji's visible size. */
private val MixFaceSize = 24.dp
private val CountWidth = 32.dp

/**
 * How many days of the period had each mood, best first: a face, a bar as long as the count is to the largest
 * count, and the count. [mix] is days per level, index 0 for level 1. Counts only, never an average.
 */
@Suppress("UnstableCollections") // Five counts.
@Composable
fun MoodMix(
    mix: List<Int>,
    modifier: Modifier = Modifier,
) {
    val palette = moodPalette()
    val largest = mix.maxOrNull()?.coerceAtLeast(1) ?: 1
    Column(
        modifier.fillMaxWidth().padding(horizontal = Spacing.Md),
        verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
    ) {
        MoodLevels.all.asReversed().forEach { mood ->
            val count = mix.getOrElse(mood.level - 1) { 0 }
            val description =
                pluralStringResource(R.plurals.mood_mix_row, count, stringResource(mood.nameRes), count)
            Row(
                Modifier.testTag("moodMix_${mood.level}").semantics(mergeDescendants = true) {
                    contentDescription = description
                },
                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The row's merged description names the mood.
                Box(Modifier.width(FaceWidth), contentAlignment = Alignment.CenterStart) {
                    MoodFace(mood.level, MixFaceSize, decorative = true)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(BarHeight)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(BarCorner)),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(count.toFloat() / largest)
                            .background(palette.of(mood.level).strong, RoundedCornerShape(BarCorner)),
                    )
                }
                Text(
                    text = count.toString(),
                    modifier = Modifier.width(CountWidth).clearAndSetSemantics {},
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
