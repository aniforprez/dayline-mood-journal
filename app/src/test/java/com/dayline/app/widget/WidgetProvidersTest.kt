package com.dayline.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Each widget's picker entry: its size in launcher cells, a description and a preview. */
class WidgetProvidersTest {
    private fun provider(name: String): Element {
        val file = File("src/main/res/xml/$name.xml")
        assertTrue("${file.path} exists", file.exists())
        return DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(file)
            .documentElement
    }

    private fun Element.attr(name: String) = getAttribute("android:$name")

    private fun assertWidget(
        name: String,
        columns: Int,
        rows: Int,
    ) {
        val info = provider(name)
        assertEquals("$name columns", columns.toString(), info.attr("targetCellWidth"))
        assertEquals("$name rows", rows.toString(), info.attr("targetCellHeight"))
        assertTrue("$name has a description", info.attr("description").startsWith("@string/"))
        assertTrue("$name has a preview", info.attr("previewImage").startsWith("@drawable/"))
    }

    @Test
    fun theWriteWidgetIsOneCell() = assertWidget("widget_write", 1, 1)

    @Test
    fun theMoodWidgetIsFourCellsWideAndOneTall() = assertWidget("widget_mood", 4, 1)

    @Test
    fun theWeekWidgetIsFourCellsWideAndOneTall() = assertWidget("widget_week", 4, 1)

    @Test
    fun theTodayWidgetIsFourByTwoAndResizable() {
        assertWidget("widget_today", 4, 2)
        val info = provider("widget_today")
        assertEquals("horizontal|vertical", info.attr("resizeMode"))
        assertTrue("it can shrink in height", info.attr("minResizeHeight").endsWith("dp"))
        assertTrue("it can shrink in width", info.attr("minResizeWidth").endsWith("dp"))
    }

    @Test
    fun theMoodAndWriteWidgetIsOneCellWideAndTwoTall() = assertWidget("widget_mood_write", 1, 2)
}
