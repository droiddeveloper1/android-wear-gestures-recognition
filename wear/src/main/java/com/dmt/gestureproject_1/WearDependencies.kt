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

import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.GestureProtocol
import com.dmt.gestureproject_1.shared.Sample
import kotlinx.coroutines.flow.Flow

/*
 * What WearViewModel needs from the watch, as interfaces so tests can supply fakes.
 * The real implementations are GestureRecorder, PhoneLink and Haptics.
 */

/** The watch's motion sensors. */
interface MotionSensors {
    /** Records one fixed-length capture of every available sensor. */
    suspend fun record(windowMs: Long = GestureProtocol.CAPTURE_WINDOW_MS): GestureCapture

    /** The channels this watch has sensors for. */
    fun availableChannels(): Set<Channel>

    /** Every available sensor for as long as the flow is collected. */
    fun stream(): Flow<Pair<Channel, Sample>>
}

/** The link to the phone app. */
interface PhoneConnection {
    /** The id of a reachable phone running the app, or null if there is none. */
    suspend fun findPhone(): String?

    suspend fun send(phoneId: String, path: String, payload: ByteArray = ByteArray(0))
}

/** Feedback to the wearer (vibrations). */
interface CaptureFeedback {
    fun captureStarted()
    fun captureEnded()
    /** Auto-detection: the wrist flick was recognised. */
    fun armed()
    /** Auto-detection: a movement was too short or too long to be a gesture. */
    fun discarded()
}
