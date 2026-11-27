package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** PCA flattening, the per-method choice of points, and the template library. */
class GestureAnalysisPointsTest {

    private fun capture(vararg values: Triple<Float, Float, Float>) = GestureCapture(
        mapOf(Channel.ACCELEROMETER to values.mapIndexed { i, (x, y, z) -> Sample(1_000_000_000L + i * 10_000_000L, x, y, z) })
    )

    @Test
    fun flatteningAPlanarShapeKeepsItsDistancesAndCentresIt() {
        // a square ring lying in the tilted plane z = x + 2y, offset from the origin
        val ring = listOf(0.0 to 0.0, 4.0 to 0.0, 4.0 to 3.0, 1.0 to 5.0, -2.0 to 2.0)
        val points3D = ring.map { (u, v) -> Coord3D(u + 10, v - 3, (u + 10) + 2 * (v - 3)) }
        val flat = GestureAnalysis.flattenTo2D(points3D)

        assertEquals(points3D.size, flat.size)
        assertEquals(0.0, flat.sumOf { it.a } / flat.size, 1e-9)
        assertEquals(0.0, flat.sumOf { it.b } / flat.size, 1e-9)
        for (i in points3D.indices) for (j in points3D.indices) {
            val p = points3D[i]; val q = points3D[j]
            val d3 = sqrt((p.x - q.x) * (p.x - q.x) + (p.y - q.y) * (p.y - q.y) + (p.z - q.z) * (p.z - q.z))
            val d2 = hypot(flat[i].a - flat[j].a, flat[i].b - flat[j].b)
            assertEquals("distance $i-$j", d3, d2, 1e-9)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun flatteningNeedsAtLeastThreePoints() {
        GestureAnalysis.flattenTo2D(listOf(Coord3D(0.0, 0.0, 0.0), Coord3D(1.0, 1.0, 1.0)))
    }

    @Test
    fun speedIndependentPointsAreSmoothedButKeepEverySample() {
        val values = List(20) { i -> Triple(if (i == 10) 10f else 0f, 1f, 9.81f) }
        val points = GestureAnalysis.points3D(capture(*values.toTypedArray()), RecognitionMethod.SPEED_INDEPENDENT)
        assertEquals(20, points.size)
        // a one-sample spike is spread over the 5-sample window
        assertEquals(2.0, points[10].x, 1e-9)
        assertEquals(2.0, points[8].x, 1e-9)
        assertEquals(0.0, points[7].x, 1e-9)
        // constant channels are unchanged
        points.forEach { assertEquals(1.0, it.y, 1e-6); assertEquals(9.81, it.z, 1e-5) }
    }

    @Test
    fun classicPointsGoThroughTheLegacyNoiseFilter() {
        // perfectly still: nothing exceeds the filter's noise level, so classic keeps no points
        val still = List(80) { Triple(0.5f, 0.5f, 9.81f) }.toTypedArray()
        assertTrue(GestureAnalysis.points3D(capture(*still), RecognitionMethod.CLASSIC).isEmpty())
        assertEquals(80, GestureAnalysis.points3D(capture(*still), RecognitionMethod.SPEED_INDEPENDENT).size)
    }

    @Test
    fun speedIndependentShapeHasTheResampledPointCountWithEvenSpacing() {
        // a slow start (crowded samples) and fast finish around a circle
        val values = List(90) { i ->
            val a = 2 * Math.PI * (i / 90.0) * (i / 90.0)
            Triple((4 * kotlin.math.cos(a)).toFloat(), (4 * kotlin.math.sin(a)).toFloat(), 9.81f)
        }.toTypedArray()
        val shape = GestureAnalysis.shape2D(
            GestureAnalysis.points3D(capture(*values), RecognitionMethod.SPEED_INDEPENDENT), RecognitionMethod.SPEED_INDEPENDENT,
        )
        assertEquals(GestureAnalysis.RESAMPLED_POINTS, shape.size)
        val gaps = (shape + shape.first()).zipWithNext { p, q -> hypot(q.a - p.a, q.b - p.b) }
        val mean = gaps.average()
        gaps.forEach { assertTrue("gap $it vs mean $mean", abs(it - mean) < mean * 0.01) }
    }

    @Test
    fun libraryUsesOnlyTheActiveMethodsTemplates() {
        val classic = Template(Constants.SHAPE_TYPE.CIRCLE, listOf(listOf(1.0, 0.0, 0.0, 1.0)))
        val builtInSpeed = Template(Constants.SHAPE_TYPE.VEE, listOf(listOf(1.0, 0.0, 0.0, 1.0)))
        val recorded = Template(Constants.SHAPE_TYPE.SIGMOID, listOf(listOf(1.0, 0.0, 0.0, 1.0)))
        val library = TemplateLibrary(
            builtIn = mapOf(RecognitionMethod.CLASSIC to listOf(classic), RecognitionMethod.SPEED_INDEPENDENT to listOf(builtInSpeed)),
            recorded = listOf(recorded),
        )
        assertEquals(listOf(classic), library.forMethod(RecognitionMethod.CLASSIC))
        assertEquals(listOf(builtInSpeed, recorded), library.forMethod(RecognitionMethod.SPEED_INDEPENDENT))
        assertTrue(TemplateLibrary().forMethod(RecognitionMethod.CLASSIC).isEmpty())
    }
}
