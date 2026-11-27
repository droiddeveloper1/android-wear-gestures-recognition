package com.dmt.gestureproject_1.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GestureCodecTest {

    private fun samples(n: Int, offset: Float) =
        List(n) { Sample(1_000_000_000L + it * 10_000_000L, it + offset, -it * 0.5f, 9.81f) }

    @Test
    fun roundTripKeepsAllChannelsAndSamples() {
        val capture = GestureCapture(
            mapOf(
                Channel.ACCELEROMETER to samples(75, 0.1f),
                Channel.LINEAR_ACCELERATION to samples(74, 0.2f),
                Channel.GYROSCOPE to samples(0, 0f),
            )
        )
        assertEquals(capture, GestureCodec.decode(GestureCodec.encode(capture)))
    }

    @Test
    fun emptyCaptureRoundTrips() {
        val capture = GestureCapture(emptyMap())
        assertEquals(capture, GestureCodec.decode(GestureCodec.encode(capture)))
    }

    @Test
    fun rejectsGarbageAndTruncatedPayloads() {
        assertThrows(IllegalArgumentException::class.java) { GestureCodec.decode(ByteArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { GestureCodec.decode("1.0,2.0,3.0!".toByteArray()) }
        val full = GestureCodec.encode(GestureCapture(mapOf(Channel.ACCELEROMETER to samples(10, 0f))))
        assertThrows(IllegalArgumentException::class.java) { GestureCodec.decode(full.copyOf(full.size - 5)) }
    }
}
