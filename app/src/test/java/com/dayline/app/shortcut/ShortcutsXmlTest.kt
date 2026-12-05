package com.dayline.app.shortcut

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.dayline.app.R
import com.dayline.app.ui.quickentry.QuickEntryActivity
import com.dayline.app.ui.quickmood.QuickMoodActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** What `shortcuts.xml` declares for one shortcut. */
private data class DeclaredShortcut(
    val id: String?,
    val shortLabel: Int,
    val longLabel: Int,
    val action: String?,
    val targetClass: String?,
    val targetPackage: String?,
)

@RunWith(RobolectricTestRunner::class)
class ShortcutsXmlTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val android = "http://schemas.android.com/apk/res/android"

    private fun declared(): List<DeclaredShortcut> {
        val parser = context.resources.getXml(R.xml.shortcuts)
        val found = mutableListOf<DeclaredShortcut>()
        var current: DeclaredShortcut? = null
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "shortcut" ->
                    current =
                        DeclaredShortcut(
                            id = parser.getAttributeValue(android, "shortcutId"),
                            shortLabel = parser.getAttributeResourceValue(android, "shortcutShortLabel", 0),
                            longLabel = parser.getAttributeResourceValue(android, "shortcutLongLabel", 0),
                            action = null,
                            targetClass = null,
                            targetPackage = null,
                        )
                "intent" ->
                    found +=
                        checkNotNull(current).copy(
                            action = parser.getAttributeValue(android, "action"),
                            targetClass = parser.getAttributeValue(android, "targetClass"),
                            targetPackage = parser.getAttributeValue(android, "targetPackage"),
                        )
            }
        }
        return found
    }

    @Test
    fun declaresNewEntryThenCheckInMood() {
        assertEquals(listOf("new_entry", "check_in_mood"), declared().map { it.id })
    }

    @Test
    fun newEntryOpensTheQuickEntryDrawerDirectly() {
        val shortcut = declared()[0]
        val expected = DeepLinks.quickEntryIntent(context)
        assertEquals(expected.action, shortcut.action)
        assertEquals(expected.component?.className, shortcut.targetClass)
        assertEquals(QuickEntryActivity::class.java.name, shortcut.targetClass)
        assertEquals(context.packageName, shortcut.targetPackage)
        assertEquals(R.string.shortcut_new_entry_short, shortcut.shortLabel)
        assertEquals(R.string.shortcut_new_entry_long, shortcut.longLabel)
    }

    @Test
    fun checkInMoodOpensTheFacesDialogDirectly() {
        val shortcut = declared()[1]
        val expected = DeepLinks.quickMoodIntent(context)
        assertEquals(expected.action, shortcut.action)
        assertEquals(expected.component?.className, shortcut.targetClass)
        assertEquals(QuickMoodActivity::class.java.name, shortcut.targetClass)
        assertEquals(context.packageName, shortcut.targetPackage)
        assertEquals(R.string.shortcut_mood_short, shortcut.shortLabel)
        assertEquals(R.string.shortcut_mood_long, shortcut.longLabel)
    }
}
