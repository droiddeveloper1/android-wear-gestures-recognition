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

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewModelScope
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.GestureProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Outcome of the last capture attempt (shown under the current phase). */
sealed interface CaptureStatus {
    data object Ready : CaptureStatus
    data object FindingPhone : CaptureStatus
    data object Recording : CaptureStatus
    data object Sending : CaptureStatus
    data class Sent(val accelerometerSamples: Int) : CaptureStatus
    data object NoPhone : CaptureStatus
    data object NoSensorData : CaptureStatus
    /** Auto-detection needs a gyroscope or linear-acceleration sensor. */
    data object NoMotionSensor : CaptureStatus
    data class Discarded(val reason: MotionGestureDetector.Reason) : CaptureStatus
    data class Failed(val reason: String) : CaptureStatus

    val isBusy: Boolean get() = this == FindingPhone || this == Recording || this == Sending
}

data class WearUiState(
    val status: CaptureStatus = CaptureStatus.Ready,
    /** Detect gestures from motion instead of the button. */
    val autoDetect: Boolean = false,
    /** In auto-detect mode, require a wrist flick before each gesture. */
    val flickToArm: Boolean = true,
    /** Current auto-detection phase; null when auto-detect is off or still starting. */
    val detectorState: MotionGestureDetector.State? = null,
) {
    /** Keep the screen (and so the activity and its sensors) on while sensors are in use. */
    val keepScreenOn: Boolean get() = autoDetect || status == CaptureStatus.Recording
}

/**
 * Drives the watch app: button captures, and continuous auto-detection. The sensors, phone link and haptics are
 * passed in ([Factory] supplies the real ones), so the logic can be unit-tested with fakes.
 */
class WearViewModel(
    private val recorder: MotionSensors,
    private val phone: PhoneConnection,
    private val haptics: CaptureFeedback,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WearUiState())
    val uiState: StateFlow<WearUiState> = _uiState.asStateFlow()

    private var captureJob: Job? = null
    private var autoJob: Job? = null

    private fun setStatus(status: CaptureStatus) = _uiState.update { it.copy(status = status) }

    /** Button mode: finds the phone, records one fixed-length window and sends it. */
    fun captureAndSend() {
        if (captureJob?.isActive == true || _uiState.value.autoDetect) return
        captureJob = viewModelScope.launch {
            try {
                setStatus(CaptureStatus.FindingPhone)
                val node = phone.findPhone() ?: return@launch setStatus(CaptureStatus.NoPhone)

                phone.send(node, GestureProtocol.PATH_CAPTURE_STARTED)
                haptics.captureStarted()
                setStatus(CaptureStatus.Recording)
                val capture = recorder.record()
                haptics.captureEnded()
                send(node, capture)
            } catch (e: CancellationException) {
                setStatus(CaptureStatus.Ready)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Capture failed", e)
                setStatus(CaptureStatus.Failed(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun setAutoDetect(enabled: Boolean) {
        if (enabled == _uiState.value.autoDetect) return
        _uiState.update { it.copy(autoDetect = enabled, detectorState = null, status = CaptureStatus.Ready) }
        if (enabled) startAutoDetect() else stopAutoDetect()
    }

    fun setFlickToArm(enabled: Boolean) {
        _uiState.update { it.copy(flickToArm = enabled) }
        if (_uiState.value.autoDetect) {   // restart the detector with the new setting
            stopAutoDetect()
            startAutoDetect()
        }
    }

    /** Stops whatever is running (e.g. when the app leaves the screen), which also stops the sensors. */
    fun stopAll() {
        captureJob?.cancel()
        setAutoDetect(false)
    }

    /**
     * Auto mode: streams the sensors continuously and lets [MotionGestureDetector] decide when a gesture
     * starts and ends, so there is no need to tap while already moving.
     */
    private fun startAutoDetect() {
        captureJob?.cancel()
        autoJob = viewModelScope.launch {
            try {
                setStatus(CaptureStatus.FindingPhone)
                var node: String = phone.findPhone() ?: return@launch disableAuto(CaptureStatus.NoPhone)

                val channels = recorder.availableChannels()
                val energyChannel = when {
                    Channel.GYROSCOPE in channels -> Channel.GYROSCOPE
                    Channel.LINEAR_ACCELERATION in channels -> Channel.LINEAR_ACCELERATION
                    else -> return@launch disableAuto(CaptureStatus.NoMotionSensor)
                }
                // fixed-length captures, like the button mode the classifier's templates were recorded with
                val detector = MotionGestureDetector(
                    energyChannel,
                    _uiState.value.flickToArm,
                    MotionGestureDetector.Config(fixedWindowMs = GestureProtocol.CAPTURE_WINDOW_MS),
                )
                setStatus(CaptureStatus.Ready)
                _uiState.update { it.copy(detectorState = detector.state) }

                recorder.stream().collect { (channel, sample) ->
                    when (val event = detector.onSample(channel, sample)) {
                        MotionGestureDetector.Event.Armed -> haptics.armed()
                        MotionGestureDetector.Event.Started -> {
                            haptics.captureStarted()
                            launch { runCatching { phone.send(node, GestureProtocol.PATH_CAPTURE_STARTED) } }
                        }
                        is MotionGestureDetector.Event.Completed -> {
                            haptics.captureEnded()
                            launch {
                                try {
                                    send(node, event.capture)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    // the phone may have moved or reconnected; look it up again for next time
                                    Log.w(TAG, "Send failed", e)
                                    setStatus(CaptureStatus.Failed(e.message ?: e.javaClass.simpleName))
                                    phone.findPhone()?.let { node = it }
                                }
                            }
                        }
                        is MotionGestureDetector.Event.Discarded -> {
                            haptics.discarded()
                            setStatus(CaptureStatus.Discarded(event.reason))
                        }
                        null -> Unit
                    }
                    if (detector.state != _uiState.value.detectorState) {
                        _uiState.update { it.copy(detectorState = detector.state) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Auto-detect failed", e)
                disableAuto(CaptureStatus.Failed(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun stopAutoDetect() {
        autoJob?.cancel()
        autoJob = null
        _uiState.update { it.copy(detectorState = null) }
    }

    private fun disableAuto(status: CaptureStatus) {
        _uiState.update { it.copy(autoDetect = false, detectorState = null, status = status) }
    }

    private suspend fun send(node: String, capture: GestureCapture) {
        val accelerometerSamples = capture.samples(Channel.ACCELEROMETER).size
        if (accelerometerSamples == 0) return setStatus(CaptureStatus.NoSensorData)
        setStatus(CaptureStatus.Sending)
        phone.send(node, GestureProtocol.PATH_CAPTURE_DATA, GestureCodec.encode(capture))
        setStatus(CaptureStatus.Sent(accelerometerSamples))
    }

    companion object {
        private const val TAG = "WearViewModel"

        /** Creates the ViewModel with the watch's real sensors, phone link and haptics. */
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                WearViewModel(GestureRecorder(app), PhoneLink(app), Haptics(app))
            }
        }
    }
}
