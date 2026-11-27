package com.dmt.gestureproject_1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** The distance measure's invariances (Kuhl-Giardina normalisation) and the nearest-match decision. */
class EllipticFourierDistanceMeasureTest {

    /** A lopsided closed outline (no symmetry, so every invariance is really exercised), 72 points. */
    private val blob: List<Coord2D> = List(72) { i ->
        val t = 2 * Math.PI * i / 72
        val r = 5 + 1.5 * cos(2 * t) + 0.8 * sin(3 * t)
        Coord2D(r * cos(t) * 1.4, r * sin(t))
    }

    private fun transform(points: List<Coord2D>, f: (Double, Double) -> Pair<Double, Double>) =
        points.map { f(it.a, it.b).let { (x, y) -> Coord2D(x, y) } }

    private fun distance(unknown: List<Coord2D>, reference: List<Coord2D>): Double =
        EllipticFourierDistanceMeasure(
            GestureAnalysis.descriptors(unknown), Constants.SHAPE_TYPE.CIRCLE, listOf(GestureAnalysis.descriptors(reference)),
        ).computeDistanceMetric().single().distance

    @Test
    fun identicalShapesHaveZeroDistance() {
        assertEquals(0.0, distance(blob, blob), 1e-9)
    }

    @Test
    fun translationDoesNotMatter() {
        assertEquals(0.0, distance(transform(blob) { x, y -> x + 40 to y - 12 }, blob), 1e-6)
    }

    @Test
    fun rotationDoesNotMatter() {
        val a = Math.toRadians(37.0)
        assertEquals(0.0, distance(transform(blob) { x, y -> x * cos(a) - y * sin(a) to x * sin(a) + y * cos(a) }, blob), 1e-6)
    }

    @Test
    fun scaleDoesNotMatter() {
        assertEquals(0.0, distance(transform(blob) { x, y -> 3.5 * x to 3.5 * y }, blob), 1e-6)
    }

    @Test
    fun mirroringDoesNotMatter() {
        assertEquals(0.0, distance(transform(blob) { x, y -> x to -y }, blob), 1e-6)
    }

    @Test
    fun startingPointDoesNotMatter() {
        // start the trace 20 points (100 degrees) later
        val shifted = blob.drop(20) + blob.take(20)
        assertEquals(0.0, distance(shifted, blob), 1e-6)
    }

    @Test
    fun differentShapesAreFurtherApartThanTransformedCopies() {
        val circle = TestShapes.circle(72)
        val transformedBlob = transform(blob) { x, y -> 2 * y + 5 to 2 * x }
        assertTrue(distance(circle, blob) > 100 * distance(transformedBlob, blob) + 0.1)
    }

    @Test
    fun oneDistancePerUsableTemplateAndDegenerateTemplatesAreSkipped() {
        val good = GestureAnalysis.descriptors(blob)
        val degenerate = List(GestureAnalysis.NUM_DESCRIPTORS) { listOf(0.0, 0.0, 0.0, 0.0) }
        val distances = EllipticFourierDistanceMeasure(good, Constants.SHAPE_TYPE.VEE, listOf(good, degenerate, good))
            .computeDistanceMetric()
        assertEquals(2, distances.size)
        distances.forEach { assertEquals(Constants.SHAPE_TYPE.VEE, it.shape) }
    }

    @Test
    fun degenerateUnknownShapeGivesNoDistances() {
        val still = List(10) { Coord2D(1.0, 1.0) }
        val distances = EllipticFourierDistanceMeasure(
            GestureAnalysis.descriptors(still), Constants.SHAPE_TYPE.LINE, listOf(GestureAnalysis.descriptors(blob)),
        ).computeDistanceMetric()
        assertTrue(distances.isEmpty())
    }

    @Test
    fun bestMatchIsTheSmallestDistanceAndNaNSortsLast() {
        val measure = EllipticFourierDistanceMeasure(emptyList(), Constants.SHAPE_TYPE.CIRCLE, emptyList())
        val distances = listOf(
            measure.Distance(Constants.SHAPE_TYPE.CIRCLE, Double.NaN),
            measure.Distance(Constants.SHAPE_TYPE.VEE, 2.0),
            measure.Distance(Constants.SHAPE_TYPE.SIGMOID, 0.5),
            measure.Distance(Constants.SHAPE_TYPE.LINE, 7.0),
        )
        assertEquals(Constants.SHAPE_TYPE.SIGMOID, EllipticFourierDistanceMeasure.findBestMatch(distances))
        // the caller's list is left in its original order
        assertEquals(Constants.SHAPE_TYPE.CIRCLE, distances.first().shape)
    }

    @Test
    fun noDistancesMeansUnknown() {
        assertEquals(Constants.SHAPE_TYPE.UNKNOWN, EllipticFourierDistanceMeasure.findBestMatch(emptyList()))
        assertEquals(Constants.SHAPE_TYPE.UNKNOWN, EllipticFourierDistanceMeasure.findBestMatch(null))
    }
}
