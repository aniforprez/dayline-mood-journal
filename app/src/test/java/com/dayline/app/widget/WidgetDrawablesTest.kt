package com.dayline.app.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.dayline.app.ui.mood.MoodLevels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Glance cannot draw on a Canvas, so each face and the write icon are vector drawables. They are checked against the
 * app's own shape data: a face's disc, features and paths are those of [MoodLevels], and the write icon uses only
 * the approved colours.
 */
class WidgetDrawablesTest {
    private class VectorPath(
        val data: String,
        val fill: String?,
        val stroke: String?,
    )

    private fun vectorPaths(name: String): List<VectorPath> {
        val file = File("src/main/res/drawable/$name.xml")
        assertTrue("${file.path} exists", file.exists())
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val paths = xml.getElementsByTagName("path")
        return (0 until paths.length).map { index ->
            val path = paths.item(index) as Element

            fun attr(name: String) = path.getAttribute("android:$name").takeIf { it.isNotEmpty() }?.let(::hex)
            VectorPath(path.getAttribute("android:pathData"), attr("fillColor"), attr("strokeColor"))
        }
    }

    private companion object {
        const val HEX_DIGITS = 6
        const val RGB_MASK = 0xFFFFFF
    }

    /** "#FFB02E1A" and "#B02E1A" alike: the six digits of the colour. */
    private fun hex(color: String) = color.removePrefix("#").takeLast(HEX_DIGITS).uppercase()

    private fun hex(color: Color) = "%06X".format(color.toArgb() and RGB_MASK)

    @Test
    fun eachFaceDrawableIsTheAppsFaceInItsColours() {
        MoodLevels.all.forEach { mood ->
            val shape = mood.face
            val paths = vectorPaths("ic_widget_face_${mood.level}")
            val disc = hex(shape.disc)
            val features = hex(shape.features)
            val colours = paths.flatMap { listOfNotNull(it.fill, it.stroke) }.toSet()
            assertEquals("level ${mood.level} colours", setOf(disc, features), colours)
            assertEquals("level ${mood.level} disc", disc, paths.first().fill)

            val mouth = paths.single { it.data == shape.mouth }
            assertEquals(features, mouth.stroke)
            assertEquals("level ${mood.level} filled mouth", if (shape.mouthFilled) features else null, mouth.fill)
            shape.arcEyes.forEach { eye ->
                assertEquals(features, paths.single { it.data == eye }.stroke)
            }
        }
    }

    @Test
    fun eachFaceDrawableDrawsItsDotEyesOrItsArcEyes() {
        MoodLevels.all.forEach { mood ->
            val paths = vectorPaths("ic_widget_face_${mood.level}")
            // The disc, the mouth, and then either the two arc eyes or the two dot eyes.
            assertEquals("level ${mood.level} paths", 2 + 2, paths.size)
        }
    }

    @Test
    fun theWriteIconUsesOnlyTheApprovedColours() {
        val colours = vectorPaths("ic_widget_write").flatMap { listOfNotNull(it.fill, it.stroke) }.toSet()
        assertEquals(setOf("F5EFE3", "E8C99A", "2F5D62", "E0A85A"), colours)
    }

    @Test
    fun theWritePencilHasATealBodyAndASunEraserAndNothingElse() {
        val paths = vectorPaths("ic_widget_write")
        assertEquals(1, paths.count { it.fill == "E0A85A" })
        assertEquals(1, paths.count { it.fill == "2F5D62" })
        assertEquals("The tilted page behind", 1, paths.count { it.fill == "E8C99A" })
        assertEquals("The front page", 1, paths.count { it.fill == "F5EFE3" })
        assertEquals("The three wavy lines", 1, paths.count { it.stroke == "2F5D62" })
        assertFalse(paths.any { it.fill == null && it.stroke == null })
    }
}
