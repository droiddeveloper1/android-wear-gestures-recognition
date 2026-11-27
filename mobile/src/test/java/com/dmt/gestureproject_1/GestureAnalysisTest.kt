package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.LegacyGestureFilter
import com.dmt.gestureproject_1.shared.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class GestureAnalysisTest {

    /** A wrist circle as the watch would record it: 100 Hz, 800 ms, gravity on z. */
    private fun circleCapture(): GestureCapture {
        val accel = List(80) { i ->
            val t = i / 100.0
            val phase = 2 * Math.PI * t / 0.75
            Sample(1_000_000_000L + i * 10_000_000L, (8 * cos(phase)).toFloat(), (8 * sin(phase)).toFloat(), 9.81f)
        }
        return GestureCapture(mapOf(Channel.ACCELEROMETER to accel))
    }

    @Test
    fun fullPipelineFromWirePayloadToClassification() {
        val received = GestureCodec.decode(GestureCodec.encode(circleCapture()))
        val points = LegacyGestureFilter.select(received.samples(Channel.ACCELEROMETER))
            .map { Coord3D(it[0].toDouble(), it[1].toDouble(), it[2].toDouble()) }
        assertTrue("points after filter: ${points.size}", points.size >= GestureAnalysis.MIN_POINTS)

        val flat = GestureAnalysis.flattenTo2D(points)
        assertEquals(points.size, flat.size)

        val descriptors = GestureAnalysis.descriptors(flat)
        assertEquals(GestureAnalysis.NUM_DESCRIPTORS, descriptors.size)
        descriptors.forEach { assertEquals(4, it.size); it.forEach { v -> assertTrue(v.isFinite()) } }

        assertNotEquals(Constants.SHAPE_TYPE.UNKNOWN, GestureAnalysis.classify(descriptors))
    }

    @Test
    fun fileFormatMatchesTheOriginalAppSoTemplatesCanBePasted() {
        val text = GestureAnalysis.formatForFile("CIRCLE", listOf(listOf(1.0, 2.0, 3.0, 4.0), listOf(5.5, -6.0, 0.0, 7.25)))
        assertEquals("\nCIRCLE:\n1.0,2.0,3.0,4.0\n5.5,-6.0,0.0,7.25\n", text)
    }
}
