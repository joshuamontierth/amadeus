package com.maestro.app.gesture

/**
 * Recognises a double blink and a long blink from how open the eyes are, relative to how open they
 * usually are. Ordinary blinks are single and short. Lids that droop as the player looks down at
 * the keys close slowly, and neither gesture accepts a slow start.
 */
class BlinkDetector {

    /** @property closedFor how long both eyes have been shut in a closure that could still be a long blink */
    class Reading(val doubleBlink: Boolean, val longBlink: Boolean, val closedFor: Long)

    private enum class Eyes { UNKNOWN, OPEN, CLOSED }

    private var eyes = Eyes.UNKNOWN
    private var changedAt = 0L
    private var changing: Eyes? = null
    private var changingSince = 0L
    private var lastFrameAt = NEVER
    private var lastOpenAt = NEVER
    private var deliberate = false
    private var longDone = false
    private var firstBlinkEndedAt = NEVER

    fun reset() {
        eyes = Eyes.UNKNOWN
        changing = null
        lastFrameAt = NEVER
        lastOpenAt = NEVER
        deliberate = false
        longDone = false
        firstBlinkEndedAt = NEVER
    }

    fun update(left: Float, right: Float, at: Long): Reading {
        val sparse = at - lastFrameAt >= SPARSE_FRAME_MS
        lastFrameAt = at
        val seen = when {
            left < CLOSED_BELOW && right < CLOSED_BELOW -> Eyes.CLOSED
            left > OPEN_ABOVE && right > OPEN_ABOVE -> Eyes.OPEN
            else -> null
        }
        var double = false
        if (seen == eyes) {
            changing = null
        } else if (seen != null) {
            if (changing != seen) {
                changing = seen
                changingSince = at
            }
            // One odd frame is noise, unless frames come so slowly that one is all a blink gets.
            if (at > changingSince || sparse) double = change(seen, changingSince)
        }
        if (seen == Eyes.OPEN) lastOpenAt = at

        val closedFor = if (eyes == Eyes.CLOSED && deliberate && !longDone) at - changedAt else 0L
        val long = closedFor >= LONG_MS
        if (long) longDone = true
        return Reading(double, long, closedFor)
    }

    /** Returns true when this change completes a double blink. */
    private fun change(to: Eyes, at: Long): Boolean {
        val from = eyes
        val lasted = at - changedAt
        eyes = to
        changedAt = at
        changing = null
        if (to == Eyes.CLOSED) {
            val crisp = lastOpenAt != NEVER && at - lastOpenAt <= CRISP_MS
            val pairing = at - firstBlinkEndedAt <= PAIR_GAP_MS
            deliberate = from == Eyes.OPEN && crisp && (lasted >= OPEN_BEFORE_MS || pairing)
            longDone = false
            return false
        }
        if (from != Eyes.CLOSED || !deliberate || lasted !in BLINK_MS) {
            firstBlinkEndedAt = NEVER
            return false
        }
        val second = at - lasted - firstBlinkEndedAt <= PAIR_GAP_MS
        firstBlinkEndedAt = if (second) NEVER else at
        return second
    }

    companion object {
        const val LONG_MS = 700L

        private const val CLOSED_BELOW = 0.55f
        private const val OPEN_ABOVE = 0.75f
        private const val SPARSE_FRAME_MS = 45L
        private const val CRISP_MS = 200L
        private const val OPEN_BEFORE_MS = 350L
        private const val PAIR_GAP_MS = 400L
        private val BLINK_MS = 50L..400L
        private const val NEVER = Long.MIN_VALUE / 2
    }
}
