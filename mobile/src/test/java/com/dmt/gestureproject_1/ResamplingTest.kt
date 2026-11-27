package com.dmt.gestureproject_1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ResamplingTest {

    private fun dist(a: DoubleArray, b: DoubleArray) = hypot(a[0] - b[0], a[1] - b[1])

    @Test
    fun openPathPointsAreEquallySpacedAndKeepBothEnds() {
        val path = listOf(doubleArrayOf(0.0, 0.0), doubleArrayOf(1.0, 0.0), doubleArrayOf(1.0, 3.0))   // length 4
        val r = GestureAnalysis.resample(path, 5, closed = false)
        assertEquals(5, r.size)
        r.zipWithNext().forEach { (a, b) -> assertEquals(1.0, dist(a, b), 1e-9) }
        assertEquals(0.0, dist(r.first(), path.first()), 1e-9)
        assertEquals(0.0, dist(r.last(), path.last()), 1e-9)
    }

    @Test
    fun closedPathSpacingIncludesTheClosingSegment() {
        val square = listOf(doubleArrayOf(0.0, 0.0), doubleArrayOf(2.0, 0.0), doubleArrayOf(2.0, 2.0), doubleArrayOf(0.0, 2.0))
        val r = GestureAnalysis.resample(square, 8, closed = true)   // perimeter 8 -> spacing 1
        assertEquals(8, r.size)
        (r + listOf(r.first())).zipWithNext().forEach { (a, b) -> assertEquals(1.0, dist(a, b), 1e-9) }
    }

    @Test
    fun zeroLengthPathIsReturnedUnchanged() {
        val still = List(4) { doubleArrayOf(1.0, 1.0) }
        assertEquals(4, GestureAnalysis.resample(still, 10, closed = true).size)
    }

    private fun resampled(points: List<Coord2D>) =
        GestureAnalysis.resample(points.map { doubleArrayOf(it.a, it.b) }, GestureAnalysis.RESAMPLED_POINTS, closed = true)
            .map { Coord2D(it[0], it[1]) }

    private fun distance(a: List<Coord2D>, b: List<Coord2D>, shape: Constants.SHAPE_TYPE) =
        EllipticFourierDistanceMeasure(GestureAnalysis.descriptors(a), shape, listOf(GestureAnalysis.descriptors(b)))
            .computeDistanceMetric().single().distance

    /** The same outline drawn at even and at uneven speed: resampling makes their descriptors (nearly) agree. */
    @Test
    fun unevenDrawingSpeedBarelyChangesResampledDescriptors() {
        val even = TestShapes.all(speedSkew = 0.0).toMap()
        val uneven = TestShapes.all(speedSkew = 1.5).toMap()
        for (name in even.keys) {
            val shape = Constants.SHAPE_TYPE.valueOf(name.uppercase())
            val raw = distance(uneven.getValue(name), even.getValue(name), shape)
            val fixed = distance(resampled(uneven.getValue(name)), resampled(even.getValue(name)), shape)
            assertTrue("$name: resampled $fixed vs raw $raw", fixed < raw / 4)
        }
    }

    /** Templates recorded at even speed still recognise every shape drawn at uneven speed. */
    @Test
    fun templatesRecogniseShapesDrawnAtADifferentSpeed() {
        val templates = TestShapes.all(speedSkew = 0.0).map { (name, pts) ->
            Template(Constants.SHAPE_TYPE.valueOf(name.uppercase()), GestureAnalysis.descriptors(resampled(pts)))
        }
        for ((name, pts) in TestShapes.all(speedSkew = 1.5)) {
            assertEquals(name, Constants.SHAPE_TYPE.valueOf(name.uppercase()),
                GestureAnalysis.classify(GestureAnalysis.descriptors(resampled(pts)), templates))
        }
    }
}
