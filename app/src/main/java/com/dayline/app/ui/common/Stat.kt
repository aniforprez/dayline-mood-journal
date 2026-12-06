package com.dayline.app.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.theme.DaylineType
import com.dayline.app.ui.theme.Spacing

/** A figure and what it counts, such as "12 of 23" and "days recorded". */
@Immutable
class Stat(
    val value: String,
    val label: String,
)

private val CardCorner = 16.dp

/**
 * Two outlined figures side by side, sharing the width; at a large font they grow taller together. [stacked] puts
 * them one above the other, each as wide as the whole (the wide layout's side pane).
 */
@Composable
fun StatCards(
    first: Stat,
    second: Stat,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    if (stacked) {
        Column(
            modifier.fillMaxWidth().padding(horizontal = Spacing.Md),
            verticalArrangement = Arrangement.spacedBy(Spacing.Sm),
        ) {
            StatCard(first, Modifier.fillMaxWidth().testTag("stat_first"))
            StatCard(second, Modifier.fillMaxWidth().testTag("stat_second"))
        }
        return
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = Spacing.Md).height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
    ) {
        StatCard(first, Modifier.weight(1f).fillMaxHeight().testTag("stat_first"))
        StatCard(second, Modifier.weight(1f).fillMaxHeight().testTag("stat_second"))
    }
}

@Composable
private fun StatCard(
    stat: Stat,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "${stat.value} ${stat.label}" },
        shape = RoundedCornerShape(CardCorner),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = Spacing.Md, vertical = Spacing.Sm)) {
            Text(stat.value, style = MaterialTheme.typography.titleLarge)
            Text(
                stat.label,
                style = DaylineType.sectionLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
