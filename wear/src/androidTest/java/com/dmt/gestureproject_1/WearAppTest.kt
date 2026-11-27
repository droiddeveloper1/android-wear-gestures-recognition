package com.dmt.gestureproject_1

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.Sample
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The watch screen, with fake sensors and phone so it runs the same on any watch. */
@RunWith(AndroidJUnit4::class)
class WearAppTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Sensors(var channels: Set<Channel>) : MotionSensors {
        override suspend fun record(windowMs: Long) = GestureCapture(
            mapOf(Channel.ACCELEROMETER to List(75) { i -> Sample(1_000_000_000L + i * 10_000_000L, 0f, 1f, 9.81f) })
        )
        override fun availableChannels() = channels
        override fun stream(): Flow<Pair<Channel, Sample>> = flow { awaitCancellation() }
    }

    private class Phone(var id: String?) : PhoneConnection {
        val paths = mutableListOf<String>()
        override suspend fun findPhone() = id
        override suspend fun send(phoneId: String, path: String, payload: ByteArray) { paths += path }
    }

    private object NoFeedback : CaptureFeedback {
        override fun captureStarted() = Unit
        override fun captureEnded() = Unit
        override fun armed() = Unit
        override fun discarded() = Unit
    }

    private val sensors = Sensors(setOf(Channel.ACCELEROMETER, Channel.GYROSCOPE))
    private val phone = Phone("phone-1")
    private lateinit var vm: WearViewModel

    private fun string(id: Int, vararg args: Any): String = ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

    @Before
    fun setUp() {
        // a watch drops to ambient mode within seconds, which stops the activity; keep it awake while testing
        compose.activityRule.scenario.onActivity { activity ->
            activity.setTurnScreenOn(true)
            activity.setShowWhenLocked(true)
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        vm = WearViewModel(sensors, phone, NoFeedback)
        compose.setContent { WearApp(vm) }
    }

    @Test
    fun startsReadyWithTheSendButton() {
        compose.onNodeWithText(string(R.string.status_ready)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.send_data)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.auto_detect)).assertIsOff()
        compose.onNodeWithText(string(R.string.flick_to_arm)).assertIsOn()
    }

    @Test
    fun theSendButtonSendsACapture() {
        compose.onNodeWithText(string(R.string.send_data)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.status is CaptureStatus.Sent }
        compose.onNodeWithText(string(R.string.status_sent, 75)).assertIsDisplayed()
        assertTrue(phone.paths.isNotEmpty())
    }

    @Test
    fun withoutThePhoneItSaysSo() {
        phone.id = null
        compose.onNodeWithText(string(R.string.send_data)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.status == CaptureStatus.NoPhone }
        compose.onNodeWithText(string(R.string.status_no_phone)).assertIsDisplayed()
    }

    @Test
    fun autoDetectHidesTheButtonAndShowsThePhase() {
        compose.onNodeWithText(string(R.string.auto_detect)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.detectorState != null }
        compose.onNodeWithText(string(R.string.phase_waiting_for_flick)).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTextCount(string(R.string.send_data)))

        compose.onNodeWithText(string(R.string.flick_to_arm)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.detectorState == MotionGestureDetector.State.SETTLING }
        compose.onNodeWithText(string(R.string.phase_settling)).assertIsDisplayed()
    }

    @Test
    fun autoDetectWithoutAMotionSensorExplainsWhy() {
        sensors.channels = setOf(Channel.ACCELEROMETER)
        compose.onNodeWithText(string(R.string.auto_detect)).performClick()
        compose.waitUntil(5_000) { vm.uiState.value.status == CaptureStatus.NoMotionSensor }
        compose.onNodeWithText(string(R.string.status_no_motion_sensor)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.auto_detect)).assertIsOff()
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
