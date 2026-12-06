package com.dayline.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dayline.app.ui.theme.Spacing

private val RailWidth = 80.dp

/**
 * The navigation rail of the wide layout, on the start edge in place of the notched bottom bar: the + button on top,
 * then [tabs]. It stays clear of the system bars and the display cutout on its side and its top and bottom. A phone on
 * its side is short, so the column scrolls instead of squeezing its last items, and its text stops growing at
 * [BottomBarMetrics.MAX_FONT_SCALE] as the bar's does: every item keeps its full touch height.
 */
@Composable
internal fun AppNavigationRail(
    onNewEntry: () -> Unit,
    modifier: Modifier = Modifier,
    tabs: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val cappedDensity = Density(density.density, density.fontScale.coerceAtMost(BottomBarMetrics.MAX_FONT_SCALE))
    Surface(
        modifier = modifier.testTag("navigationRail").fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        CompositionLocalProvider(LocalDensity provides cappedDensity) {
            val insets =
                WindowInsets.systemBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            Column(
                modifier =
                    Modifier
                        .windowInsetsPadding(insets)
                        .width(RailWidth)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = Spacing.Sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.Xs),
            ) {
                NewEntryButton(onClick = onNewEntry)
                Spacer(Modifier.height(Spacing.Sm))
                tabs()
            }
        }
    }
}

/** One tab of the rail: the icon and its label, always shown, and the tab's name for TalkBack as on the bar. */
@Composable
internal fun RailTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationRailItem(
        selected = selected,
        onClick = onClick,
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label, maxLines = 1) },
        modifier = Modifier.semantics { contentDescription = label },
        alwaysShowLabel = true,
    )
}
