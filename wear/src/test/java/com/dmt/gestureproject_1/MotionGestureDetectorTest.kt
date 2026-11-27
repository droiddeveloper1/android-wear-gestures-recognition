package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.MotionGestureDetector.Event
import com.dmt.gestureproject_1.MotionGestureDetector.Reason
import com.dmt.gestureproject_1.MotionGestureDetector.State
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionGestureDetectorTest {

    /** Builds a 100 Hz gyroscope + accelerometer stream from segments of (duration ms, gyro magnitude). */
    private class Stream {
        var tNs = 1_000_000_000L
        val samples = mutableListOf<Pair<Channel, Sample>>()
        fun segment(ms: Int, gyro: Float): Stream {
            repeat(ms / 10) {
                samples += Channel.ACCELEROMETER to Sample(tNs, 1f, 2f, 9.81f)
                samples += Channel.GYROSCOPE to Sample(tNs, gyro, 0f, 0f)
                tNs += 10_000_000L
            }
            return this
        }
    }

    private fun run(detector: MotionGestureDetector, stream: Stream) =
        stream.samples.mapNotNull { (c, s) -> detector.onSample(c, s) }

    @Test
    fun gestureAfterPauseIsCapturedWithPreRoll() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val events = run(detector, Stream().segment(500, 0.1f).segment(600, 3f).segment(500, 0.1f))

        assertEquals(2, events.size)
        assertEquals(Event.Started, events[0])
        val done = events[1] as Event.Completed
        assertTrue("duration ${done.durationMs}", done.durationMs in 550..700)
        // pre-roll (150 ms) + gesture: about 75-85 accelerometer samples, and the gyroscope channel too
        val accel = done.capture.samples(Channel.ACCELEROMETER).size
        assertTrue("accel samples $accel", accel in 70..90)
        assertTrue(done.capture.samples(Channel.GYROSCOPE).isNotEmpty())
        // the 500 ms of stillness after the gesture already covers the 400 ms settle time
        assertEquals(State.READY, detector.state)
    }

    @Test
    fun movementWithoutAPauseFirstDoesNotStart() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        // only 200 ms still before moving: shorter than the 400 ms settle time
        val events = run(detector, Stream().segment(200, 0.1f).segment(600, 3f))
        assertTrue(events.isEmpty())
    }

    @Test
    fun briefTwitchIsDiscarded() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val events = run(detector, Stream().segment(500, 0.1f).segment(120, 3f).segment(500, 0.1f))
        assertEquals(listOf(Event.Started, Event.Discarded(Reason.TOO_SHORT)), events)
    }

    @Test
    fun endlessMovementIsDiscarded() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false)
        val events = run(detector, Stream().segment(500, 0.1f).segment(4000, 3f))
        assertEquals(listOf(Event.Started, Event.Discarded(Reason.TOO_LONG)), events)
    }

    @Test
    fun flickArmsThenPauseThenGesture() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = true)
        assertEquals(State.WAITING_FOR_FLICK, detector.state)

        val events = run(
            detector,
            Stream().segment(300, 0.1f)
                .segment(500, 3f)       // ordinary movement: doesn't arm
                .segment(600, 8f)       // long fast rotation that stops abruptly: not a flick
                .segment(300, 0.1f)
                .segment(80, 9f)        // flick
                .segment(500, 0.1f)     // pause
                .segment(600, 3f)       // gesture
                .segment(500, 0.1f)
                .segment(600, 3f),      // a second gesture without a new flick: ignored
        )
        assertEquals(3, events.size)
        assertEquals(Event.Armed, events[0])
        assertEquals(Event.Started, events[1])
        assertTrue(events[2] is Event.Completed)
        assertEquals(State.WAITING_FOR_FLICK, detector.state)   // re-arm needed for the next gesture
    }

    @Test
    fun realisticFlickWithReturnSwingArms() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = true)
        // a real flick: a sharp spike, then the wrist swings back and wobbles before coming to rest
        val events = run(
            detector,
            Stream().segment(300, 0.1f)
                .segment(80, 7f)        // flick out
                .segment(200, 3f)       // return swing
                .segment(150, 1f)       // wobble
                .segment(500, 0.1f)     // pause
                .segment(600, 3f)       // gesture
                .segment(500, 0.1f),
        )
        assertEquals(Event.Armed, events.getOrNull(0))
        assertEquals(Event.Started, events.getOrNull(1))
        assertTrue(events.getOrNull(2) is Event.Completed)
    }

    @Test
    fun sustainedFastRotationEndingAbruptlyIsNotAFlick() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = true)
        // above the flick threshold for 1 s; the old timer restarted every 300 ms and could fire at the end
        val events = run(detector, Stream().segment(300, 0.1f).segment(1000, 8f).segment(500, 0.1f))
        assertTrue(events.isEmpty())
    }

    private val fixedWindow = MotionGestureDetector.Config(fixedWindowMs = 750, windowStartOffsetMs = 100)

    @Test
    fun fixedWindowCapturesSevenFiftyMsFromJustAfterTheStart() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false, config = fixedWindow)
        // a 1.5 s gesture: the capture ends after 750 ms without waiting for the gesture to stop
        val stream = Stream().segment(500, 0.1f).segment(1500, 3f).segment(500, 0.1f)
        val events = run(detector, stream)

        assertEquals(2, events.size)
        assertEquals(Event.Started, events[0])
        val done = events[1] as Event.Completed
        assertEquals(750L, done.durationMs)
        val accel = done.capture.samples(Channel.ACCELEROMETER)
        assertTrue("accel samples ${accel.size}", accel.size in 74..76)
        val spanMs = (accel.last().timestampNs - accel.first().timestampNs) / 1_000_000
        assertTrue("span $spanMs", spanMs in 730..750)
        // the window starts ~100 ms after the movement (which began at 500 ms), skipping the push-off
        val startMs = (accel.first().timestampNs - stream.samples.first().second.timestampNs) / 1_000_000
        assertTrue("start $startMs", startMs in 600..680)
        // still moving when the window closed: a new gesture needs a fresh pause first
        assertEquals(1, events.count { it == Event.Started })
    }

    @Test
    fun fixedWindowStillDiscardsBriefTwitches() {
        val detector = MotionGestureDetector(Channel.GYROSCOPE, requireFlickToArm = false, config = fixedWindow)
        val events = run(detector, Stream().segment(500, 0.1f).segment(120, 3f).segment(500, 0.1f))
        assertEquals(listOf(Event.Started, Event.Discarded(Reason.TOO_SHORT)), events)
    }
}
