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

package com.dmt.gestureproject_1.shared

/** Constants shared by the watch (sender) and the phone (receiver). */
object GestureProtocol {
    /** Capability the phone app advertises (res/values/wear.xml); the watch looks it up to find the phone. */
    const val CAPABILITY_GESTURE_RECEIVER = "gesture_receiver"

    /** Every message path starts with this; the phone's listener service filters on it. */
    const val PATH_PREFIX = "/gesture"

    /** Sent when the watch starts recording (no payload). The phone plays a bleep. */
    const val PATH_CAPTURE_STARTED = "/gesture/started"

    /** Sent when recording ends; the payload is a [GestureCodec]-encoded [GestureCapture]. */
    const val PATH_CAPTURE_DATA = "/gesture/data"

    /** Length of one capture. The templates in Constants.java were recorded with this window. */
    const val CAPTURE_WINDOW_MS = 750L

    /** Sensor sampling period: 10 ms = 100 Hz. */
    const val SAMPLING_PERIOD_US = 10_000
}
