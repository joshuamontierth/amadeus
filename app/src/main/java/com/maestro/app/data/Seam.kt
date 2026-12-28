package com.maestro.app.data

import kotlin.math.abs

/** Where to join the top of one page to the bottom of another without cutting through a line of music. */
object Seam {
    /**
     * [playing] and [coming] hold how much ink each row of the two pictures has, top to bottom.
     * Returns the row, as a fraction of the height, nearest the middle that cuts the least. The
     * page still being played counts for more.
     */
    fun find(playing: IntArray, coming: IntArray): Float {
        val rows = minOf(playing.size, coming.size)
        if (rows < 10) return 0.5f
        val band = rows / 80
        fun ink(page: IntArray, row: Int): Int {
            var sum = 0
            for (r in (row - band).coerceAtLeast(0)..(row + band).coerceAtMost(rows - 1)) sum += page[r]
            return sum
        }
        val best = (rows * 35 / 100..rows * 65 / 100).minBy { row ->
            val distance = abs(row - rows / 2f) / rows
            3f * ink(playing, row) + ink(coming, row) + distance * rows * 0.2f
        }
        return best / rows.toFloat()
    }
}
