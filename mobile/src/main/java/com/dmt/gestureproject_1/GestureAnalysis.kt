/*
 * Copyright (c) 2014-2015, Oke Uwechue. All Rights Reserved.
 *
 * This file is part of Android Wear Gesture Recognizer.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.LegacyGestureFilter
import kotlin.math.sqrt

/**
 * The recognition pipeline: capture -> 3D points -> 2D shape (PCA) -> Elliptic Fourier descriptors ->
 * nearest template. The maths classes themselves are Java.
 *
 * Two methods (see [RecognitionMethod]) differ only in how the points are chosen:
 *  - CLASSIC: the original watch app's noise filter, points in time order. Matches the 2015 templates.
 *  - SPEED_INDEPENDENT: the full 100 Hz accelerometer stream, lightly smoothed, then resampled to
 *    [RESAMPLED_POINTS] points equally spaced along the path, both before PCA (so slow parts don't
 *    dominate the plane fit) and around the closed 2D outline before the descriptors are computed.
 *    The descriptors then describe the path's shape, not how long was spent on each part of it.
 */
object GestureAnalysis {

    const val NUM_DESCRIPTORS = 8

    /** PCA needs at least this many points to find a 2D basis. */
    const val MIN_POINTS = 3

    /** Points per outline after resampling; well above the 2 x [NUM_DESCRIPTORS] the harmonics need. */
    const val RESAMPLED_POINTS = 64

    /** Centred moving average over this many samples (50 ms at 100 Hz) before resampling, to drop sensor jitter. */
    private const val SMOOTHING_SAMPLES = 5

    /** The 3D points the chosen method analyses (and the 3D plot shows). */
    fun points3D(capture: GestureCapture, method: RecognitionMethod): List<Coord3D> {
        val accelerometer = capture.samples(Channel.ACCELEROMETER)
        return when (method) {
            RecognitionMethod.CLASSIC -> LegacyGestureFilter.select(accelerometer)
                .map { Coord3D(it[0].toDouble(), it[1].toDouble(), it[2].toDouble()) }
            RecognitionMethod.SPEED_INDEPENDENT -> smooth(accelerometer.map { doubleArrayOf(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) })
                .map { Coord3D(it[0], it[1], it[2]) }
        }
    }

    /** The 2D outline the descriptors are computed from. */
    fun shape2D(points: List<Coord3D>, method: RecognitionMethod): List<Coord2D> = when (method) {
        RecognitionMethod.CLASSIC -> flattenTo2D(points)
        RecognitionMethod.SPEED_INDEPENDENT -> {
            val even3D = resample(points.map { doubleArrayOf(it.x, it.y, it.z) }, RESAMPLED_POINTS, closed = false)
                .map { Coord3D(it[0], it[1], it[2]) }
            resample(flattenTo2D(even3D).map { doubleArrayOf(it.a, it.b) }, RESAMPLED_POINTS, closed = true)
                .map { Coord2D(it[0], it[1]) }
        }
    }

    /** Projects the 3D points onto their plane of best fit (the result is centred on the mean). */
    fun flattenTo2D(points: List<Coord3D>): List<Coord2D> {
        require(points.size >= MIN_POINTS) { "PCA needs at least $MIN_POINTS points" }
        val pca = PCA()
        pca.setup(points.size, Coord3D.DIMENSIONALITY)
        points.forEach { pca.addSample(doubleArrayOf(it.x, it.y, it.z)) }
        pca.computeBasis(2)
        return points.map {
            val v = pca.sampleToEigenSpace(doubleArrayOf(it.x, it.y, it.z))
            Coord2D(v[0], v[1])
        }
    }

    /** The first [NUM_DESCRIPTORS] harmonics, each as (ax, ay, bx, by) - the format of the template files. */
    fun descriptors(points: List<Coord2D>): List<List<Double>> {
        val efd = EllipticFourierDesc(points.map { it.a }.toDoubleArray(), points.map { it.b }.toDoubleArray(), NUM_DESCRIPTORS)
        return List(NUM_DESCRIPTORS) { k -> listOf(efd.efd_ax[k], efd.efd_ay[k], efd.efd_bx[k], efd.efd_by[k]) }
    }

    /** Shape of the nearest template, or UNKNOWN if there are no templates or nothing could be compared. */
    fun classify(descriptors: List<List<Double>>, templates: List<Template>): Constants.SHAPE_TYPE {
        val distances = templates.groupBy { it.shape }.flatMap { (shape, ofShape) ->
            EllipticFourierDistanceMeasure(descriptors, shape, ofShape.map { it.descriptors }).computeDistanceMetric()
        }
        return EllipticFourierDistanceMeasure.findBestMatch(distances)
    }

    /**
     * [count] points equally spaced along the polyline through [points] (any dimension). With [closed], the
     * path includes the segment from the last point back to the first, and the points are spread evenly around
     * the whole loop - the closed contour the Fourier descriptors assume. Returns the input unchanged if the
     * path has no length.
     */
    fun resample(points: List<DoubleArray>, count: Int, closed: Boolean): List<DoubleArray> {
        if (points.size < 2 || count < 2) return points
        val path = if (closed) points + listOf(points.first()) else points
        val segment = DoubleArray(path.size - 1) { i -> distance(path[i], path[i + 1]) }
        val total = segment.sum()
        if (total <= 0.0 || total.isNaN()) return points

        // closed: count points over [0, total) (the end is the start again); open: both ends included
        val spacing = if (closed) total / count else total / (count - 1)
        val result = ArrayList<DoubleArray>(count)
        var seg = 0
        var segStart = 0.0
        for (j in 0 until count) {
            val target = if (!closed && j == count - 1) total else j * spacing
            while (seg < segment.lastIndex && segStart + segment[seg] < target) {
                segStart += segment[seg]; seg++
            }
            val t = if (segment[seg] > 0.0) ((target - segStart) / segment[seg]).coerceIn(0.0, 1.0) else 0.0
            val a = path[seg]; val b = path[seg + 1]
            result += DoubleArray(a.size) { d -> a[d] + t * (b[d] - a[d]) }
        }
        return result
    }

    private fun smooth(points: List<DoubleArray>): List<DoubleArray> {
        if (points.size < SMOOTHING_SAMPLES) return points
        val half = SMOOTHING_SAMPLES / 2
        return points.indices.map { i ->
            val from = maxOf(0, i - half); val to = minOf(points.lastIndex, i + half)
            DoubleArray(points[i].size) { d -> (from..to).sumOf { points[it][d] } / (to - from + 1) }
        }
    }

    private fun distance(a: DoubleArray, b: DoubleArray): Double {
        var sum = 0.0
        for (d in a.indices) { val diff = b[d] - a[d]; sum += diff * diff }
        return sqrt(sum)
    }
}
