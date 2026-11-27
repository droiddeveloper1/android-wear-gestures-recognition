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

package com.dmt.gestureproject_1.shared

import kotlin.math.abs

/**
 * Reproduces, from a timestamped accelerometer stream, the samples the original (2015) watch app sent to the
 * phone, so captures stay comparable with the templates in Constants.java, which were recorded that way.
 *
 * The original app:
 *  - processed an accelerometer reading only if more than 25 ms had passed since the last processed one;
 *  - for each processed reading kept the change from the previous one in a 4-deep history, and derived a
 *    smoothed "delta" from it (the latest change if it jumped by more than the noise level, otherwise a
 *    weighted mean of the last four changes);
 *  - every 23 ms during the 750 ms window (a CountDownTimer, first tick at time 0) appended the latest RAW
 *    reading, gravity included, if any axis' delta exceeded the noise level.
 *
 * Because of the last step the selected samples are not evenly spaced in time (see EllipticFourierDesc).
 */
object LegacyGestureFilter {
    const val NOISE_LEVEL = 0.32f
    private const val UPDATE_INTERVAL_NS = 25_000_000L
    private const val TICK_INTERVAL_NS = 23_000_000L    // old code: 750 ms / (30 data points + 2), integer ms

    /**
     * @param windowMs length of the tick window; null (the default) uses the span of the samples, so a
     *                 750 ms button capture behaves like the original app and an auto-detected gesture of any
     *                 length is covered without ticking past its last reading
     * @return the selected raw accelerometer readings as {x, y, z}, in time order
     */
    fun select(accelerometer: List<Sample>, windowMs: Long? = null): List<FloatArray> {
        if (accelerometer.isEmpty()) return emptyList()
        val samples = accelerometer.sortedBy { it.timestampNs }
        val startNs = samples.first().timestampNs
        val windowNs = windowMs?.let { it * 1_000_000L } ?: (samples.last().timestampNs - startNs + 1)

        val state = State()
        val selected = ArrayList<FloatArray>()
        var next = 0
        var tickNs = 0L
        while (tickNs < windowNs) {
            // apply every reading that arrived up to this tick
            while (next < samples.size && samples[next].timestampNs - startNs <= tickNs) {
                state.offer(samples[next])
                next++
            }
            if (state.hasPrevious && state.isMoving()) selected.add(state.previous.copyOf())
            tickNs += TICK_INTERVAL_NS
        }
        return selected
    }

    private class State {
        val previous = FloatArray(3)
        var hasPrevious = false
        private var lastProcessedNs = 0L
        private val history = Array(3) { FloatArray(4) }   // per axis, newest first
        private val delta = FloatArray(3)

        fun offer(sample: Sample) {
            val values = floatArrayOf(sample.x, sample.y, sample.z)
            if (!hasPrevious) {
                // the old app's sensor ran continuously, so its first reading already had a valid predecessor;
                // here the first reading only initialises the state
                values.copyInto(previous)
                lastProcessedNs = sample.timestampNs
                hasPrevious = true
                return
            }
            if (sample.timestampNs - lastProcessedNs <= UPDATE_INTERVAL_NS) return
            lastProcessedNs = sample.timestampNs

            for (axis in 0 until 3) {
                val h = history[axis]
                h[3] = h[2]; h[2] = h[1]; h[1] = h[0]
                h[0] = values[axis] - previous[axis]
                delta[axis] = if (abs(h[0] - h[1]) > NOISE_LEVEL) h[0]
                              else 0.5f * h[0] + 0.3f * h[1] + 0.1f * h[2] + 0.1f * h[3]
            }
            values.copyInto(previous)
        }

        fun isMoving() = delta.any { abs(it) > NOISE_LEVEL }
    }
}
