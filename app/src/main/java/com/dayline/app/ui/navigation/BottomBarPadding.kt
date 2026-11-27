package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The height of the bottom bar (and the navigation inset under it) on a tab screen. The tab's content draws under
 * the bar, so the notch around the + button shows it instead of the plain page; the screen's scrolling container
 * adds this to its bottom content padding, so its last item still scrolls clear of the bar. Zero everywhere else,
 * where the content stops above the bar or there is no bar.
 */
@Suppress("CompositionLocalAllowlist") // One value for every tab screen, set where the bar is: see above.
val LocalBottomBarPadding = compositionLocalOf { 0.dp }

/**
 * The padding of the NavHost: all of the Scaffold's [inner] padding, except on a tab ([showBar]) where the bottom
 * is left out, because the tab's content draws under the bar.
 */
internal fun hostPadding(
    showBar: Boolean,
    inner: PaddingValues,
    direction: LayoutDirection,
): PaddingValues =
    if (showBar) {
        PaddingValues(
            start = inner.calculateStartPadding(direction),
            top = inner.calculateTopPadding(),
            end = inner.calculateEndPadding(direction),
        )
    } else {
        inner
    }

/** The space under a tab's last item: [margin], the button's rise above the bar, and the bar itself. */
@Composable
internal fun tabBottomPadding(margin: Dp): Dp =
    margin + BottomBarMetrics.BUTTON_PROTRUSION + LocalBottomBarPadding.current
