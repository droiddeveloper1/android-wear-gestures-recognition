package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.MotionGestureDetector.Event
import com.dmt.gestureproject_1.MotionGestureDetector.State
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Detector details beyond the main scenarios in MotionGestureDetectorTest. */
class MotionGestureDetectorStateTest {

    private fun run(detector: MotionGestureDetector, script: SensorScript) =
        script.samples.mapNotNull { (c, s) -> detector.onSample(c, s) }

    /** Feeds only the samples added to [script] since the last call, so the timeline stays continuous. */
    private class Feeder(val detector: MotionGestureDetector, val script: SensorScript = SensorScript()) {
        private var fed = 0
        fun feed(): List<Event> {
            val events = script.samples.drop(fed).mapNotNull { (c, s) -> detector.onSample(c, s) }
            fed = script.samples.size
            return events
        }
    }

    @Test(expected = IllegalStateException::class)
    fun rawAccelerometerCannotBeTheEnergyChannel() {
        // it includes gravity, so it is never "still"
        MotionGestureDetector(Channel.ACCELEROMETER, requireFlickToArm = false)
    }

    @Test
    fun initialStateDependsOnFlickToArm() {
        assertEquals(State.WAITING_FOR_FLICK, MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = true).state)
        assertEquals(State.SETTLING, MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false).state)
    }

    @Test
    fun linearAccelerationUsesItsOwnThresholds() {
        val feeder = Feeder(MotionGestureDetector(Channel.LINEAR_ACCELERATION, requireFlickToArm = false), SensorScript(Channel.LINEAR_ACCELERATION))
        // 1.2 would start a gyroscope gesture (1.2 rad/s) but is below the 1.5 m/s² linear-acceleration start level
        feeder.script.segment(500, 0.1f).segment(300, 1.2f)
        assertTrue(feeder.feed().isEmpty())
        assertEquals(State.READY, feeder.detector.state)
        feeder.script.segment(100, 2.0f)
        assertEquals(listOf(Event.Started), feeder.feed())
    }

    @Test
    fun movementDuringTheSettlingPauseRestartsIt() {
        val feeder = Feeder(MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false))
        // 300 ms still, a fidget (above the stop level, below the start level), 300 ms still: not yet 400 ms of stillness
        feeder.script.segment(300, 0.1f).segment(100, 1.0f).segment(300, 0.1f)
        feeder.feed()
        assertEquals(State.SETTLING, feeder.detector.state)
        feeder.script.segment(200, 0.1f)
        feeder.feed()
        assertEquals(State.READY, feeder.detector.state)
    }

    @Test
    fun aSingleSampleSpikeIsSmoothedAway() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        // 5 rad/s for one 10 ms sample averages to 1.0 over the 50 ms window: below the 1.2 start level
        val events = run(detector, SensorScript().segment(500, 0.0f).segment(10, 5f).segment(300, 0.0f))
        assertTrue(events.isEmpty())
        assertEquals(State.READY, detector.state)
    }

    @Test
    fun otherChannelsBeforeAnyEnergySampleAreHarmless() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        assertNull(detector.onSample(Channel.ACCELEROMETER, Sample(1L, 0f, 0f, 9.81f)))
        assertNull(detector.onSample(Channel.LINEAR_ACCELERATION, Sample(1L, 0f, 0f, 0f)))
        assertEquals(State.SETTLING, detector.state)
    }

    @Test
    fun captureContainsOnlyChannelsThatHadSamples() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val done = run(detector, SensorScript().segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f))
            .filterIsInstance<Event.Completed>().single()
        assertEquals(setOf(Channel.ACCELEROMETER, Channel.GYROSCOPE), done.capture.channels.keys)
    }

    @Test
    fun captureSamplesAreInTimeOrder() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val done = run(detector, SensorScript().segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f))
            .filterIsInstance<Event.Completed>().single()
        done.capture.channels.values.forEach { samples ->
            assertTrue(samples.zipWithNext().all { (a, b) -> a.timestampNs < b.timestampNs })
        }
    }

    @Test
    fun resetForgetsAGestureInProgress() {
        val feeder = Feeder(MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = true))
        feeder.script.segment(300, 0.1f).segment(80, 9f).segment(500, 0.1f).segment(200, 3f)
        feeder.feed()
        assertEquals(State.RECORDING, feeder.detector.state)

        feeder.detector.reset()
        assertEquals(State.WAITING_FOR_FLICK, feeder.detector.state)
        // without a new flick, further movement doesn't start anything
        feeder.script.segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f)
        assertTrue(feeder.feed().isEmpty())
    }

    @Test
    fun aGestureCanFollowAnotherAfterAPause() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val events = run(
            detector,
            SensorScript().segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f),
        )
        assertEquals(2, events.count { it is Event.Completed })
        assertFalse(events.any { it is Event.Discarded })
    }
}
