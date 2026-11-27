package com.dmt.gestureproject_1.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class LegacyGestureFilterTest {

    /** 100 Hz stream over [ms] milliseconds; [x] gives the x reading at time t (seconds). */
    private fun stream(ms: Int, x: (Double) -> Double) =
        List(ms / 10) { i -> val t = i / 100.0; Sample(5_000_000_000L + i * 10_000_000L, x(t).toFloat(), 0f, 9.81f) }

    @Test
    fun stillWatchSelectsNothing() {
        assertTrue(LegacyGestureFilter.select(stream(800) { 0.0 }).isEmpty())
    }

    @Test
    fun emptyInputSelectsNothing() {
        assertTrue(LegacyGestureFilter.select(emptyList()).isEmpty())
    }

    @Test
    fun movingWatchSelectsRawReadingsWithinTheWindow() {
        // strong 2 Hz oscillation: about 6 m/s^2 change per 30 ms step, far above the 0.32 noise level
        val selected = LegacyGestureFilter.select(stream(800) { 20 * sin(2 * Math.PI * 2 * it) })

        // the old 750 ms window had 33 timer ticks (0, 23, ..., 736 ms); the first tick has no movement yet
        assertTrue("selected ${selected.size}", selected.size in 25..33)
        // readings are passed through raw (gravity included), not as deltas
        selected.forEach { assertEquals(9.81f, it[2], 1e-6f) }
    }
}
