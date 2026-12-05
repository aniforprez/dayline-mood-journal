package com.dayline.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.navigation.NavBackStackEntry
import com.dayline.app.ui.common.Motion

/** How a page change moves. */
internal enum class PageMotion {
    /** Both pages fade, in [Motion.PAGE_MILLIS], and nothing slides: a tab switch, onboarding to Home. */
    FADE,

    /** A detail page is opened: it fades in sliding in from the end side, and the page under it fades out. */
    PUSH,

    /** A detail page is left: it fades out sliding towards the end side, and the page under it fades in. */
    POP,
}

private fun isDetail(route: String?) = route == Routes.DAY_PATTERN || route == Routes.SEARCH

/**
 * How the change from [initialRoute] to [targetRoute] moves. The pages you go into (a day, Search) feel nested: they
 * slide in a little as they fade, and slide out a little going back ([pop]). Every other change is a plain fade.
 */
internal fun pageMotion(
    initialRoute: String?,
    targetRoute: String?,
    pop: Boolean,
): PageMotion =
    when {
        !pop && isDetail(targetRoute) -> PageMotion.PUSH
        pop && isDetail(initialRoute) -> PageMotion.POP
        else -> PageMotion.FADE
    }

/** How far a detail page slides: a tenth of the container's width. */
private const val SLIDE_DIVISOR = 10

private typealias PageScope = AnimatedContentTransitionScope<NavBackStackEntry>

private fun PageScope.motion(pop: Boolean) =
    pageMotion(initialState.destination.route, targetState.destination.route, pop)

private fun PageMotion.millis() = if (this == PageMotion.FADE) Motion.PAGE_MILLIS else Motion.DETAIL_MILLIS

/**
 * The page coming in. With [animate] off (the system's animations are off) it is just there. A detail page opening
 * slides in from the end side by a tenth of the width (mirrored in right-to-left) as it fades in, in
 * [Motion.DETAIL_MILLIS]; otherwise it fades. The page underneath coming back ([pop]) only fades, in step with the
 * detail page leaving.
 */
internal fun PageScope.pageEnter(
    pop: Boolean,
    animate: Boolean,
): EnterTransition {
    if (!animate) return EnterTransition.None
    val motion = motion(pop)
    val fade = fadeIn(Motion.spec(motion.millis()))
    return if (motion == PageMotion.PUSH) {
        fade +
            slideIntoContainer(
                AnimatedContentTransitionScope.SlideDirection.Start,
                Motion.spec(motion.millis()),
                initialOffset = { it / SLIDE_DIVISOR },
            )
    } else {
        fade
    }
}

/**
 * The page going out. A detail page leaving ([pop]: Back, Up or a Back swipe) slides towards the end side by a tenth
 * of the width as it fades out; the page underneath going out (when a detail page opens) only fades.
 */
internal fun PageScope.pageExit(
    pop: Boolean,
    animate: Boolean,
): ExitTransition {
    if (!animate) return ExitTransition.None
    val motion = motion(pop)
    val fade = fadeOut(Motion.spec(motion.millis()))
    return if (motion == PageMotion.POP) {
        fade +
            slideOutOfContainer(
                AnimatedContentTransitionScope.SlideDirection.End,
                Motion.spec(motion.millis()),
                targetOffset = { it / SLIDE_DIVISOR },
            )
    } else {
        fade
    }
}
