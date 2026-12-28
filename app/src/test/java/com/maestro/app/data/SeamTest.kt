package com.maestro.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeamTest {
    /** Rows of a page with lines of music at the given fractions of its height. */
    private fun page(vararg lines: ClosedFloatingPointRange<Float>) =
        IntArray(1000) { row -> if (lines.any { row / 1000f in it }) 200 else 0 }

    @Test fun `joins in the gap nearest the middle`() {
        val lines = page(0.1f..0.25f, 0.3f..0.42f, 0.47f..0.6f, 0.68f..0.8f)
        assertEquals(0.445f, Seam.find(lines, lines), 0.02f)
    }

    @Test fun `spares the page being played when the gaps don't line up`() {
        val playing = page(0.3f..0.44f, 0.48f..0.62f)
        val coming = page(0.35f..0.5f, 0.54f..0.7f)
        val seam = Seam.find(playing, coming)
        assertTrue("$seam", seam in 0.44f..0.48f || seam > 0.62f)
    }

    @Test fun `an empty page joins in the middle`() = assertEquals(0.5f, Seam.find(IntArray(1000), IntArray(1000)), 0.01f)
}
