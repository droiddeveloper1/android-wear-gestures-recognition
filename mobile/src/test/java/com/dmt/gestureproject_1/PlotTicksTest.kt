package com.dmt.gestureproject_1

import org.junit.Assert.assertEquals
import org.junit.Test

class PlotTicksTest {
    @Test
    fun stepsAreRound() {
        assertEquals(1.0, niceStep(1.2), 1e-12)
        assertEquals(2.0, niceStep(2.7), 1e-12)
        assertEquals(5.0, niceStep(4.0), 1e-12)
        assertEquals(10.0, niceStep(8.0), 1e-12)
        assertEquals(0.05, niceStep(0.06), 1e-12)
    }

    @Test
    fun ticksAreMultiplesOfStepInRange() {
        assertEquals(listOf(-2.0, 0.0, 2.0, 4.0), ticks(-3.1, 4.0, 2.0))
    }

    @Test
    fun labelsUseEnoughDecimals() {
        assertEquals("10", formatTick(10.0, 5.0))
        assertEquals("0.5", formatTick(0.5, 0.5))
        assertEquals("0.05", formatTick(0.05, 0.05))
        assertEquals("0.0", formatTick(-1e-12, 0.1))
    }
}
