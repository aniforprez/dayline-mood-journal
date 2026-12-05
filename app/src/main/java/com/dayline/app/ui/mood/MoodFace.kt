package com.dayline.app.ui.mood

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/** A face's mouth and eyes as paths, parsed once. */
private class FacePaths(
    val mouth: Path,
    val arcEyes: List<Path>,
)

private fun FaceShape.paths() =
    FacePaths(
        mouth = PathParser().parsePathString(mouth).toPath(),
        arcEyes = arcEyes.map { PathParser().parsePathString(it).toPath() },
    )

/**
 * The mood face of [level], drawn at [size] x [size]: a disc with two eyes and a mouth in the level's colours (see
 * [FaceShape]). Its accessible name is the level's name (or [description], when the spot words it differently),
 * unless [decorative]: the caller hides the face when a merged row already says the mood.
 */
@Composable
fun MoodFace(
    level: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    decorative: Boolean = false,
    description: String? = null,
) {
    val mood = MoodLevels.of(level) ?: return
    val shape = mood.face
    val paths = remember(level) { shape.paths() }
    val semanticsModifier =
        if (decorative) {
            Modifier.clearAndSetSemantics {}
        } else {
            val name = description ?: stringResource(mood.nameRes)
            Modifier.semantics {
                contentDescription = name
                role = Role.Image
            }
        }
    Canvas(modifier.size(size).then(semanticsModifier)) {
        val unit = this.size.minDimension / FaceGeometry.GRID
        withTransform({ scale(unit, unit, pivot = Offset.Zero) }) {
            drawCircle(
                shape.disc,
                radius = FaceGeometry.DISC_RADIUS,
                center = Offset(FaceGeometry.CENTER, FaceGeometry.CENTER),
            )
            val line = Stroke(FaceGeometry.STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (paths.arcEyes.isEmpty()) {
                FaceGeometry.DOT_EYES.forEach { drawCircle(shape.features, FaceGeometry.EYE_RADIUS, it) }
            } else {
                paths.arcEyes.forEach { drawPath(it, shape.features, style = line) }
            }
            if (shape.mouthFilled) drawPath(paths.mouth, shape.features, style = Fill)
            drawPath(paths.mouth, shape.features, style = line)
        }
    }
}
