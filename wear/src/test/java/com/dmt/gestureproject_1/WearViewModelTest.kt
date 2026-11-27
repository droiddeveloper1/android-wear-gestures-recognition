package com.dmt.gestureproject_1

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.GestureProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The watch ViewModel with fake sensors, phone and haptics: button captures and auto-detection. */
@OptIn(ExperimentalCoroutinesApi::class)
class WearViewModelTest {

    private val sensors = FakeSensors()
    private val phone = FakePhone()
    private val feedback = FakeFeedback()
    private lateinit var vm: WearViewModel

    private val state get() = vm.uiState.value

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        vm = WearViewModel(sensors, phone, feedback)
    }

    @After
    fun tearDown() {
        vm.stopAll()
        Dispatchers.resetMain()
    }

    /** Pause, a 1 s gesture, pause: enough for one fixed-window auto capture. */
    private fun gestureScript(channel: Channel = Channel.GYROSCOPE) =
        SensorScript(channel).segment(500, 0.1f).segment(1000, 3f).segment(500, 0.1f).samples

    // ---- button mode ----

    @Test
    fun buttonCaptureSendsStartedThenTheCapture() = runTest {
        vm.captureAndSend()
        advanceUntilIdle()

        assertEquals(listOf(GestureProtocol.PATH_CAPTURE_STARTED, GestureProtocol.PATH_CAPTURE_DATA), phone.paths)
        assertEquals(sensors.capture, GestureCodec.decode(phone.sent[1].payload))
        assertTrue(phone.sent.all { it.phoneId == "phone-1" })
        assertEquals(listOf("started", "ended"), feedback.events)
        assertEquals(CaptureStatus.Sent(75), state.status)
    }

    @Test
    fun buttonCaptureWithoutAPhoneDoesNotRecord() = runTest {
        phone.phoneId = null
        vm.captureAndSend()
        advanceUntilIdle()

        assertEquals(CaptureStatus.NoPhone, state.status)
        assertEquals(0, sensors.recordCalls)
        assertTrue(phone.sent.isEmpty())
    }

    @Test
    fun anEmptyCaptureIsReportedAndNotSent() = runTest {
        sensors.capture = fakeCapture(accelerometerSamples = 0)
        vm.captureAndSend()
        advanceUntilIdle()

        assertEquals(CaptureStatus.NoSensorData, state.status)
        assertEquals(listOf(GestureProtocol.PATH_CAPTURE_STARTED), phone.paths)
    }

    @Test
    fun aFailedSendIsReported() = runTest {
        phone.failOncePaths += GestureProtocol.PATH_CAPTURE_DATA
        vm.captureAndSend()
        advanceUntilIdle()

        assertEquals(CaptureStatus.Failed("send failed"), state.status)
    }

    @Test
    fun whileRecordingTheScreenStaysOnAndASecondTapIsIgnored() = runTest {
        val gate = CompletableDeferred<Unit>()
        sensors.recordGate = gate
        vm.captureAndSend()
        advanceUntilIdle()

        assertEquals(CaptureStatus.Recording, state.status)
        assertTrue(state.status.isBusy)
        assertTrue(state.keepScreenOn)

        vm.captureAndSend()
        advanceUntilIdle()
        assertEquals(1, sensors.recordCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(CaptureStatus.Sent(75), state.status)
        assertFalse(state.keepScreenOn)
    }

    @Test
    fun theButtonDoesNothingInAutoMode() = runTest {
        vm.setAutoDetect(true)
        advanceUntilIdle()
        vm.captureAndSend()
        advanceUntilIdle()
        assertEquals(0, sensors.recordCalls)
    }

    // ---- auto-detection ----

    @Test
    fun autoDetectFindsAGestureAndSendsIt() = runTest {
        sensors.script = gestureScript()
        vm.setFlickToArm(false)
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertTrue(state.autoDetect)
        assertTrue(state.keepScreenOn)
        assertEquals(listOf(GestureProtocol.PATH_CAPTURE_STARTED, GestureProtocol.PATH_CAPTURE_DATA), phone.paths)
        val sentCapture = GestureCodec.decode(phone.sent[1].payload)
        // the fixed 750 ms window, as in button mode
        assertTrue(sentCapture.samples(Channel.ACCELEROMETER).size in 74..76)
        assertEquals(listOf("started", "ended"), feedback.events)
        assertTrue(state.status is CaptureStatus.Sent)
        // still moving when the window closed, so it waits for a pause before the next gesture
        assertEquals(MotionGestureDetector.State.READY, state.detectorState)
    }

    @Test
    fun withFlickToArmTheFlickComesFirst() = runTest {
        sensors.script = SensorScript().segment(300, 0.1f).segment(80, 9f).segment(500, 0.1f)
            .segment(1000, 3f).segment(500, 0.1f).samples
        vm.setAutoDetect(true)   // flick to arm is on by default
        advanceUntilIdle()

        assertEquals(listOf("armed", "started", "ended"), feedback.events)
        assertEquals(MotionGestureDetector.State.WAITING_FOR_FLICK, state.detectorState)
    }

    @Test
    fun aTwitchIsDiscardedWithFeedback() = runTest {
        sensors.script = SensorScript().segment(500, 0.1f).segment(120, 3f).segment(500, 0.1f).samples
        vm.setFlickToArm(false)
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertEquals(listOf("started", "discarded"), feedback.events)
        assertEquals(CaptureStatus.Discarded(MotionGestureDetector.Reason.TOO_SHORT), state.status)
        assertEquals(listOf(GestureProtocol.PATH_CAPTURE_STARTED), phone.paths)
    }

    @Test
    fun withoutAGyroscopeLinearAccelerationIsUsed() = runTest {
        sensors.channels = setOf(Channel.ACCELEROMETER, Channel.LINEAR_ACCELERATION)
        sensors.script = gestureScript(Channel.LINEAR_ACCELERATION)
        vm.setFlickToArm(false)
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertEquals(GestureProtocol.PATH_CAPTURE_DATA, phone.paths.last())
    }

    @Test
    fun withoutAMotionSensorAutoDetectTurnsItselfOff() = runTest {
        sensors.channels = setOf(Channel.ACCELEROMETER)
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertFalse(state.autoDetect)
        assertEquals(CaptureStatus.NoMotionSensor, state.status)
        assertEquals(0, sensors.streamStarts)
    }

    @Test
    fun withoutAPhoneAutoDetectTurnsItselfOff() = runTest {
        phone.phoneId = null
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertFalse(state.autoDetect)
        assertEquals(CaptureStatus.NoPhone, state.status)
        assertEquals(0, sensors.streamStarts)
    }

    @Test
    fun aFailedAutoSendLooksThePhoneUpAgain() = runTest {
        sensors.script = gestureScript()
        phone.failOncePaths += GestureProtocol.PATH_CAPTURE_DATA
        vm.setFlickToArm(false)
        vm.setAutoDetect(true)
        advanceUntilIdle()

        assertEquals(CaptureStatus.Failed("send failed"), state.status)
        assertEquals(2, phone.findCalls)
        assertTrue(state.autoDetect)   // keeps listening for the next gesture
    }

    @Test
    fun changingFlickToArmRestartsDetection() = runTest {
        vm.setAutoDetect(true)
        advanceUntilIdle()
        assertEquals(MotionGestureDetector.State.WAITING_FOR_FLICK, state.detectorState)

        vm.setFlickToArm(false)
        advanceUntilIdle()
        assertEquals(MotionGestureDetector.State.SETTLING, state.detectorState)
        assertEquals(2, sensors.streamStarts)
        assertTrue(sensors.streamActive)
    }

    @Test
    fun stopAllStopsTheSensors() = runTest {
        vm.setAutoDetect(true)
        advanceUntilIdle()
        assertTrue(sensors.streamActive)

        vm.stopAll()
        advanceUntilIdle()
        assertFalse(sensors.streamActive)
        assertFalse(state.autoDetect)
        assertNull(state.detectorState)
        assertFalse(state.keepScreenOn)
    }

    // ---- state helpers ----

    @Test
    fun onlyFindingRecordingAndSendingAreBusy() {
        val busy = listOf(CaptureStatus.FindingPhone, CaptureStatus.Recording, CaptureStatus.Sending)
        val idle = listOf(
            CaptureStatus.Ready, CaptureStatus.Sent(1), CaptureStatus.NoPhone, CaptureStatus.NoSensorData,
            CaptureStatus.NoMotionSensor, CaptureStatus.Discarded(MotionGestureDetector.Reason.TOO_LONG), CaptureStatus.Failed("x"),
        )
        busy.forEach { assertTrue("$it", it.isBusy) }
        idle.forEach { assertFalse("$it", it.isBusy) }
    }

    @Test
    fun screenStaysOnInAutoModeOrWhileRecording() {
        assertFalse(WearUiState().keepScreenOn)
        assertTrue(WearUiState(autoDetect = true).keepScreenOn)
        assertTrue(WearUiState(status = CaptureStatus.Recording).keepScreenOn)
        assertFalse(WearUiState(status = CaptureStatus.Sending).keepScreenOn)
    }
}
