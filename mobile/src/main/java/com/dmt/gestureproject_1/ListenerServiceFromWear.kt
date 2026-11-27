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
import com.dmt.gestureproject_1.shared.GestureCodec
import com.dmt.gestureproject_1.shared.GestureProtocol
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService

/** Receives messages from the watch and hands them to [GestureRepository]. */
class ListenerServiceFromWear : WearableListenerService() {

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            GestureProtocol.PATH_CAPTURE_STARTED -> GestureRepository.onCaptureStarted()

            GestureProtocol.PATH_CAPTURE_DATA -> try {
                GestureRepository.onCaptureReceived(GestureCodec.decode(messageEvent.data))
            } catch (e: IllegalArgumentException) {
                // e.g. a watch still running the old text-based app
                Log.w(TAG, "Ignoring malformed gesture payload (${messageEvent.data.size} bytes): ${e.message}")
            }

            else -> Log.w(TAG, "Ignoring message on unknown path ${messageEvent.path}")
        }
    }

    private companion object {
        const val TAG = "ListenerServiceFromWear"
    }
}
