package com.dmt.gestureproject_1

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.shared.Channel
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real sensors, vibration motor and phone link on the watch. */
@RunWith(AndroidJUnit4::class)
class WatchHardwareTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theWatchHasAnAccelerometerAndAMotionSensorForAutoDetect() {
        val channels = GestureRecorder(context).availableChannels()
        assertTrue("$channels", Channel.ACCELEROMETER in channels)
        assertTrue("$channels", Channel.GYROSCOPE in channels || Channel.LINEAR_ACCELERATION in channels)
    }

    @Test
    fun recordingGivesAbout100HzOfTimestampedSamplesWithinTheWindow() = runBlocking {
        val capture = GestureRecorder(context).record(500)
        val accel = capture.samples(Channel.ACCELEROMETER)

        // 100 Hz for 500 ms is ~50 samples; allow for sensor start-up and rate tolerance
        assertTrue("accelerometer samples: ${accel.size}", accel.size in 30..70)
        assertTrue(accel.zipWithNext().all { (a, b) -> a.timestampNs < b.timestampNs })
        val spanMs = (accel.last().timestampNs - accel.first().timestampNs) / 1_000_000
        assertTrue("span $spanMs ms", spanMs <= 500)
        // a resting watch still measures gravity
        val g = accel.map { kotlin.math.sqrt(it.x * it.x + it.y * it.y + it.z * it.z) }.average()
        assertTrue("|g| = $g", g in 8.0..11.5)
    }

    @Test
    fun theStreamDeliversEveryAvailableChannelAndStopsWhenCancelled() = runBlocking {
        val recorder = GestureRecorder(context)
        val samples = withTimeout(5_000) { recorder.stream().take(300).toList() }
        val seen = samples.map { it.first }.toSet()
        assertTrue("$seen", seen.containsAll(recorder.availableChannels()))
        // take() cancelled the flow, which unregisters the listener; a new stream starts cleanly
        assertTrue(withTimeout(5_000) { recorder.stream().take(10).toList() }.size == 10)
    }

    @Test
    fun hapticsDoNotThrow() {
        val haptics = Haptics(context)
        haptics.captureStarted()
        haptics.captureEnded()
        haptics.armed()
        haptics.discarded()
    }

    @Test
    fun lookingForThePhoneCompletes() = runBlocking {
        // the result depends on whether the paired phone has the app; it must answer either way
        val phone = withTimeout(15_000) { PhoneLink(context).findPhone() }
        assertTrue(phone == null || phone.isNotBlank())
    }
}
