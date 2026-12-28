package com.maestro.app.gesture

import kotlin.math.abs
import kotlin.math.min

/**
 * Turns face signals into page turns. Pure logic on a clock the caller provides; not thread-safe.
 *
 * Head flicks come from [FlickDetector] and blinks from [BlinkDetector]. The others (mouth and
 * wink) are poses: they count once held for a moment, measured against how the player's face
 * normally looks, and only while the head is still, since a moving head distorts all of them.
 */
class GestureEngine {
    private val yawFilter = OneEuroFilter(minCutoffHz = 5f, beta = 0.15f)
    private val pitchFilter = OneEuroFilter(minCutoffHz = 5f, beta = 0.15f)
    private val rollFilter = OneEuroFilter(minCutoffHz = 5f, beta = 0.15f)

    private val flicks = FlickDetector()
    private val blinks = BlinkDetector()

    private val yaws = History(STILL_MS)
    private val pitches = History(STILL_MS)
    private val facing = Baseline(0f)
    private val leftEye = Baseline(1f)
    private val rightEye = Baseline(1f)
    private val mouth = Baseline(0f)

    private var seenSince = NEVER
    private var lastSeenAt = NEVER
    private var lastTurn: Turn? = null
    private var lastTurnAt = NEVER

    private var pose = Gesture.NONE
    private var poseHeldMs = 0L
    private var poseLostAt = NEVER
    private var poseSpent = false
    private var faceRestingSince = NEVER

    fun reset() {
        forgetFace()
        lastSeenAt = NEVER
        lastTurn = null
        lastTurnAt = NEVER
    }

    /** [face] is null when there is no face this frame, or none that can be trusted. */
    fun onFrame(face: FaceSignals?, config: GestureConfig, at: Long, caution: Caution = Caution()): GestureOutput {
        if (face == null) {
            if (at - lastSeenAt > FACE_GAP_MS) forgetFace()
            return GestureOutput(Status.NO_FACE)
        }
        if (seenSince == NEVER) seenSince = at
        val dt = (at - lastSeenAt).coerceIn(0L, LONGEST_FRAME_MS)
        lastSeenAt = at

        val yaw = yawFilter.filter(face.yaw, at)
        val pitch = pitchFilter.filter(face.pitch, at)
        val roll = rollFilter.filter(face.roll, at)
        yaws.add(yaw, at)
        pitches.add(pitch, at)

        val flick = flicks.update(yaw, pitch, roll, at) { side ->
            val turn = config.turnFor(if (side > 0) Gesture.FLICK_RIGHT else Gesture.FLICK_LEFT)
            val more = turn?.let(caution::of) ?: 1f
            FlickDetector.Demand(more * flickDegrees(config.sensitivity), more * flickSpeed(config.sensitivity))
        }
        facing.update(yaw, at)
        val lean = ((yaw - facing.value) / FULL_LEAN_DEG).coerceIn(-1f, 1f)

        val still = yaws.range(at - STILL_MS) <= STILL_DEG && pitches.range(at - STILL_MS) <= STILL_DEG
        if (still) {
            leftEye.update(face.leftEyeOpen, at)
            rightEye.update(face.rightEyeOpen, at)
            mouth.update(face.mouthRight - face.mouthLeft, at)
        }
        val left = (face.leftEyeOpen / leftEye.value.coerceAtLeast(MIN_OPEN)).coerceIn(0f, 1f)
        val right = (face.rightEyeOpen / rightEye.value.coerceAtLeast(MIN_OPEN)).coerceIn(0f, 1f)
        val blink = if (still) blinks.update(left, right, at) else BlinkDetector.Reading(false, false, 0L).also { blinks.reset() }

        val learning = at - seenSince < LEARN_MS
        fun allowed(turn: Turn) = !learning && (turn != lastTurn || at - lastTurnAt >= REPEAT_MS)

        if (flick.direction != 0) {
            val turn = config.turnFor(if (flick.direction > 0) Gesture.FLICK_RIGHT else Gesture.FLICK_LEFT)
            if (turn != null && allowed(turn)) {
                if (flick.fired) return fire(turn, lean, at)
                return GestureOutput(Status.BUILDING, lean, flick.progress, turn)
            }
        }
        val blinkTurn = when {
            blink.doubleBlink -> config.turnFor(Gesture.DOUBLE_BLINK)
            blink.longBlink -> config.turnFor(Gesture.LONG_BLINK)
            else -> null
        }
        if (blinkTurn != null && allowed(blinkTurn)) return fire(blinkTurn, lean, at)

        val shown = if (still) readPose(left, right, face, config, caution) else Gesture.NONE
        val held = holdPose(shown, dt, at)
        val poseTurn = config.turnFor(pose)
        if (poseTurn != null && !poseSpent && allowed(poseTurn)) {
            if (held >= POSE_HOLD_MS) {
                poseSpent = true
                return fire(poseTurn, lean, at)
            }
            return GestureOutput(Status.BUILDING, lean, held / POSE_HOLD_MS.toFloat(), poseTurn)
        }
        val longTurn = config.turnFor(Gesture.LONG_BLINK)
        if (longTurn != null && blink.closedFor > LONG_BLINK_SHOWS_MS) {
            return GestureOutput(Status.BUILDING, lean, min(1f, blink.closedFor / BlinkDetector.LONG_MS.toFloat()), longTurn)
        }
        val settled = !learning && if (config.uses(Gesture.FLICK_LEFT, Gesture.FLICK_RIGHT)) flick.settled else still
        return GestureOutput(if (settled) Status.READY else Status.SETTLING, lean)
    }

    private fun fire(turn: Turn, lean: Float, at: Long): GestureOutput {
        lastTurn = turn
        lastTurnAt = at
        return GestureOutput(Status.BUILDING, lean, 1f, turn, turn)
    }

    private fun readPose(left: Float, right: Float, face: FaceSignals, config: GestureConfig, caution: Caution): Gesture {
        val ease = POSE_EASE_HARD + (POSE_EASE_SOFT - POSE_EASE_HARD) * config.sensitivity
        fun need(gesture: Gesture, amount: Float): Float {
            val turn = config.turnFor(gesture) ?: return Float.MAX_VALUE
            return amount * ease * caution.of(turn) * if (pose == gesture) KEEP_RATIO else 1f
        }
        val sideways = face.mouthRight - face.mouthLeft - mouth.value
        return when {
            sideways >= need(Gesture.MOUTH_RIGHT, MOUTH) -> Gesture.MOUTH_RIGHT
            -sideways >= need(Gesture.MOUTH_LEFT, MOUTH) -> Gesture.MOUTH_LEFT
            abs(face.yaw) > WINK_FACING_DEG || maxOf(left, right) < WINK_OPEN || minOf(face.leftEyeOpen, face.rightEyeOpen) > WINK_SHUT -> Gesture.NONE
            left - right >= need(Gesture.WINK_RIGHT, WINK) -> Gesture.WINK_RIGHT
            right - left >= need(Gesture.WINK_LEFT, WINK) -> Gesture.WINK_LEFT
            else -> Gesture.NONE
        }
    }

    /** Tracks how long [shown] has been held, riding out a dropped frame or two. */
    private fun holdPose(shown: Gesture, dt: Long, at: Long): Long {
        if (shown == Gesture.NONE) {
            if (faceRestingSince == NEVER) faceRestingSince = at
            if (pose != Gesture.NONE) {
                if (poseLostAt == NEVER) poseLostAt = at
                if (at - poseLostAt > POSE_GAP_MS) {
                    pose = Gesture.NONE
                    poseHeldMs = 0L
                }
            }
            return poseHeldMs
        }
        poseLostAt = NEVER
        if (shown != pose) {
            // It has to start from a face at rest, not come out of another expression.
            val fromRest = faceRestingSince != NEVER && at - faceRestingSince >= POSE_REST_MS
            pose = shown
            poseHeldMs = 0L
            poseSpent = !fromRest
        } else {
            poseHeldMs += dt
        }
        faceRestingSince = NEVER
        return poseHeldMs
    }

    private fun forgetFace() {
        listOf(yawFilter, pitchFilter, rollFilter).forEach { it.reset() }
        listOf(facing, leftEye, rightEye, mouth).forEach { it.reset() }
        flicks.reset()
        blinks.reset()
        yaws.clear()
        pitches.clear()
        seenSince = NEVER
        pose = Gesture.NONE
        poseHeldMs = 0L
        poseLostAt = NEVER
        poseSpent = false
        faceRestingSince = NEVER
    }

    companion object {
        /** From 22° at the least sensitive to 13.5° at the most. */
        private fun flickDegrees(sensitivity: Float) = 22f - 8.5f * sensitivity

        /** From 110° a second at the least sensitive to 70° at the most. */
        private fun flickSpeed(sensitivity: Float) = 110f - 40f * sensitivity

        private const val NEVER = Long.MIN_VALUE / 2
        private const val FACE_GAP_MS = 250L
        private const val LONGEST_FRAME_MS = 120L
        private const val LEARN_MS = 700L
        private const val REPEAT_MS = 900L
        private const val FULL_LEAN_DEG = 24f

        private const val STILL_MS = 300L
        private const val STILL_DEG = 7f
        private const val MIN_OPEN = 0.3f

        private const val POSE_HOLD_MS = 350L
        private const val POSE_GAP_MS = 120L
        private const val POSE_REST_MS = 400L
        private const val KEEP_RATIO = 0.7f
        private const val POSE_EASE_HARD = 1.35f
        private const val POSE_EASE_SOFT = 0.65f
        private const val MOUTH = 0.32f
        private const val WINK = 0.36f
        private const val WINK_OPEN = 0.72f
        private const val WINK_SHUT = 0.5f
        private const val WINK_FACING_DEG = 15f
        private const val LONG_BLINK_SHOWS_MS = 250L
    }
}
