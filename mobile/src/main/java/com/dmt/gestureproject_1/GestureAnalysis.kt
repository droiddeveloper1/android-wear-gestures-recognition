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

import android.util.Log

/**
 * The recognition pipeline, moved out of the old Activity: PCA to 2D, Elliptic Fourier descriptors,
 * and nearest-template classification. The maths classes themselves are unchanged Java.
 */
object GestureAnalysis {

    const val NUM_DESCRIPTORS = 8

    /** PCA needs at least this many points to find a 2D basis. */
    const val MIN_POINTS = 3

    private val CANDIDATE_SHAPES = listOf(
        Constants.SHAPE_TYPE.CIRCLE,
        Constants.SHAPE_TYPE.SQUARE,
        Constants.SHAPE_TYPE.TRIANGLE,
        Constants.SHAPE_TYPE.VEE,
        Constants.SHAPE_TYPE.LINE,
    )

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

    /** The first [NUM_DESCRIPTORS] harmonics, each as (ax, ay, bx, by) - the format stored in Constants.java. */
    fun descriptors(points: List<Coord2D>): List<List<Double>> {
        val efd = EllipticFourierDesc(points.map { it.a }.toDoubleArray(), points.map { it.b }.toDoubleArray(), NUM_DESCRIPTORS)
        return List(NUM_DESCRIPTORS) { k -> listOf(efd.efd_ax[k], efd.efd_ay[k], efd.efd_bx[k], efd.efd_by[k]) }
    }

    /** Best-matching template shape, or UNKNOWN if nothing could be compared. */
    fun classify(descriptors: List<List<Double>>): Constants.SHAPE_TYPE {
        val distances = CANDIDATE_SHAPES.flatMap { shape ->
            try {
                EllipticFourierDistanceMeasure(descriptors, shape).computeDistanceMetric()
            } catch (e: Exception) {
                Log.e("GestureAnalysis", "Distance computation failed for $shape", e)
                emptyList()
            }
        }
        return EllipticFourierDistanceMeasure.findBestMatch(distances)
    }

    /** Text block appended to the descriptor file; can be pasted into Constants.java as a new template. */
    fun formatForFile(label: String, descriptors: List<List<Double>>): String =
        "\n$label:\n" + descriptors.joinToString(separator = "") { it.joinToString(separator = ",", postfix = "\n") }
}
