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
import com.dmt.gestureproject_1.shared.Sample
import kotlin.math.sqrt

/**
 * Finds gestures in a continuous sensor stream, so the user no longer has to tap a button while moving.
 *
 * Motion energy is the magnitude of the [energyChannel] (normally the gyroscope, in rad/s), smoothed with a
 * short moving average. The detector is a small state machine:
 *
 *  - [State.WAITING_FOR_FLICK] (only with [requireFlickToArm]): waits for a short, sharp wrist flick.
 *  - [State.SETTLING]: waits until the wrist has been still for [Config.settleMs] (the pause before a gesture).
 *  - [State.READY]: a gesture starts when energy rises above [Thresholds.start].
 *  - [State.RECORDING]: the gesture ends once energy stays below [Thresholds.stop] for [Config.endQuietMs]
 *    (the pause after). Start and stop thresholds differ (hysteresis) so the capture doesn't flicker.
 *
 * All channels are kept in a rolling buffer, so a capture also includes [Config.preRollMs] from before the
 * start was detected. Captures shorter than [Config.minGestureMs] or longer than [Config.maxGestureMs] are
 * discarded.
 *
 * Pure Kotlin with no Android dependencies, so it is unit-tested with synthetic streams.
 */
class MotionGestureDetector(
    val energyChannel: Channel,
    val requireFlickToArm: Boolean,
    private val config: Config = Config(),
) {
    /** Energy levels, in the units of [energyChannel]. */
    data class Thresholds(val start: Float, val stop: Float, val flick: Float)

    data class Config(
        val settleMs: Long = 400,
        val preRollMs: Long = 150,
        val endQuietMs: Long = 250,
        val minGestureMs: Long = 250,
        val maxGestureMs: Long = 3_000,
        /** A flick must rise above the flick threshold and drop back below it within this time. */
        val flickMaxMs: Long = 300,
        val smoothingWindowMs: Long = 50,
        /**
         * When set, a capture is this long, taken from [windowStartOffsetMs] after the detected start, instead
         * of spanning the whole gesture. This matches the fixed button-mode window the templates were recorded
         * with, and leaves out the push-off and the stop. The end pause then only ends recording early for a
         * movement shorter than [minGestureMs] (discarded).
         */
        val fixedWindowMs: Long? = null,
        val windowStartOffsetMs: Long = 100,
    )

    enum class State { WAITING_FOR_FLICK, SETTLING, READY, RECORDING }

    sealed interface Event {
        /** The wrist flick was recognised; the detector now waits for stillness. */
        data object Armed : Event
        /** A gesture began. */
        data object Started : Event
        /** A gesture ended; [capture] holds every channel from pre-roll to the start of the final pause. */
        data class Completed(val capture: GestureCapture, val durationMs: Long) : Event
        data class Discarded(val reason: Reason) : Event
    }

    enum class Reason { TOO_SHORT, TOO_LONG }

    var state: State = initialState()
        private set

    private val thresholds = thresholdsFor(energyChannel)
    private val buffers = Channel.entries.associateWith { ArrayDeque<Sample>() }
    private val energyWindow = ArrayDeque<Pair<Long, Float>>()   // (timestamp, raw magnitude)
    private var energySum = 0f

    private var stillSinceNs: Long? = null      // start of the current below-stop-threshold stretch
    private var flickPeakNs: Long? = null       // when a possible flick first crossed the flick threshold
    private var wasAboveFlick = false
    private var gestureStartNs = 0L

    /** Feeds one sample (any channel, in time order per channel) and returns what happened, if anything. */
    fun onSample(channel: Channel, sample: Sample): Event? {
        buffers.getValue(channel).addLast(sample)
        if (state != State.RECORDING) trimBuffers(sample.timestampNs - ms(config.preRollMs))
        if (channel != energyChannel) return null

        val t = sample.timestampNs
        val raw = sqrt(sample.x * sample.x + sample.y * sample.y + sample.z * sample.z)
        val energy = smooth(t, raw)
        val still = energy < thresholds.stop
        if (still) { if (stillSinceNs == null) stillSinceNs = t } else stillSinceNs = null
        val stillForNs = stillSinceNs?.let { t - it } ?: 0L

        return when (state) {
            State.WAITING_FOR_FLICK -> {
                // the raw value is used: a flick is too brief to survive smoothing. Only a rising edge starts a
                // flick, so a sustained fast rotation can't keep restarting the timer and pass as one.
                // A flick is a brief spike: it arms as soon as the rate drops back below the flick threshold.
                // The return swing and wobble that follow are left to SETTLING, which waits for stillness.
                val aboveFlick = raw > thresholds.flick
                val risingEdge = aboveFlick && !wasAboveFlick
                wasAboveFlick = aboveFlick
                if (risingEdge) flickPeakNs = t
                val peak = flickPeakNs
                when {
                    peak == null -> null
                    t - peak > ms(config.flickMaxMs) -> { flickPeakNs = null; null }   // too long: a big rotation, not a flick
                    !aboveFlick -> { flickPeakNs = null; state = State.SETTLING; Event.Armed }
                    else -> null
                }
            }

            State.SETTLING -> {
                if (still && stillForNs >= ms(config.settleMs)) state = State.READY
                null
            }

            State.READY -> {
                if (energy > thresholds.start) {
                    state = State.RECORDING
                    gestureStartNs = t
                    Event.Started
                } else null
            }

            State.RECORDING -> {
                val elapsedNs = t - gestureStartNs
                val window = config.fixedWindowMs
                if (window != null) {
                    val fromNs = gestureStartNs + ms(config.windowStartOffsetMs)
                    val toNs = fromNs + ms(window)
                    return when {
                        still && stillForNs >= ms(config.endQuietMs) &&
                            (stillSinceNs!! - gestureStartNs) < ms(config.minGestureMs) ->
                            finish(Event.Discarded(Reason.TOO_SHORT))
                        // a little past the end, so the other sensors' samples up to toNs have arrived too
                        t >= toNs + ms(CHANNEL_SKEW_MS) ->
                            finish(Event.Completed(captureBetween(fromNs, toNs), window))
                        else -> null
                    }
                }
                when {
                    elapsedNs > ms(config.maxGestureMs) -> finish(Event.Discarded(Reason.TOO_LONG))
                    still && stillForNs >= ms(config.endQuietMs) -> {
                        val endNs = stillSinceNs!!
                        val durationMs = (endNs - gestureStartNs) / 1_000_000L
                        if (durationMs < config.minGestureMs) finish(Event.Discarded(Reason.TOO_SHORT))
                        else finish(Event.Completed(captureBetween(gestureStartNs - ms(config.preRollMs), endNs), durationMs))
                    }
                    else -> null
                }
            }
        }
    }

    /** Returns to the initial state and forgets all buffered samples. */
    fun reset() {
        state = initialState()
        buffers.values.forEach { it.clear() }
        energyWindow.clear(); energySum = 0f
        stillSinceNs = null; flickPeakNs = null; wasAboveFlick = false
    }

    private fun finish(event: Event): Event {
        // after a gesture, require a fresh pause (or flick) before the next one
        state = if (requireFlickToArm) State.WAITING_FOR_FLICK else State.SETTLING
        trimBuffers(Long.MAX_VALUE)
        return event
    }

    private fun captureBetween(fromNs: Long, toNs: Long) =
        GestureCapture(buffers.mapValues { (_, samples) -> samples.filter { it.timestampNs in fromNs..toNs } }
            .filterValues { it.isNotEmpty() })

    private fun trimBuffers(beforeNs: Long) {
        buffers.values.forEach { b -> while (b.isNotEmpty() && b.first().timestampNs < beforeNs) b.removeFirst() }
    }

    private fun smooth(t: Long, raw: Float): Float {
        energyWindow.addLast(t to raw); energySum += raw
        while (energyWindow.first().first < t - ms(config.smoothingWindowMs)) energySum -= energyWindow.removeFirst().second
        return energySum / energyWindow.size
    }

    private fun initialState() = if (requireFlickToArm) State.WAITING_FOR_FLICK else State.SETTLING

    private fun ms(value: Long) = value * 1_000_000L

    companion object {
        private const val CHANNEL_SKEW_MS = 20L

        /** Starting values; tune on a real watch. Gyroscope in rad/s, linear acceleration in m/s². */
        fun thresholdsFor(channel: Channel) = when (channel) {
            Channel.GYROSCOPE -> Thresholds(start = 1.2f, stop = 0.5f, flick = 4.0f)
            Channel.LINEAR_ACCELERATION -> Thresholds(start = 1.5f, stop = 0.6f, flick = 8.0f)
            Channel.ACCELEROMETER -> error("Raw accelerometer includes gravity; use the gyroscope or linear acceleration")
        }
    }
}
