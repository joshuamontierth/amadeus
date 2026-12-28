package com.maestro.app.gesture

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripted face movements at 30 frames a second. An accidental page turn is the worst thing this app can do. */
class GestureEngineTest {

    private class Player(val config: GestureConfig = GestureConfig(), val sitting: FaceSignals = FaceSignals(), val frameMs: Long = 33) {
        val engine = GestureEngine()
        val turns = mutableListOf<Turn>()
        var now = 1_000L
        var last = GestureOutput(Status.NO_FACE)
        var caution = Caution()

        fun play(ms: Long, face: (Long) -> FaceSignals?): Player {
            val start = now
            while (now < start + ms) {
                last = engine.onFrame(face(now - start), config, now, caution)
                last.turn?.let(turns::add)
                now += frameMs
            }
            return this
        }

        fun rest(ms: Long = 1500) = play(ms) { sitting }

        /** Out by [degrees], hold, and back. */
        fun swing(degrees: Float, out: Long = 220, hold: Long = 60, back: Long = 240, pitch: Float = 0f, roll: Float = 0f) =
            play(out + hold + back) { t ->
                val part = when {
                    t < out -> ease(t / out.toFloat())
                    t < out + hold -> 1f
                    else -> 1f - ease((t - out - hold) / back.toFloat())
                }
                sitting.copy(yaw = sitting.yaw + degrees * part, pitch = sitting.pitch + pitch * part, roll = sitting.roll + roll * part)
            }

        private fun ease(x: Float) = (1f - cos(PI.toFloat() * x)) / 2f
    }

    private fun assertTurns(player: Player, vararg turns: Turn) = assertEquals(turns.toList(), player.turns)

    // --------------------------------------------------------- head flicks

    @Test fun `a flick to the right turns to the next page once`() = assertTurns(Player().rest().swing(28f).rest(), Turn.NEXT)

    @Test fun `a flick to the left goes back`() = assertTurns(Player().rest().swing(-28f).rest(), Turn.BACK)

    @Test fun `swapping the gestures swaps the turns`() {
        val swapped = GestureConfig(next = Gesture.FLICK_LEFT, back = Gesture.FLICK_RIGHT)
        assertTurns(Player(swapped).rest().swing(28f).rest(), Turn.BACK)
    }

    @Test fun `flicks work however the player sits`() {
        for (sitting in listOf(
            FaceSignals(pitch = -25f), FaceSignals(pitch = 25f), FaceSignals(roll = 35f), FaceSignals(roll = -35f),
            FaceSignals(yaw = 13f), FaceSignals(yaw = -13f), FaceSignals(yaw = -12f, pitch = -20f, roll = 30f)
        )) {
            assertTurns(Player(sitting = sitting).rest().swing(28f).rest().swing(-28f).rest(), Turn.NEXT, Turn.BACK)
        }
    }

    @Test fun `flicks work at half the frame rate, wherever the frames fall`() {
        for (phase in 0L until 66L step 6) assertTurns(Player(frameMs = 66).apply { now += phase }.rest(1500 + phase).swing(28f).rest(), Turn.NEXT)
    }

    @Test fun `a glance to the side that stays there does nothing`() {
        for (degrees in listOf(20f, 30f, 45f)) for (look in listOf(400L, 600L, 1000L, 3000L)) {
            assertTurns(Player().rest().swing(degrees, hold = look).rest())
        }
    }

    @Test fun `a slow turn and back does nothing`() = assertTurns(Player().rest().swing(28f, out = 600, back = 600).rest())

    @Test fun `a small movement does nothing`() = assertTurns(Player().rest().swing(9f).rest())

    @Test fun `swaying does nothing`() {
        assertTurns(Player().rest().play(8000) { t -> FaceSignals(yaw = 25f * sin(2 * PI * t / 1000.0).toFloat()) }.rest())
    }

    @Test fun `shaking the head does nothing`() {
        assertTurns(Player().rest().play(1200) { t -> FaceSignals(yaw = 25f * sin(2 * PI * t / 400.0).toFloat()) }.rest())
    }

    @Test fun `nodding does nothing`() {
        assertTurns(Player().rest().play(6000) { t ->
            val nod = sin(2 * PI * t / 700.0).toFloat()
            FaceSignals(yaw = 6f * nod, pitch = 15f * nod)
        }.rest())
    }

    @Test fun `looking down at the keys and up again does nothing`() = assertTurns(Player().rest().swing(18f, pitch = -28f).rest())

    @Test fun `checking the page while looking elsewhere does nothing`() {
        val turnedAway = FaceSignals(yaw = -35f)
        assertTurns(Player(sitting = turnedAway).rest().swing(30f).rest())
    }

    @Test fun `a head that comes into view turned does nothing`() {
        val player = Player().play(500) { null }.play(400) { FaceSignals(yaw = 30f) }.rest(300)
        assertTurns(player)
    }

    @Test fun `losing the face mid-flick does nothing`() {
        val player = Player().rest().play(150) { t -> FaceSignals(yaw = t / 5f) }.play(500) { null }.rest()
        assertTurns(player)
    }

    @Test fun `one dropped frame doesn't lose a flick`() {
        val player = Player().rest()
        var frame = 0
        player.play(520) { t ->
            val x = if (t < 220) t / 220f else if (t < 280) 1f else 1f - (t - 280) / 240f
            if (frame++ == 5) null else FaceSignals(yaw = 28f * x)
        }.rest()
        assertTurns(player, Turn.NEXT)
    }

    @Test fun `a wrong turn can be taken back at once`() {
        assertTurns(Player().rest().swing(28f).rest(600).swing(-28f).rest(), Turn.NEXT, Turn.BACK)
    }

    @Test fun `caution asks for a bigger flick`() {
        val careful = Player().apply { caution = Caution(next = 1.3f) }.rest().swing(20f, out = 200, back = 200).rest()
        assertTurns(careful)
        assertTurns(Player().rest().swing(20f, out = 200, back = 200).rest(), Turn.NEXT)
    }

    @Test fun `more sensitive accepts smaller flicks`() {
        fun small(sensitivity: Float) = Player(GestureConfig(sensitivity = sensitivity)).rest().swing(16f, out = 180, back = 180).rest()
        assertTurns(small(0f))
        assertTurns(small(1f), Turn.NEXT)
    }

    @Test fun `the reading shows a flick building toward its side`() {
        val player = Player().rest().play(130) { t -> FaceSignals(yaw = -t / 7f) }
        assertEquals(Status.BUILDING, player.last.status)
        assertEquals(Turn.BACK, player.last.building)
        assertTrue(player.last.lean < 0f)
        assertNull(player.last.turn)
    }

    // ------------------------------------------------------ mouth and wink

    private val mouth = GestureConfig(next = Gesture.MOUTH_RIGHT, back = Gesture.MOUTH_LEFT)
    private val wink = GestureConfig(next = Gesture.WINK_RIGHT, back = Gesture.WINK_LEFT)

    @Test fun `holding the mouth to a side turns once`() {
        assertTurns(Player(mouth).rest().play(1500) { FaceSignals(mouthRight = 0.6f) }.rest(), Turn.NEXT)
        assertTurns(Player(mouth).rest().play(600) { FaceSignals(mouthLeft = 0.6f) }.rest(), Turn.BACK)
    }

    @Test fun `a passing mouth movement does nothing`() = assertTurns(Player(mouth).rest().play(200) { FaceSignals(mouthRight = 0.8f) }.rest())

    @Test fun `a mouth that rests to one side does nothing`() {
        assertTurns(Player(mouth, FaceSignals(mouthRight = 0.35f)).rest(20_000))
    }

    @Test fun `a wink turns, though the other eye narrows with it`() {
        val open = FaceSignals(leftEyeOpen = 0.8f, rightEyeOpen = 0.8f)
        assertTurns(Player(wink, open).rest().play(600) { FaceSignals(leftEyeOpen = 0.65f, rightEyeOpen = 0.3f) }.rest(), Turn.NEXT)
    }

    @Test fun `closing both eyes is not a wink`() {
        assertTurns(Player(wink).rest().play(1000) { FaceSignals(leftEyeOpen = 0.3f, rightEyeOpen = 0.25f) }.rest())
    }

    @Test fun `poses don't count while the head moves`() {
        assertTurns(Player(mouth).rest().play(1500) { t -> FaceSignals(yaw = 20f * sin(2 * PI * t / 900.0).toFloat(), mouthRight = 0.6f) })
    }

    // --------------------------------------------------------------- blinks

    private val blinks = GestureConfig(next = Gesture.DOUBLE_BLINK, back = Gesture.LONG_BLINK)
    private fun Player.shut(ms: Long) = play(ms) { FaceSignals(leftEyeOpen = 0.3f, rightEyeOpen = 0.3f) }

    @Test fun `two quick blinks turn`() = assertTurns(Player(blinks).rest().shut(150).rest(180).shut(150).rest(), Turn.NEXT)

    @Test fun `ordinary blinks do nothing`() {
        val player = Player(blinks).rest()
        repeat(8) { player.shut(150).rest(1200) }
        assertTurns(player)
    }

    @Test fun `keeping the eyes shut goes back once`() = assertTurns(Player(blinks).rest().shut(2500).rest(), Turn.BACK)

    @Test fun `eyelids that droop slowly do nothing`() {
        val player = Player(blinks).rest().play(700) { t -> (1f - t / 1000f).let { FaceSignals(leftEyeOpen = it, rightEyeOpen = it) } }
        assertTurns(player.shut(1500).rest())
    }

    @Test fun `double blinks work at half the frame rate`() {
        assertTurns(Player(blinks, frameMs = 66).rest().shut(150).rest(200).shut(150).rest(), Turn.NEXT)
    }
}
