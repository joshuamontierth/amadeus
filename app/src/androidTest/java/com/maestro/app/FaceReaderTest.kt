package com.maestro.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.maestro.app.camera.FaceReader
import com.maestro.app.gesture.FaceSignals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real model on a real face: NASA's portrait of Eileen Collins (public domain). */
@RunWith(AndroidJUnit4::class)
class FaceReaderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val portrait: Bitmap = instrumentation.context.assets.open("face.png").use(BitmapFactory::decodeStream)

    /** The portrait in a camera frame, [size] pixels wide and centred on [x], [y]. */
    private fun frame(size: Float, x: Float = 360f, y: Float = 480f, tilt: Float = 0f): Bitmap {
        val frame = Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val place = Matrix().apply {
            setRectToRect(RectF(0f, 0f, portrait.width.toFloat(), portrait.height.toFloat()), RectF(x - size / 2, y - size / 2, x + size / 2, y + size / 2), Matrix.ScaleToFit.CENTER)
            postRotate(tilt, x, y)
        }
        Canvas(frame).drawBitmap(portrait, place, Paint(Paint.FILTER_BITMAP_FLAG))
        return frame
    }

    private fun FaceReader.settle(frame: Bitmap, frames: Int = 25): FaceSignals? {
        var face: FaceSignals? = null
        repeat(frames) { face = read(frame) }
        return face
    }

    @Test fun readsAFace() = FaceReader(instrumentation.targetContext).use { reader ->
        val face = reader.settle(frame(700f))
        assertNotNull(face)
        Log.i("FaceReaderTest", "near: $face")
        assertEquals(0f, face!!.yaw, 8f)
        assertTrue("eyes open: $face", face.leftEyeOpen > 0.8f && face.rightEyeOpen > 0.8f)
    }

    @Test fun readsASmallFaceTheSameWay() = FaceReader(instrumentation.targetContext).use { reader ->
        // The face itself is about a fifth of the portrait's width: some 50 pixels here.
        val near = reader.settle(frame(700f))!!
        reader.forget()
        val far = reader.settle(frame(260f, x = 250f, y = 380f))
        Log.i("FaceReaderTest", "far: $far")
        assertNotNull("small face not found", far)
        assertEquals(near.yaw, far!!.yaw, 6f)
        assertEquals(near.pitch, far.pitch, 8f)
    }

    @Test fun tiltIsTowardThePlayersShoulder() = FaceReader(instrumentation.targetContext).use { reader ->
        val upright = reader.settle(frame(700f))!!
        // Clockwise in the picture is toward the player's left shoulder.
        val tilted = reader.settle(frame(700f, tilt = 20f))!!
        Log.i("FaceReaderTest", "tilted: $tilted")
        assertEquals(upright.roll - 20f, tilted.roll, 5f)
    }

    @Test fun noFaceNoReading() = FaceReader(instrumentation.targetContext).use { reader ->
        assertNull(reader.settle(Bitmap.createBitmap(720, 960, Bitmap.Config.ARGB_8888)))
    }

    @Test fun isFastEnough() = FaceReader(instrumentation.targetContext).use { reader ->
        val frame = frame(500f)
        reader.settle(frame)
        val start = System.nanoTime()
        repeat(60) { reader.read(frame) }
        val ms = (System.nanoTime() - start) / 60e6
        Log.i("FaceReaderTest", "%.1f ms a frame".format(ms))
        assertTrue("$ms ms a frame", ms < 60)
    }
}
