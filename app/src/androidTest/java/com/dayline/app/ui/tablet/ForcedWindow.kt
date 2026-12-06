package com.dayline.app.ui.tablet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.window.core.layout.WindowSizeClass
import com.dayline.app.ui.navigation.AppFold
import com.dayline.app.ui.navigation.AppLayout
import com.dayline.app.ui.navigation.LocalAppLayout
import com.dayline.app.ui.settings.ColorTheme
import com.dayline.app.ui.settings.ThemeMode
import com.dayline.app.ui.theme.DaylineTheme

/** A vertical hinge [width] wide whose left edge is [left] from the window's left edge. */
class Hinge(
    val left: Dp,
    val width: Dp = 24.dp,
)

/** What the test needs to know about the forced window it is looking at. */
class WindowFacts {
    var density = 1f

    /** The hinge in window pixels (the forced size scales the density, so this is the density the screens see). */
    var hinge: IntRect? = null
}

/**
 * A window of the forced [size], with an [AppLayout] built from it, and a vertical [hinge] in it when given. The
 * hinge is placed from where the window's content really is (window pixels), as the system would report it.
 */
@Composable
fun ForcedWindow(
    size: DpSize,
    facts: WindowFacts,
    modifier: Modifier = Modifier,
    hinge: Hinge? = null,
    rtl: Boolean = false,
    railWidth: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
        DaylineTheme(ThemeMode.LIGHT, ColorTheme.DAYLINE) {
            val density = LocalDensity.current
            facts.density = density.density
            var origin by remember { mutableStateOf(IntOffset.Zero) }
            val fold =
                hinge?.let {
                    with(density) {
                        IntRect(
                            origin.x + it.left.roundToPx(),
                            origin.y,
                            origin.x + (it.left + it.width).roundToPx(),
                            origin.y + size.height.roundToPx(),
                        )
                    }
                }
            facts.hinge = fold
            val layout =
                AppLayout(
                    WindowSizeClass(size.width.value.toInt(), size.height.value.toInt()),
                    fold?.let { AppFold(it, vertical = true) },
                )
            val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            Box(modifier.size(size).onGloballyPositioned { origin = it.positionInWindow().round() }) {
                CompositionLocalProvider(LocalAppLayout provides layout, LocalLayoutDirection provides direction) {
                    // Like the rail: a strip at the start edge (the right in RTL) that the content sits beside.
                    Row(Modifier.fillMaxSize()) {
                        Spacer(Modifier.width(railWidth))
                        Box(Modifier.weight(1f)) { content() }
                    }
                }
            }
        }
    }
}
