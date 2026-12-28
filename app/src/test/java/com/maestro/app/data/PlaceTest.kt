package com.maestro.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceTest {
    private fun walk(pages: Int, side: Int, halves: Boolean) = generateSequence(Place(0)) { it.next(pages, side, halves) }.toList()

    @Test fun `whole pages`() = assertEquals(listOf(Place(0), Place(1), Place(2)), walk(3, 1, false))

    @Test fun `half pages`() =
        assertEquals(listOf(Place(0), Place(0, true), Place(1), Place(1, true), Place(2)), walk(3, 1, true))

    @Test fun `pairs of pages`() = assertEquals(listOf(Place(0), Place(2), Place(4)), walk(5, 2, false))

    @Test fun `going back retraces the way forward`() {
        for (side in 1..2) for (halves in listOf(false, true)) {
            val steps = walk(7, side, halves)
            for ((before, after) in steps.zipWithNext()) assertEquals(before, after.back(side, halves))
        }
    }

    @Test fun `stops at both ends`() {
        assertNull(Place(0).back(1, true))
        assertNull(Place(2).next(3, 1, true))
    }
}
