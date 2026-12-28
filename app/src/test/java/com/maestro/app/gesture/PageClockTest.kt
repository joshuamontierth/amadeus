package com.maestro.app.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageClockTest {

    @Test fun `asks for more just after a turn and settles down`() {
        val clock = PageClock()
        clock.arrive(0, null, 0)
        clock.arrive(1, Turn.NEXT, 30_000)
        assertTrue(clock.caution(31_000).next > 1f)
        assertEquals(1f, clock.caution(40_000).next)
    }

    @Test fun `going straight back after a turn is made easy`() {
        val clock = PageClock()
        clock.arrive(0, null, 0)
        clock.arrive(1, Turn.NEXT, 30_000)
        assertTrue(clock.caution(32_000).back < 1f)
        assertTrue(clock.caution(50_000).back > 1f)
    }

    @Test fun `learns a page once the turn has stood`() {
        val clock = PageClock()
        clock.arrive(0, null, 0)
        clock.arrive(1, Turn.NEXT, 40_000)
        assertTrue(clock.usualMs.isEmpty())
        clock.arrive(2, Turn.NEXT, 70_000)
        assertEquals(mapOf(0 to 40_000L), clock.usualMs)
    }

    @Test fun `a turn taken back teaches nothing and the page's time goes on`() {
        val clock = PageClock(mapOf(0 to 60_000L))
        clock.arrive(0, null, 0)
        clock.arrive(1, Turn.NEXT, 20_000)
        clock.arrive(0, Turn.BACK, 22_000)
        assertEquals(mapOf(0 to 60_000L), clock.usualMs)
        // 20 s before the wrong turn and 38 s since: near the usual minute.
        assertTrue(clock.caution(60_000).next < 1f)
    }

    @Test fun `expects the turn near the usual time`() {
        val clock = PageClock(mapOf(0 to 60_000L))
        clock.arrive(0, null, 0)
        assertTrue(clock.caution(15_000).next > 1.2f)
        assertTrue(clock.caution(58_000).next < 1f)
        assertEquals(1f, clock.caution(200_000).next)
    }
}
