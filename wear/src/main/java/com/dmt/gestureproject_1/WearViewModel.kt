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

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.GestureProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the watch screen shows. */
sealed interface CaptureStatus {
    data object Ready : CaptureStatus
    data object FindingPhone : CaptureStatus
    data object Recording : CaptureStatus
    data object Sending : CaptureStatus
    data class Sent(val accelerometerSamples: Int) : CaptureStatus
    data object NoPhone : CaptureStatus
    data object NoSensorData : CaptureStatus
    data class Failed(val reason: String) : CaptureStatus

    val isBusy: Boolean get() = this == FindingPhone || this == Recording || this == Sending
}

class WearViewModel(application: Application) : AndroidViewModel(application) {

    private val recorder = GestureRecorder(application)
    private val phone = PhoneLink(application)
    private val haptics = Haptics(application)

    private val _status = MutableStateFlow<CaptureStatus>(CaptureStatus.Ready)
    val status: StateFlow<CaptureStatus> = _status.asStateFlow()

    private var captureJob: Job? = null

    /** Finds the phone, records one gesture and sends it. Ignored while a capture is in progress. */
    fun captureAndSend() {
        if (captureJob?.isActive == true) return
        captureJob = viewModelScope.launch {
            try {
                _status.value = CaptureStatus.FindingPhone
                val node = phone.findPhone()
                if (node == null) {
                    _status.value = CaptureStatus.NoPhone
                    return@launch
                }

                phone.send(node, GestureProtocol.PATH_CAPTURE_STARTED)
                haptics.captureStarted()
                _status.value = CaptureStatus.Recording
                val capture = recorder.record()
                haptics.captureEnded()

                val accelerometerSamples = capture.samples(Channel.ACCELEROMETER).size
                if (accelerometerSamples == 0) {
                    _status.value = CaptureStatus.NoSensorData
                    return@launch
                }

                _status.value = CaptureStatus.Sending
                phone.send(node, GestureProtocol.PATH_CAPTURE_DATA, GestureCodec.encode(capture))
                _status.value = CaptureStatus.Sent(accelerometerSamples)
            } catch (e: CancellationException) {
                _status.value = CaptureStatus.Ready
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Capture failed", e)
                _status.value = CaptureStatus.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Stops a capture in progress (e.g. when the app leaves the screen), which also stops the sensors. */
    fun cancelCapture() {
        captureJob?.cancel()
    }

    private companion object {
        const val TAG = "WearViewModel"
    }
}
