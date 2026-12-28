package com.maestro.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import com.maestro.app.gesture.GestureOutput
import com.maestro.app.gesture.Status
import com.maestro.app.gesture.Turn

data class FermataColors(val arc: Color, val filled: Color, val dot: Color)

// The same drawing as the launcher icon, in its coordinates.
private const val ARC = "M20,68.5C20,47 34.5,32.5 54,32.5C73.5,32.5 88,47 88,68.5H85.6C83.4,52.6 70.8,43.4 54,43.4C37.2,43.4 24.6,52.6 22.4,68.5Z"
private const val LEFT = 18f
private const val TOP = 30.5f
private const val WIDTH = 72f
private const val HEIGHT = 42f
private const val DOT_Y = 62.5f
private const val DOT_RADIUS = 7.6f
private const val DOT_TRAVEL = 15f

/**
 * The fermata, live: its dot follows the player's head and its arc fills as a gesture builds,
 * toward the side the page will turn. The dot goes when no face can be seen.
 */
@Composable
fun LiveFermata(gesture: State<GestureOutput>, colors: FermataColors, modifier: Modifier = Modifier) {
    val now by gesture
    val seen by animateFloatAsState(
        when (now.status) {
            Status.NO_FACE -> 0f
            Status.SETTLING -> 0.45f
            else -> 1f
        },
        tween(180), label = "seen"
    )
    // Fills with the gesture itself, and drains rather than vanishing when it ends.
    val drained by animateFloatAsState(now.progress, tween(if (now.progress > 0f) 0 else 260), label = "progress")
    val side = remember { arrayOf(Turn.NEXT) }
    now.building?.let { side[0] = it }
    val lean by animateFloatAsState(now.lean, tween(60), label = "lean")
    Fermata(colors, modifier, lean = { lean }, progress = { drained }, side = { side[0] }, dotAlpha = { seen })
}

@Composable
fun Fermata(
    colors: FermataColors,
    modifier: Modifier = Modifier,
    lean: () -> Float = { 0.43f },
    progress: () -> Float = { 1f },
    side: () -> Turn = { Turn.NEXT },
    dotAlpha: () -> Float = { 1f }
) {
    val arc = remember { PathParser().parsePathString(ARC).toPath() }
    Canvas(modifier.aspectRatio(WIDTH / HEIGHT)) {
        val unit = size.width / WIDTH
        scale(unit, pivot = Offset.Zero) {
            translate(-LEFT, -TOP) {
                val filled = progress().coerceIn(0f, 1f)
                if (filled < 1f) drawPath(arc, colors.arc)
                if (filled > 0f) {
                    val span = 70f * filled
                    val from = if (side() == Turn.NEXT) 19f else 89f - span
                    clipRect(left = from, top = 0f, right = from + span, bottom = 108f) { drawPath(arc, colors.filled) }
                }
                drawCircle(colors.dot, DOT_RADIUS, Offset(54f + DOT_TRAVEL * lean(), DOT_Y), alpha = dotAlpha())
            }
        }
    }
}
