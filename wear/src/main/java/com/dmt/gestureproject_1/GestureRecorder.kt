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

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.GestureProtocol
import com.dmt.gestureproject_1.shared.Sample
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow

/**
 * Records one gesture: every available motion sensor at a fixed 100 Hz, with the sensor's own timestamps
 * (replaces the old CountDownTimer that sampled whatever reading happened to be latest).
 *
 * Sensors are only registered while recording, so nothing runs in the background.
 */
class GestureRecorder(context: Context) {

    private val sensorManager = context.getSystemService(SensorManager::class.java)

    private val sensorTypes = mapOf(
        Channel.ACCELEROMETER to Sensor.TYPE_ACCELEROMETER,
        Channel.LINEAR_ACCELERATION to Sensor.TYPE_LINEAR_ACCELERATION,
        Channel.GYROSCOPE to Sensor.TYPE_GYROSCOPE,
    )

    /**
     * Records for [windowMs] and returns the samples. The window starts at the first accelerometer reading,
     * so sensor start-up delay doesn't shorten it. Must be called from the main thread (sensor callbacks are
     * delivered there too, so the buffers need no locking). Cancelling the coroutine stops the sensors.
     */
    suspend fun record(windowMs: Long = GestureProtocol.CAPTURE_WINDOW_MS): GestureCapture {
        val sensors = sensorTypes.mapNotNull { (channel, type) ->
            sensorManager?.getDefaultSensor(type)?.let { channel to it }
        }.toMap()
        val channelByType = sensors.entries.associate { (channel, sensor) -> sensor.type to channel }
        val buffers = sensors.keys.associateWith { ArrayList<Sample>() }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val channel = channelByType[event.sensor.type] ?: return
                buffers.getValue(channel).add(Sample(event.timestamp, event.values[0], event.values[1], event.values[2]))
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }

        try {
            // No batching (maxReportLatency 0): a capture lasts under a second and the screen is on,
            // so batching would only delay the last samples.
            sensors.values.forEach { sensorManager?.registerListener(listener, it, GestureProtocol.SAMPLING_PERIOD_US) }
            delay(windowMs + START_UP_MARGIN_MS)
        } finally {
            sensorManager?.unregisterListener(listener)
        }

        val startNs = buffers[Channel.ACCELEROMETER]?.firstOrNull()?.timestampNs
            ?: buffers.values.mapNotNull { it.firstOrNull()?.timestampNs }.minOrNull()
            ?: return GestureCapture(emptyMap())
        val endNs = startNs + windowMs * 1_000_000L
        return GestureCapture(buffers.mapValues { (_, samples) -> samples.filter { it.timestampNs in startNs..endNs } })
    }

    /** The channels this watch has sensors for. */
    fun availableChannels(): Set<Channel> =
        sensorTypes.filterValues { sensorManager?.getDefaultSensor(it) != null }.keys

    /**
     * Every available sensor at 100 Hz for as long as the flow is collected (used by auto-detection).
     * Samples may be batched by up to [STREAM_BATCH_LATENCY_US], which lets the sensor hub sleep between
     * deliveries; detection only needs to react within a few hundred milliseconds.
     */
    fun stream(): Flow<Pair<Channel, Sample>> = callbackFlow {
        val sensors = sensorTypes.mapNotNull { (channel, type) -> sensorManager?.getDefaultSensor(type)?.let { channel to it } }
        val channelByType = sensors.associate { (channel, sensor) -> sensor.type to channel }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val channel = channelByType[event.sensor.type] ?: return
                trySend(channel to Sample(event.timestamp, event.values[0], event.values[1], event.values[2]))
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensors.forEach { (_, sensor) ->
            sensorManager?.registerListener(listener, sensor, GestureProtocol.SAMPLING_PERIOD_US, STREAM_BATCH_LATENCY_US)
        }
        awaitClose { sensorManager?.unregisterListener(listener) }
    }.buffer(STREAM_BUFFER)

    private companion object {
        /** Extra time for the sensors to start delivering, so a full window is captured. */
        const val START_UP_MARGIN_MS = 150L
        const val STREAM_BATCH_LATENCY_US = 100_000
        /** ~3 s of all three sensors at 100 Hz; a batch from the sensor hub can arrive all at once. */
        const val STREAM_BUFFER = 1024
    }
}
