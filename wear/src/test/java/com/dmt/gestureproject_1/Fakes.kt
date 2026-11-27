package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.Sample
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Synthetic sensor data: 100 Hz accelerometer plus one motion channel at a given energy, in segments. */
class SensorScript(private val motionChannel: Channel = Channel.GYROSCOPE) {
    val samples = mutableListOf<Pair<Channel, Sample>>()
    private var tNs = 1_000_000_000L

    fun segment(ms: Int, energy: Float): SensorScript {
        repeat(ms / 10) {
            samples += Channel.ACCELEROMETER to Sample(tNs, 1f, 2f, 9.81f)
            samples += motionChannel to Sample(tNs, energy, 0f, 0f)
            tNs += 10_000_000L
        }
        return this
    }
}

/** A capture with [accelerometerSamples] accelerometer readings (and nothing else). */
fun fakeCapture(accelerometerSamples: Int = 75) = GestureCapture(
    mapOf(Channel.ACCELEROMETER to List(accelerometerSamples) { i -> Sample(1_000_000_000L + i * 10_000_000L, i * 0.1f, 1f, 9.81f) })
)

class FakeSensors(
    var channels: Set<Channel> = setOf(Channel.ACCELEROMETER, Channel.LINEAR_ACCELERATION, Channel.GYROSCOPE),
    var capture: GestureCapture = fakeCapture(),
    var script: List<Pair<Channel, Sample>> = emptyList(),
) : MotionSensors {
    var recordCalls = 0
    var streamStarts = 0
    var streamActive = false
    /** When set, record() waits for it, so a test can look at the state while recording. */
    var recordGate: CompletableDeferred<Unit>? = null

    override suspend fun record(windowMs: Long): GestureCapture {
        recordCalls++
        recordGate?.await()
        return capture
    }

    override fun availableChannels(): Set<Channel> = channels

    /** Emits the script, then stays open (like real sensors) until the collector is cancelled. */
    override fun stream(): Flow<Pair<Channel, Sample>> = flow {
        streamStarts++
        streamActive = true
        try {
            script.forEach { emit(it) }
            awaitCancellation()
        } finally {
            streamActive = false
        }
    }
}

class FakePhone(var phoneId: String? = "phone-1") : PhoneConnection {
    data class Message(val phoneId: String, val path: String, val payload: ByteArray)

    val sent = mutableListOf<Message>()
    var findCalls = 0
    /** Sends to these paths throw, once each. */
    val failOncePaths = mutableSetOf<String>()

    override suspend fun findPhone(): String? {
        findCalls++
        return phoneId
    }

    override suspend fun send(phoneId: String, path: String, payload: ByteArray) {
        if (failOncePaths.remove(path)) throw IllegalStateException("send failed")
        sent += Message(phoneId, path, payload)
    }

    val paths get() = sent.map { it.path }
}

class FakeFeedback : CaptureFeedback {
    val events = mutableListOf<String>()
    override fun captureStarted() { events += "started" }
    override fun captureEnded() { events += "ended" }
    override fun armed() { events += "armed" }
    override fun discarded() { events += "discarded" }
}
