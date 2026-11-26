package com.dayline.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * A scrolling column for an empty screen: [content] on top, then [message] centered, both ways, in the space
 * that is left below it. When there is no space left (a large font, a short screen) the message simply
 * follows [content] and the column scrolls, so it is never clipped or out of reach. [bottomInset] stays clear
 * at the bottom, for example for the + button. [modifier] goes on the scrolling column. The root always fills the
 * available size, so [modifier] cannot size or position the screen.
 */
@Suppress("ModifierNotUsedAtRoot") // The modifier must reach the scrolling column (callers scroll it by tag).
@Composable
fun CenteredRemainder(
    bottomInset: Dp,
    message: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight)) {
            content()
            // Equal weights above and below the message: it sits in the middle of whatever is left over.
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { message() }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(bottomInset))
        }
    }
}
