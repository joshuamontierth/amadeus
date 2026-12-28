package com.maestro.app.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws the pages of a PDF. The platform renderer opens one page at a time, so calls take turns. */
class PdfPages(file: File) : AutoCloseable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private val inked = HashMap<Int, RectF>()
    private var closed = false

    val count: Int = renderer.pageCount

    /** Page [index] on white, as large as fits in [maxWidth] by [maxHeight]; [trim] leaves out its empty margins. */
    @Synchronized
    fun render(index: Int, maxWidth: Int, maxHeight: Int, trim: Boolean): Bitmap {
        check(!closed)
        val area = if (trim) inkedArea(index) else WHOLE
        renderer.openPage(index).use { page ->
            val width = page.width * area.width()
            val height = page.height * area.height()
            val scale = min(maxWidth / width, maxHeight / height)
            val bitmap = blank((width * scale).roundToInt(), (height * scale).roundToInt())
            val place = Matrix().apply {
                postTranslate(-area.left * page.width, -area.top * page.height)
                postScale(scale, scale)
            }
            page.render(bitmap, null, place, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            return bitmap
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        renderer.close()
        descriptor.close()
    }

    /** The part of a page with anything on it, in fractions of the page, with a little room around it. */
    private fun inkedArea(index: Int): RectF = inked.getOrPut(index) {
        renderer.openPage(index).use { page ->
            val width = PROBE_WIDTH
            val height = (PROBE_WIDTH * page.height / page.width.toFloat()).roundToInt().coerceAtLeast(1)
            val bitmap = blank(width, height)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            bitmap.recycle()
            var left = width
            var right = -1
            var top = height
            var bottom = -1
            for (y in 0 until height) for (x in 0 until width) {
                if (Color.green(pixels[y * width + x]) < INK_BELOW) {
                    left = min(left, x)
                    right = max(right, x)
                    top = min(top, y)
                    bottom = max(bottom, y)
                }
            }
            if (right < left) return@use WHOLE
            RectF(
                (left / width.toFloat() - ROOM).coerceAtLeast(0f), (top / height.toFloat() - ROOM).coerceAtLeast(0f),
                ((right + 1) / width.toFloat() + ROOM).coerceAtMost(1f), ((bottom + 1) / height.toFloat() + ROOM).coerceAtMost(1f)
            )
        }
    }

    private fun blank(width: Int, height: Int) =
        Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }

    private companion object {
        val WHOLE = RectF(0f, 0f, 1f, 1f)
        const val PROBE_WIDTH = 240
        const val INK_BELOW = 170
        const val ROOM = 0.015f
    }
}
