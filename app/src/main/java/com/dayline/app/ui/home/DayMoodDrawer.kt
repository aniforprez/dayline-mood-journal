package com.dayline.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.dayline.app.R
import com.dayline.app.domain.DayOverview
import com.dayline.app.ui.mood.MoodLevels
import com.dayline.app.ui.quickmood.DrawerAction
import com.dayline.app.ui.quickmood.MoodDrawerContent
import com.dayline.app.ui.quickmood.QuickMoodDrawer
import java.time.format.DateTimeFormatter

/**
 * The mood drawer for one day of the week strip. Its title is the day ("Thursday, 3 December"); a line says where the
 * day's mood comes from. A face reports [onMood] (the day mood is then set by hand); "Use check-ins", only when it was,
 * reports [onUseCheckins]. The scrim, a drag down and Back report [onDismiss] and change nothing.
 */
@Composable
fun DayMoodDrawer(
    day: DayOverview,
    onMood: (Int) -> Unit,
    onUseCheckins: () -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val title = remember(day.date, locale) { DateTimeFormatter.ofPattern("EEEE, d MMMM", locale).format(day.date) }
    val checkinsSay = day.checkinMood?.let { MoodLevels.of(it) }?.let { stringResource(it.nameRes) }
    val subtitle =
        when {
            day.isExplicit && checkinsSay != null -> stringResource(R.string.day_mood_drawer_set_checkins, checkinsSay)
            day.isExplicit -> stringResource(R.string.day_mood_drawer_set)
            checkinsSay != null -> stringResource(R.string.day_mood_drawer_auto, checkinsSay)
            else -> stringResource(R.string.day_mood_drawer_auto_none)
        }
    val useCheckins = stringResource(R.string.day_mood_drawer_use_checkins)
    QuickMoodDrawer(
        onMood = onMood,
        onDismiss = onDismiss,
        content =
            MoodDrawerContent(
                title = title,
                subtitle = subtitle,
                selected = day.moodLevel.takeIf { day.isExplicit },
                extraAction = if (day.isExplicit) DrawerAction(useCheckins, onUseCheckins) else null,
            ),
    )
}
