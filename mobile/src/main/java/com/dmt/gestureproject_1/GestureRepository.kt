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

import androidx.annotation.VisibleForTesting
import com.dmt.gestureproject_1.shared.GestureCapture
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process hand-off from [ListenerServiceFromWear] to the UI (replaces the unprotected sendBroadcast).
 * Holding the latest capture in a StateFlow also means it is shown when the app is opened after it arrived.
 */
object GestureRepository {

    private val _latestCapture = MutableStateFlow<GestureCapture?>(null)
    val latestCapture: StateFlow<GestureCapture?> = _latestCapture.asStateFlow()

    private val _captureStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Emits when the watch starts recording. */
    val captureStarted: SharedFlow<Unit> = _captureStarted.asSharedFlow()

    fun onCaptureStarted() {
        _captureStarted.tryEmit(Unit)
    }

    fun onCaptureReceived(capture: GestureCapture) {
        _latestCapture.value = capture
    }

    /** Forgets the latest capture (tests use it so one test's capture doesn't leak into the next). */
    @VisibleForTesting
    internal fun reset() {
        _latestCapture.value = null
    }
}
