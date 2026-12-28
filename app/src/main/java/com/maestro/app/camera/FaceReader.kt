package com.maestro.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import com.maestro.app.gesture.FaceSignals
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Reads one player's face out of camera frames with MediaPipe's face landmark model, on the device.
 *
 * The model's face detector misses faces that are small in the picture, which is where a player
 * sitting back from the stand is. So it is shown a crop: first windows across the frame until a
 * face turns up, then a square that follows that face. That also keeps it on the same person when
 * someone else comes into view.
 */
class FaceReader(context: Context) : AutoCloseable {

    /** Where a face is, in frame pixels. */
    private class Face(val x: Float, val y: Float, val size: Float)

    private val landmarker = FaceLandmarker.createFromOptions(
        context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(2)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .build()
    )

    private val crop = Bitmap.createBitmap(CROP_PX, CROP_PX, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(crop)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    private var following: RectF? = null
    private var missed = 0
    private var nextWindow = 0

    /** The player's face in [frame], an upright and unmirrored picture, or null if it can't be read. */
    fun read(frame: Bitmap): FaceSignals? {
        val window = following ?: searchWindow(frame.width, frame.height)
        val result = detect(frame, window)
        val scale = window.width() / CROP_PX
        val faces = result.faceLandmarks().map { points ->
            val left = points.minOf { it.x() } * CROP_PX * scale + window.left
            val right = points.maxOf { it.x() } * CROP_PX * scale + window.left
            val top = points.minOf { it.y() } * CROP_PX * scale + window.top
            val bottom = points.maxOf { it.y() } * CROP_PX * scale + window.top
            Face((left + right) / 2, (top + bottom) / 2, max(right - left, bottom - top))
        }
        if (faces.isEmpty()) {
            if (++missed > MISSES_ALLOWED) following = null
            return null
        }
        val tracked = following
        val index = if (tracked == null) {
            faces.indices.maxBy { faces[it].size }
        } else {
            faces.indices.minBy { hypot(faces[it].x - tracked.centerX(), faces[it].y - tracked.centerY()) }
        }
        missed = 0
        nextWindow = 0
        follow(faces[index], window, frame)
        return if (cutOff(faces[index], frame)) null else signals(result, index)
    }

    fun forget() {
        following = null
        missed = 0
        nextWindow = 0
    }

    override fun close() = landmarker.close()

    private fun detect(frame: Bitmap, window: RectF): FaceLandmarkerResult {
        // Windows can reach past the frame; that part stays black.
        canvas.drawColor(Color.BLACK)
        val scale = CROP_PX / window.width()
        val source = Rect(
            max(0f, window.left).toInt(), max(0f, window.top).toInt(),
            min(frame.width.toFloat(), window.right).toInt(), min(frame.height.toFloat(), window.bottom).toInt()
        )
        val target = RectF(
            (source.left - window.left) * scale, (source.top - window.top) * scale,
            (source.right - window.left) * scale, (source.bottom - window.top) * scale
        )
        canvas.drawBitmap(frame, source, target, paint)
        return landmarker.detect(BitmapImageBuilder(crop).build())
    }

    /** The whole frame first, then closer looks at parts of it, one per camera frame. */
    private fun searchWindow(width: Int, height: Int): RectF {
        val long = max(width, height).toFloat()
        val short = min(width, height).toFloat()
        val windows = buildList {
            add(square(width / 2f, height / 2f, long))
            for (zoom in ZOOMS) {
                val side = short * zoom
                for (y in listOf(0.5f, 0.3f, 0.7f)) for (x in listOf(0.5f, 0.25f, 0.75f)) add(square(width * x, height * y, side))
            }
        }
        return windows[nextWindow++ % windows.size]
    }

    /** Moves the crop only when the face has wandered in it, so that it doesn't add jitter of its own. */
    private fun follow(face: Face, window: RectF, frame: Bitmap) {
        val side = min(face.size * ROOM, max(frame.width, frame.height).toFloat())
        val wandered = abs(face.x - window.centerX()) > WANDER * window.width() ||
            abs(face.y - window.centerY()) > WANDER * window.height()
        if (following == null || wandered || side / window.width() !in 0.8f..1.25f) following = square(face.x, face.y, side)
    }

    private fun cutOff(face: Face, frame: Bitmap): Boolean {
        val half = face.size * 0.38f
        return face.x - half < 0 || face.y - half < 0 || face.x + half > frame.width || face.y + half > frame.height
    }

    private fun signals(result: FaceLandmarkerResult, index: Int): FaceSignals? {
        val matrix = result.facialTransformationMatrixes().orElse(null)?.getOrNull(index) ?: return null
        val shapes = result.faceBlendshapes().orElse(null)?.getOrNull(index)?.associate { it.categoryName() to it.score() } ?: return null
        // Column-major 4x4: the first three columns are the face's own axes, scaled alike.
        val length = sqrt(matrix[0] * matrix[0] + matrix[1] * matrix[1] + matrix[2] * matrix[2])
        fun axis(row: Int, column: Int) = matrix[column * 4 + row] / length
        fun shape(name: String) = shapes[name] ?: 0f
        return FaceSignals(
            // The matrix has the picture's right as positive, which is the player's left.
            yaw = -degrees(atan2(axis(0, 2), axis(2, 2))),
            pitch = degrees(asin(axis(1, 2).coerceIn(-1f, 1f))),
            roll = degrees(atan2(axis(1, 0), axis(1, 1))),
            leftEyeOpen = 1f - shape("eyeBlinkLeft"),
            rightEyeOpen = 1f - shape("eyeBlinkRight"),
            mouthLeft = shape("mouthLeft"),
            mouthRight = shape("mouthRight")
        )
    }

    private fun degrees(radians: Float) = Math.toDegrees(radians.toDouble()).toFloat()

    private fun square(x: Float, y: Float, side: Float) = RectF(x - side / 2, y - side / 2, x + side / 2, y + side / 2)

    private companion object {
        const val CROP_PX = 384
        const val MISSES_ALLOWED = 3
        const val ROOM = 2.4f
        const val WANDER = 0.12f
        val ZOOMS = listOf(0.75f, 0.45f)
    }
}
