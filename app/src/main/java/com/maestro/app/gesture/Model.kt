package com.maestro.app.gesture

/** A movement the reader can assign to a page turn. Left and right are the player's own. */
enum class Gesture {
    NONE, FLICK_RIGHT, FLICK_LEFT, MOUTH_RIGHT, MOUTH_LEFT, WINK_RIGHT, WINK_LEFT, DOUBLE_BLINK, LONG_BLINK
}

enum class Turn { NEXT, BACK }

/**
 * What one camera frame says about the player's face. Angles are in degrees, positive toward the
 * player's right (yaw), up (pitch) and right shoulder (roll). The rest are 0..1.
 */
data class FaceSignals(
    val yaw: Float = 0f,
    val pitch: Float = 0f,
    val roll: Float = 0f,
    val leftEyeOpen: Float = 1f,
    val rightEyeOpen: Float = 1f,
    val mouthLeft: Float = 0f,
    val mouthRight: Float = 0f
)

/** @property sensitivity 0 (only large, crisp movements) to 1 (small ones count) */
data class GestureConfig(
    val next: Gesture = Gesture.FLICK_RIGHT,
    val back: Gesture = Gesture.FLICK_LEFT,
    val sensitivity: Float = 0.5f
) {
    /** The turn [gesture] stands for, or null when it is unassigned or assigned to both. */
    fun turnFor(gesture: Gesture): Turn? = when {
        gesture == Gesture.NONE || next == back -> null
        gesture == next -> Turn.NEXT
        gesture == back -> Turn.BACK
        else -> null
    }

    fun uses(vararg gestures: Gesture) = gestures.any { turnFor(it) != null }
}

/** How much more movement than usual each turn needs right now (1 = the usual amount). */
data class Caution(val next: Float = 1f, val back: Float = 1f) {
    fun of(turn: Turn) = if (turn == Turn.NEXT) next else back
}

enum class Status {
    /** No face, or one that can't be read. */
    NO_FACE,
    /** The player has moved a lot just now; gestures wait for the head to settle. */
    SETTLING,
    READY,
    /** Part of the way through a gesture. */
    BUILDING
}

/**
 * @property lean where the head points relative to where it was resting, -1 (left) to 1 (right)
 * @property progress how much of the current gesture is done, 0..1
 * @property building the turn that gesture leads to
 */
data class GestureOutput(
    val status: Status,
    val lean: Float = 0f,
    val progress: Float = 0f,
    val building: Turn? = null,
    val turn: Turn? = null
)
