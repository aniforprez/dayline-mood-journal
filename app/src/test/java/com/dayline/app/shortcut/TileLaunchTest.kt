package com.dayline.app.shortcut

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.ui.quickentry.QuickEntryActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The tile service itself is not instantiated: a `TileService` only works once the system binds it. What is tested is
 * the launch it makes on a tap, which picks the call by API level.
 */
@RunWith(RobolectricTestRunner::class)
class TileLaunchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var pending: PendingIntent? = null
    private var plain: Intent? = null

    private fun tap() = launchNewEntryFromTile(context, { pending = it }, { plain = it })

    @Test
    @Config(sdk = [34])
    fun onApi34AndUpItStartsWithAnImmutablePendingIntent() {
        tap()
        assertNull(plain)
        val shadow = shadowOf(checkNotNull(pending))
        assertTrue(shadow.isActivity)
        assertNotEquals(0, shadow.flags and PendingIntent.FLAG_IMMUTABLE)
        assertQuickEntry(shadow.savedIntent)
    }

    @Test
    @Config(sdk = [33])
    fun belowApi34ItStartsWithTheIntent() {
        tap()
        assertNull(pending)
        val intent = checkNotNull(plain)
        assertNotEquals(0, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        assertQuickEntry(intent)
    }

    private fun assertQuickEntry(intent: Intent) {
        assertEquals(QuickEntryActivity::class.java.name, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
    }
}
