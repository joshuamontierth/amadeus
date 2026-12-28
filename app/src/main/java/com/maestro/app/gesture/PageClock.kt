package com.maestro.app.gesture

/**
 * Knows how long the player usually spends on each page and how long they have been on this one,
 * and asks for a clearer gesture when a turn would come early. It never rules a turn out, because
 * practising jumps around.
 */
class PageClock(usualMs: Map<Int, Long> = emptyMap()) {
    private val usual = usualMs.toMutableMap()

    private var page = -1
    private var arrivedAt = 0L
    private var lastTurn: Turn? = null

    // The page just left by a forward turn, until it is clear the turn was meant.
    private var leftPage = -1
    private var leftAfterMs = 0L

    val usualMs: Map<Int, Long> get() = usual

    /** The player is now on [page], by [turn] or, when null, by some other way than turning. */
    fun arrive(page: Int, turn: Turn?, at: Long) {
        val spent = at - arrivedAt
        val undone = turn == Turn.BACK && lastTurn == Turn.NEXT && page == leftPage && spent < UNDO_MS
        if (!undone && spent >= UNDO_MS) learn()
        val resumeFrom = if (undone) leftAfterMs else 0L
        if (turn == Turn.NEXT && this.page >= 0) {
            leftPage = this.page
            leftAfterMs = spent
        } else {
            leftPage = -1
        }
        this.page = page
        arrivedAt = at - resumeFrom
        lastTurn = turn
    }

    fun caution(at: Long): Caution {
        val spent = at - arrivedAt
        val back = if (lastTurn == Turn.NEXT && spent < UNDO_MS) EASY else 1.1f
        if (lastTurn == Turn.BACK && spent < UNDO_MS) return Caution(1f, 1f)
        val expected = usual[page]
        val next = when {
            spent < TOO_SOON_MS -> EARLY
            expected == null -> 1f
            spent < 0.4f * expected -> EARLY
            spent < 0.75f * expected -> 1.1f
            spent < 1.5f * expected -> EASY
            else -> 1f
        }
        return Caution(next, back)
    }

    private fun learn() {
        if (leftPage < 0 || leftAfterMs !in SENSIBLE_MS) return
        val before = usual[leftPage]
        usual[leftPage] = if (before == null) leftAfterMs else (before + leftAfterMs) / 2
        leftPage = -1
    }

    private companion object {
        const val UNDO_MS = 6_000L
        const val TOO_SOON_MS = 4_000L
        const val EARLY = 1.3f
        const val EASY = 0.9f
        val SENSIBLE_MS = 6_000L..600_000L
    }
}
