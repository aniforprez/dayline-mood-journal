package com.dayline.app.shortcut

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

private const val TILE_REQUEST_CODE = 1003

/**
 * Opens the quick-entry drawer from [context]: with a [PendingIntent] on Android 14 and up, which is the only form
 * `startActivityAndCollapse` still takes there, and with the plain intent below it.
 */
internal fun launchNewEntryFromTile(
    context: Context,
    withPendingIntent: (PendingIntent) -> Unit,
    withIntent: (Intent) -> Unit,
) {
    val intent = DeepLinks.quickEntryIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        withPendingIntent(
            PendingIntent.getActivity(
                context,
                TILE_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    } else {
        withIntent(intent)
    }
}

/** The quick-settings tile "New entry": a tap collapses the shade and opens the quick-entry drawer over the screen. */
class DaylineTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let {
            it.state = Tile.STATE_INACTIVE
            it.updateTile()
        }
    }

    // The two calls are picked by API level in launchNewEntryFromTile, which the lint cannot see: the Intent form is
    // only used below API 34, where the PendingIntent form does not exist.
    @SuppressLint("NewApi", "StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        launchNewEntryFromTile(
            this,
            withPendingIntent = { startActivityAndCollapse(it) },
            withIntent = { startActivityAndCollapse(it) },
        )
    }
}
