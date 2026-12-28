package com.maestro.app.gesture

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

/**
 * Recognises a head flick: a quick turn to one side and straight back.
 *
 * The shape is what separates it from ordinary movement. A glance at a conductor or a partner goes
 * out and stays there; swaying has no still moment before it and swings past the middle; looking
 * down at the keys moves the head down more than sideways; and people turn their heads in ordinary
 * movement at about a third of the speed they flick them. A player looking elsewhere who checks
 * the page and looks away again makes the same shape, but toward the screen. Everything is measured from where the
 * head was just before it moved, so it doesn't matter how the player sits or where the tablet is.
 *
 * The limits were chosen on head movement measured from video of musicians and people talking.
 */
class FlickDetector {

    /** How far, in degrees, and how fast, in degrees a second, a flick has to be. */
    class Demand(val degrees: Float, val speed: Float)

    /** @property direction 1 right, -1 left, 0 none under way */
    class Reading(val direction: Int, val progress: Float, val settled: Boolean, val fired: Boolean)

    private class Pose(val yaw: Float, val pitch: Float, val roll: Float)
    private class Step(val at: Long, val out: Float)

    private enum class Phase { REST, MOVING, CONFIRMING }

    private val yaws = History(HISTORY_MS)
    private val pitches = History(HISTORY_MS)
    private val rolls = History(HISTORY_MS)

    private var phase = Phase.REST
    private var rest = Pose(0f, 0f, 0f)
    private var direction = 0
    private var startedAt = 0L
    private var backAt = 0L
    private var peak = 0f
    private val path = ArrayList<Step>()
    private var lastYaw = 0f
    private var lastAt = 0L

    fun reset() {
        yaws.clear()
        pitches.clear()
        rolls.clear()
        phase = Phase.REST
        path.clear()
        lastAt = 0L
    }

    /** [demand] gives what a flick in a direction (1 right, -1 left) has to be. */
    fun update(yaw: Float, pitch: Float, roll: Float, at: Long, demand: (Int) -> Demand): Reading {
        yaws.add(yaw, at)
        pitches.add(pitch, at)
        rolls.add(roll, at)
        return when (phase) {
            Phase.REST -> waitForStart(yaw, at, demand)
            Phase.MOVING -> follow(yaw, pitch, roll, at, demand)
            Phase.CONFIRMING -> confirm(yaw, at)
        }
    }

    private fun waitForStart(yaw: Float, at: Long, demand: (Int) -> Demand): Reading {
        val from = at - STILL_FROM_MS
        val to = at - STILL_TO_MS
        val before = Pose(
            yaws.median(from, to) ?: return Reading(0, 0f, settled = false, fired = false),
            pitches.median(from, to) ?: 0f,
            rolls.median(from, to) ?: 0f
        )
        val settled = yaws.covers(from) && yaws.range(from, to) <= STILL_YAW_DEG && pitches.range(from, to) <= STILL_PITCH_DEG
        val lean = yaw - before.yaw
        val side = sign(lean).toInt()
        if (settled && abs(lean) >= START_RATIO * demand(side).degrees) {
            phase = Phase.MOVING
            rest = before
            direction = side
            startedAt = at
            peak = 0f
            path.clear()
            // From the frame before, so that the first leap counts toward the speed.
            if (lastAt != 0L) path.add(Step(lastAt, (lastYaw - before.yaw) * side))
            path.add(Step(at, abs(lean)))
        }
        lastYaw = yaw
        lastAt = at
        return Reading(0, 0f, settled, fired = false)
    }

    private fun follow(yaw: Float, pitch: Float, roll: Float, at: Long, demand: (Int) -> Demand): Reading {
        val out = (yaw - rest.yaw) * direction
        peak = max(peak, out)
        path.add(Step(at, out))
        val needed = demand(direction)

        val tilted = abs(pitch - rest.pitch) > max(PITCH_ALLOWANCE_DEG, PITCH_RATIO * peak) ||
            abs(roll - rest.roll) > max(ROLL_ALLOWANCE_DEG, ROLL_RATIO * peak)
        val lingered = timeNearPeak() > LINGER_MS || at - startedAt > LONGEST_MS || peak > FARTHEST_DEG
        val returned = out <= BACK_RATIO * peak
        when {
            tilted || lingered -> phase = Phase.REST
            returned && lookedAtTheScreen() -> phase = Phase.REST
            returned && peak >= needed.degrees && fastEnough(needed.speed) -> {
                phase = Phase.CONFIRMING
                backAt = at
            }
            // Too small or too slow to be a flick, and already on its way back.
            returned -> phase = Phase.REST
        }
        val underWay = phase != Phase.REST
        return Reading(
            direction = if (underWay) direction else 0,
            progress = if (underWay) (peak / needed.degrees).coerceIn(0f, 1f) else 0f,
            settled = underWay,
            fired = false
        )
    }

    /** The head is nearly back. It has to stop there: swinging on through is swaying, or shaking the head. */
    private fun confirm(yaw: Float, at: Long): Reading {
        val out = (yaw - rest.yaw) * direction
        path.add(Step(at, out))
        val before = path[(path.size - 3).coerceAtLeast(0)]
        val stopped = abs(out - before.out) / ((at - before.at).coerceAtLeast(1) / 1000f) <= STOPPED_SPEED
        val swungThrough = out < -max(OVERSHOOT_DEG, OVERSHOOT_RATIO * peak)
        val leftAgain = out > (BACK_RATIO + 0.2f) * peak
        val fired = !swungThrough && !leftAgain && stopped && at - backAt >= CONFIRM_MS
        if (fired || swungThrough || leftAgain || at - backAt > STOP_WITHIN_MS) phase = Phase.REST
        val alive = fired || phase == Phase.CONFIRMING
        return Reading(if (alive) direction else 0, if (alive) 1f else 0f, settled = alive, fired = fired)
    }

    /** Whether the head started well to one side and moved in toward the camera, not away from it. */
    private fun lookedAtTheScreen() = abs(rest.yaw) > ASIDE_DEG && abs(rest.yaw + direction * peak) < abs(rest.yaw)

    /** Whether both the way out and the way back were quick. */
    private fun fastEnough(speed: Float): Boolean {
        var out = 0f
        var back = 0f
        // Over two frames, so that one jumpy reading doesn't pass for speed.
        for (i in 2 until path.size) {
            val dt = (path[i].at - path[i - 2].at) / 1000f
            if (dt <= 0f) continue
            val v = (path[i].out - path[i - 2].out) / dt
            out = max(out, v)
            back = max(back, -v)
        }
        return out >= speed && back >= speed
    }

    private fun timeNearPeak(): Long {
        val near = path.filter { it.out >= PEAK_RATIO * peak }
        return if (near.isEmpty()) 0L else near.last().at - near.first().at
    }

    private companion object {
        const val HISTORY_MS = 900L

        // The head has to have been still over this window (counted back from now) before a flick.
        const val STILL_FROM_MS = 500L
        const val STILL_TO_MS = 130L
        const val STILL_YAW_DEG = 9f
        const val STILL_PITCH_DEG = 10f

        const val ASIDE_DEG = 14f
        const val START_RATIO = 0.3f
        const val PEAK_RATIO = 0.8f
        const val BACK_RATIO = 0.45f

        const val LINGER_MS = 380L
        const val LONGEST_MS = 750L

        const val FARTHEST_DEG = 55f

        const val PITCH_ALLOWANCE_DEG = 8f
        const val PITCH_RATIO = 0.6f
        const val ROLL_ALLOWANCE_DEG = 10f
        const val ROLL_RATIO = 0.6f

        const val CONFIRM_MS = 60L
        const val STOP_WITHIN_MS = 400L
        const val STOPPED_SPEED = 45f
        const val OVERSHOOT_DEG = 5f
        const val OVERSHOOT_RATIO = 0.35f
    }
}
