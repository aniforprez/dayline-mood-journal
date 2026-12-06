package com.dayline.app.ui.common

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private val SidePaneMinWidth = 320.dp
private val SidePaneMaxWidth = 440.dp
private const val SIDE_PANE_MAX_SHARE = 0.4f

/**
 * The wide layout of Calendar and Mood: a fixed left pane ([side]: the header, the stat cards and the like), as wide
 * as the cards need (320 dp), growing with a big window to at most 440 dp and never more than 40% of the width, and
 * the period's body ([main]) in the rest, which stops growing at [MainPaneMaxWidth] and is centered. The side pane is
 * full height and scrolls on its own only if it cannot fit (a large font); [main] is given the pane's height and
 * scrolls itself. The side pane is tagged "sidePane".
 *
 * Over a fold (a book posture) the side pane ends at the fold and the main pane starts after the hinge.
 */
@Composable
fun TwoPane(
    side: @Composable ColumnScope.() -> Unit,
    main: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val span = rememberWindowSpan()
    BoxWithConstraints(modifier.fillMaxSize().then(span.modifier)) {
        val split =
            rememberPaneSplit(
                span,
                sidePaneWidth(maxWidth, SidePaneMinWidth, SidePaneMaxWidth, SIDE_PANE_MAX_SHARE),
            )
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .width(split.side)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .testTag("sidePane"),
                content = side,
            )
            Spacer(Modifier.width(split.gap))
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = MainPaneMaxWidth).fillMaxSize()) { main() }
            }
        }
    }
}
