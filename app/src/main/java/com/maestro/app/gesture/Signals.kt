package com.maestro.app.gesture

import kotlin.math.PI
import kotlin.math.abs

/**
 * The 1€ filter (Casiez, Roussel and Vogel, 2012): a low-pass filter whose cutoff rises with
 * speed, so a resting signal is steady and a fast one is barely delayed.
 */
class OneEuroFilter(private val minCutoffHz: Float, private val beta: Float) {
    private var value = 0f
    private var speed = 0f
    private var lastAt = -1L

    fun reset() {
        lastAt = -1L
    }

    fun filter(raw: Float, atMs: Long): Float {
        if (lastAt < 0) {
            value = raw
            speed = 0f
        } else if (atMs > lastAt) {
            val dt = (atMs - lastAt) / 1000f
            speed += alpha(1f, dt) * ((raw - value) / dt - speed)
            value += alpha(minCutoffHz + beta * abs(speed), dt) * (raw - value)
        }
        lastAt = atMs
        return value
    }

    private fun alpha(cutoffHz: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoffHz)
        return 1f / (1f + tau / dt)
    }
}

/** The recent past of one signal. */
class History(private val keepMs: Long) {
    private class Sample(val at: Long, val value: Float)

    private val samples = ArrayDeque<Sample>()

    val spanMs: Long get() = if (samples.isEmpty()) 0L else samples.last().at - samples.first().at

    fun clear() = samples.clear()

    fun add(value: Float, at: Long) {
        samples.addLast(Sample(at, value))
        while (samples.first().at < at - keepMs) samples.removeFirst()
    }

    /** Whether the samples reach back to [from], give or take a frame. */
    fun covers(from: Long) = samples.isNotEmpty() && samples.first().at <= from + FRAME_MS

    fun median(from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE): Float? {
        val window = samples.filter { it.at in from..to }.map { it.value }.sorted()
        return if (window.isEmpty()) null else window[window.size / 2]
    }

    fun range(from: Long, to: Long = Long.MAX_VALUE): Float {
        var lo = Float.MAX_VALUE
        var hi = -Float.MAX_VALUE
        for (s in samples) if (s.at in from..to) {
            if (s.value < lo) lo = s.value
            if (s.value > hi) hi = s.value
        }
        return if (hi < lo) 0f else hi - lo
    }

    private companion object {
        const val FRAME_MS = 70L
    }
}

/**
 * What a signal reads when the player isn't doing anything: the median of the last few seconds.
 * A gesture is over long before it can move the median, and a new way of sitting takes over by itself.
 */
class Baseline(private val fallback: Float) {
    private val history = History(WINDOW_MS)
    private var addedAt = Long.MIN_VALUE / 2

    var value = fallback
        private set

    fun reset() {
        history.clear()
        value = fallback
    }

    fun update(reading: Float, at: Long) {
        if (at - addedAt < EVERY_MS) return
        addedAt = at
        history.add(reading, at)
        value = history.median() ?: fallback
    }

    private companion object {
        const val WINDOW_MS = 8_000L
        const val EVERY_MS = 60L
    }
}
