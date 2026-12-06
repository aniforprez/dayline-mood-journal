package com.dayline.app.ui.common

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

private val SidePaneMaxWidth = 320.dp
private const val SIDE_PANE_MAX_SHARE = 0.4f

/**
 * The wide layout of Calendar and Mood: a fixed left pane ([side]: the header, the stat cards and the like), as wide
 * as the cards need but at most 40% of the width, and the period's body ([main]) in the rest. The side pane is full
 * height and scrolls on its own only if it cannot fit (a large font); [main] is given the pane's height and scrolls
 * itself. The side pane is tagged "sidePane".
 */
@Composable
fun TwoPane(
    side: @Composable ColumnScope.() -> Unit,
    main: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val sideWidth = minOf(SidePaneMaxWidth, maxWidth * SIDE_PANE_MAX_SHARE)
        Row(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .width(sideWidth)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .testTag("sidePane"),
                content = side,
            )
            Column(Modifier.weight(1f).fillMaxHeight()) { main() }
        }
    }
}
