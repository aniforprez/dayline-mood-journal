package com.dayline.app.ui.common

import androidx.compose.foundation.pager.PagerState
import kotlin.math.abs

/** Not scrolling, and showing exactly [page], not part of a neighbour. */
internal fun PagerState.restsOn(page: Int): Boolean =
    !isScrollInProgress && currentPage == page && abs(currentPageOffsetFraction) < PAGE_AT_REST_FRACTION

/** A page offset this small is a whole page: the snap ends on the page, give or take rounding. */
private const val PAGE_AT_REST_FRACTION = 0.001f
