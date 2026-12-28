package com.maestro.app.data

/**
 * Where the reader is in a score.
 *
 * @property page the first page on screen
 * @property half the next page has come in over the top (or, with two pages side by side, over the
 * left), and what was being played is still there below it (or on the right)
 */
data class Place(val page: Int, val half: Boolean = false) {

    fun next(pages: Int, side: Int, halves: Boolean): Place? = when {
        page + side >= pages -> null
        halves && !half -> copy(half = true)
        else -> Place(page + side)
    }

    fun back(side: Int, halves: Boolean): Place? = when {
        half -> copy(half = false)
        page == 0 -> null
        halves -> Place((page - side).coerceAtLeast(0), half = true)
        else -> Place((page - side).coerceAtLeast(0))
    }
}
