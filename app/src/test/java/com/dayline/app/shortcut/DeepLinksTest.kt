package com.dayline.app.shortcut

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.MainActivity
import com.dayline.app.ui.quickentry.QuickEntryActivity
import com.dayline.app.ui.quickmood.QuickMoodActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class DeepLinksTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun newEntryIntentRoundTrips() {
        assertEquals(DeepLinkRequest.NewEntry(), DeepLinks.parse(DeepLinks.newEntryIntent(context)))
    }

    @Test
    fun newEntryIntentCarriesItsTextThroughParse() {
        val intent = DeepLinks.newEntryIntent(context, "half a thought\nand more")
        assertEquals(DeepLinkRequest.NewEntry("half a thought\nand more"), DeepLinks.parse(intent))
    }

    @Test
    fun theTextOfAHandledNewEntryLinkIsConsumedAndClearedFromTheIntent() {
        val intent = DeepLinks.newEntryIntent(context, "private words")
        DeepLinks.parse(intent)
        assertNull("consumed once", DeepLinks.parse(intent))
        assertFalse("the text does not stay on the intent", intent.hasExtra(DeepLinks.EXTRA_TEXT))
    }

    @Test
    fun aNonTextTextExtraParsesAsNoText() {
        val intent = DeepLinks.newEntryIntent(context).putExtra(DeepLinks.EXTRA_TEXT, 42)
        assertEquals(DeepLinkRequest.NewEntry(), DeepLinks.parse(intent))
    }

    @Test
    fun quickEntryIntentOpensTheDrawerDirectlyNotThroughMainActivity() {
        val intent = DeepLinks.quickEntryIntent(context)
        assertEquals(DeepLinks.ACTION_QUICK_ENTRY, intent.action)
        assertEquals(QuickEntryActivity::class.java.name, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
        assertNull("not a link for MainActivity", DeepLinks.parse(intent))
    }

    @Test
    fun dayIntentRoundTripsItsDate() {
        val date = LocalDate.of(2026, 11, 20)
        assertEquals(DeepLinkRequest.Day(date), DeepLinks.parse(DeepLinks.dayIntent(context, date)))
    }

    @Test
    fun entryIntentRoundTripsItsId() {
        assertEquals(DeepLinkRequest.Entry(42), DeepLinks.parse(DeepLinks.entryIntent(context, 42)))
    }

    @Test
    fun homeIntentRoundTrips() {
        assertEquals(DeepLinkRequest.Home, DeepLinks.parse(DeepLinks.homeIntent(context)))
    }

    @Test
    fun everyLinkTargetsMainActivityExplicitly() {
        listOf(
            DeepLinks.newEntryIntent(context),
            DeepLinks.dayIntent(context, LocalDate.of(2026, 11, 20)),
            DeepLinks.entryIntent(context, 1),
            DeepLinks.homeIntent(context),
        ).forEach {
            assertEquals(MainActivity::class.java.name, it.component?.className)
            assertEquals(context.packageName, it.component?.packageName)
        }
    }

    @Test
    fun anIntentThatIsNotALinkParsesToNull() {
        assertNull(DeepLinks.parse(Intent()))
        assertNull(DeepLinks.parse(Intent(Intent.ACTION_MAIN)))
        assertNull(DeepLinks.parse(Intent("com.example.action.NEW_ENTRY")))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_QUICK_MOOD)))
    }

    @Test
    fun aMalformedOrMissingDateParsesToNull() {
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_DAY)))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_DAY).putExtra(DeepLinks.EXTRA_DATE, "not a date")))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_DAY).putExtra(DeepLinks.EXTRA_DATE, "2026-13-40")))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_DAY).putExtra(DeepLinks.EXTRA_DATE, 20261120)))
    }

    @Test
    fun aMissingOrNonsenseEntryIdParsesToNull() {
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_ENTRY)))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_ENTRY).putExtra(DeepLinks.EXTRA_ID, 0L)))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_ENTRY).putExtra(DeepLinks.EXTRA_ID, -5L)))
        assertNull(DeepLinks.parse(Intent(DeepLinks.ACTION_ENTRY).putExtra(DeepLinks.EXTRA_ID, "12")))
    }

    @Test
    fun aHandledLinkIsConsumedSoTheNextParseFindsNothing() {
        val intent = DeepLinks.dayIntent(context, LocalDate.of(2026, 11, 20))
        assertEquals(DeepLinkRequest.Day(LocalDate.of(2026, 11, 20)), DeepLinks.parse(intent))
        assertNull("consumed once", DeepLinks.parse(intent))
        val entry = DeepLinks.entryIntent(context, 7)
        DeepLinks.parse(entry)
        assertNull(DeepLinks.parse(entry))
    }

    @Test
    fun relaunchFromRecentsDoesNotReopenTheLink() {
        val intent = DeepLinks.newEntryIntent(context).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(DeepLinks.parse(intent))
    }

    @Test
    fun quickMoodIntentOpensTheFacesDialogDirectlyNotThroughMainActivity() {
        val intent = DeepLinks.quickMoodIntent(context)
        assertEquals(DeepLinks.ACTION_QUICK_MOOD, intent.action)
        assertEquals(QuickMoodActivity::class.java.name, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
        assertNull("not a link for MainActivity", DeepLinks.parse(intent))
    }
}
