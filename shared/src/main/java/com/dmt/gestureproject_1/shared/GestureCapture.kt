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

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The sensor streams a capture can contain. [id] is the value written to the wire format. */
enum class Channel(val id: Byte) {
    /** Raw accelerometer, gravity included (what the classifier and the templates use). */
    ACCELEROMETER(1),

    /** Accelerometer with gravity removed (TYPE_LINEAR_ACCELERATION). */
    LINEAR_ACCELERATION(2),

    /** Angular velocity in rad/s (TYPE_GYROSCOPE). */
    GYROSCOPE(3);

    companion object {
        fun fromId(id: Byte): Channel? = entries.firstOrNull { it.id == id }
    }
}

/** One sensor reading. [timestampNs] is SensorEvent.timestamp (elapsed-realtime nanoseconds). */
data class Sample(val timestampNs: Long, val x: Float, val y: Float, val z: Float)

/** One recorded gesture: the samples of each sensor that was available on the watch. */
data class GestureCapture(val channels: Map<Channel, List<Sample>>) {
    fun samples(channel: Channel): List<Sample> = channels[channel].orEmpty()
    val totalSamples: Int get() = channels.values.sumOf { it.size }
}

/**
 * Binary wire format for [GestureCapture] (little-endian), replacing the old "x,y,z!x,y,z!" text payload:
 *
 *     int   magic  = 0x47535431 ("GST1")
 *     byte  channelCount
 *     repeated channelCount times:
 *         byte  channel id
 *         int   sampleCount
 *         repeated sampleCount times: long timestampNs, float x, float y, float z
 */
object GestureCodec {
    private const val MAGIC = 0x47535431
    private const val SAMPLE_BYTES = 8 + 3 * 4

    fun encode(capture: GestureCapture): ByteArray {
        val size = 4 + 1 + capture.channels.values.sumOf { 1 + 4 + it.size * SAMPLE_BYTES }
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(MAGIC)
        buffer.put(capture.channels.size.toByte())
        for ((channel, samples) in capture.channels) {
            buffer.put(channel.id)
            buffer.putInt(samples.size)
            for (s in samples) {
                buffer.putLong(s.timestampNs).putFloat(s.x).putFloat(s.y).putFloat(s.z)
            }
        }
        return buffer.array()
    }

    /** @throws IllegalArgumentException if [bytes] is not a valid payload */
    fun decode(bytes: ByteArray): GestureCapture {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        try {
            require(buffer.int == MAGIC) { "Not a gesture payload (bad magic)" }
            val channelCount = buffer.get().toInt() and 0xFF
            val channels = LinkedHashMap<Channel, List<Sample>>()
            repeat(channelCount) {
                val channel = Channel.fromId(buffer.get())
                val count = buffer.int
                require(count >= 0 && count.toLong() * SAMPLE_BYTES <= buffer.remaining()) { "Truncated payload" }
                val samples = ArrayList<Sample>(count)
                repeat(count) {
                    samples.add(Sample(buffer.long, buffer.float, buffer.float, buffer.float))
                }
                if (channel != null) channels[channel] = samples   // unknown channels (newer watch app) are skipped
            }
            return GestureCapture(channels)
        } catch (e: BufferUnderflowException) {
            throw IllegalArgumentException("Truncated payload", e)
        }
    }
}
