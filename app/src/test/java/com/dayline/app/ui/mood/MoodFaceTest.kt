package com.dayline.app.ui.mood

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodFaceTest {
    private fun face(level: Int) = MoodLevels.of(level)!!.face

    @Test
    fun everyLevelHasItsDiscAndFeatureColours() {
        val discs = listOf(0xFFFBCFC5, 0xFFFBD3A3, 0xFFF6E38A, 0xFFCDEBA8, 0xFFB2EBD3)
        // Level 2 is #C05F09, one step darker than the approved #C2610A, which is 2.98:1 on its disc (3:1 is the bar).
        val features = listOf(0xFFB02E1A, 0xFFC05F09, 0xFF8A7300, 0xFF4F8A14, 0xFF13804A)
        (1..5).forEach { level ->
            assertEquals("disc $level", Color(discs[level - 1]), face(level).disc)
            assertEquals("features $level", Color(features[level - 1]), face(level).features)
        }
    }

    @Test
    fun theMouthsAreAFrownASlightFrownFlatASmileAndAWideSmile() {
        assertEquals(
            listOf(
                "M8.2 16.4 q3.8 -3.6 7.6 0",
                "M8.6 15.8 q3.4 -1.8 6.8 0",
                "M8.6 15.2 h6.8",
                "M8.4 14.4 q3.6 3 7.2 0",
                "M7.8 13.6 q4.2 5.2 8.4 0 z",
            ),
            (1..5).map { face(it).mouth },
        )
    }

    @Test
    fun everyMouthIsAPathThatParses() {
        (1..5).forEach { level ->
            val nodes = PathParser().parsePathString(face(level).mouth).toNodes()
            assertTrue("level $level starts with a move", nodes.first() is PathNode.MoveTo)
        }
        val wide = PathParser().parsePathString(face(5).mouth).toNodes()
        assertTrue("the wide smile is closed", wide.last() is PathNode.Close)
    }

    @Test
    fun onlyTheWideSmileHasArcEyesAndAFilledMouth() {
        assertEquals(
            listOf("M7.9 10.4 q1.2 -1.4 2.4 0", "M13.7 10.4 q1.2 -1.4 2.4 0"),
            face(5).arcEyes,
        )
        (1..4).forEach { assertTrue("level $it has dot eyes", face(it).arcEyes.isEmpty()) }
        assertEquals(listOf(false, false, false, false, true), (1..5).map { face(it).mouthFilled })
    }

    @Test
    fun theFaceIsDrawnOnA24UnitGrid() {
        assertEquals(24f, FaceGeometry.GRID, 0f)
        assertEquals(12f, FaceGeometry.CENTER, 0f)
        assertEquals(10.3f, FaceGeometry.DISC_RADIUS, 0f)
        assertEquals(1.15f, FaceGeometry.EYE_RADIUS, 0f)
        assertEquals(1.5f, FaceGeometry.STROKE, 0f)
        assertEquals(listOf(Offset(9.1f, 10.2f), Offset(14.9f, 10.2f)), FaceGeometry.DOT_EYES)
    }

    @Test
    fun theFiveLevelsStillHaveTheirNames() {
        assertEquals(listOf(1, 2, 3, 4, 5), MoodLevels.all.map { it.level })
        val names = MoodLevels.all.map { it.nameRes }
        assertEquals(5, names.distinct().size)
    }
}
