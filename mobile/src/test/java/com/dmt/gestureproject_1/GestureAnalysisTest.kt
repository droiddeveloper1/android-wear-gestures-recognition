package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** The built-in template file, read from the source tree (unit tests run in the module directory). */
fun builtInTemplates(): TemplateFile = TemplateFormat.parse(File("src/main/assets/templates/classic.txt").readText())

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
    fun builtInTemplatesAreTheOriginal47() {
        val file = builtInTemplates()
        assertEquals(RecognitionMethod.CLASSIC, file.method)
        val counts = file.templates.groupingBy { it.shape }.eachCount()
        assertEquals(
            mapOf(Constants.SHAPE_TYPE.CIRCLE to 9, Constants.SHAPE_TYPE.SQUARE to 10, Constants.SHAPE_TYPE.TRIANGLE to 10,
                Constants.SHAPE_TYPE.VEE to 10, Constants.SHAPE_TYPE.LINE to 8),
            counts,
        )
        file.templates.forEach { t -> assertEquals(GestureAnalysis.NUM_DESCRIPTORS, t.descriptors.size) }
        // spot-check the first value against the old Constants.java
        assertEquals(8.72514835103026, file.templates.first().descriptors[1][0], 0.0)
    }

    @Test
    fun classicPipelineFromWirePayloadToClassification() {
        val received = GestureCodec.decode(GestureCodec.encode(circleCapture()))
        val points = GestureAnalysis.points3D(received, RecognitionMethod.CLASSIC)
        assertTrue("points after filter: ${points.size}", points.size >= GestureAnalysis.MIN_POINTS)

        val flat = GestureAnalysis.shape2D(points, RecognitionMethod.CLASSIC)
        assertEquals(points.size, flat.size)

        val descriptors = GestureAnalysis.descriptors(flat)
        assertEquals(GestureAnalysis.NUM_DESCRIPTORS, descriptors.size)
        descriptors.forEach { assertEquals(4, it.size); it.forEach { v -> assertTrue(v.isFinite()) } }

        assertNotEquals(Constants.SHAPE_TYPE.UNKNOWN, GestureAnalysis.classify(descriptors, builtInTemplates().templates))
    }

    @Test
    fun speedIndependentPipelineUsesAllSamplesAndResamples() {
        val points = GestureAnalysis.points3D(circleCapture(), RecognitionMethod.SPEED_INDEPENDENT)
        assertEquals(80, points.size)
        val flat = GestureAnalysis.shape2D(points, RecognitionMethod.SPEED_INDEPENDENT)
        assertEquals(GestureAnalysis.RESAMPLED_POINTS, flat.size)
        GestureAnalysis.descriptors(flat).flatten().forEach { assertTrue(it.isFinite()) }
    }

    @Test
    fun noTemplatesMeansUnknown() {
        val d = GestureAnalysis.descriptors(TestShapes.circle(40))
        assertEquals(Constants.SHAPE_TYPE.UNKNOWN, GestureAnalysis.classify(d, emptyList()))
    }
}
