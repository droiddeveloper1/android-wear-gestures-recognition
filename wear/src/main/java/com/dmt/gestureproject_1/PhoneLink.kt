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

import android.content.Context
import com.dmt.gestureproject_1.shared.GestureProtocol
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** Finds the phone running the companion app and sends messages to it (replaces GoogleApiClient/MessageApi). */
class PhoneLink(context: Context) {

    private val capabilityClient = Wearable.getCapabilityClient(context)
    private val messageClient = Wearable.getMessageClient(context)

    /**
     * Returns a reachable node that has the phone app installed, preferring one connected directly,
     * or null if there is none. (The old code used whichever connected node happened to be listed last.)
     */
    suspend fun findPhone(): Node? {
        val nodes = capabilityClient
            .getCapability(GestureProtocol.CAPABILITY_GESTURE_RECEIVER, CapabilityClient.FILTER_REACHABLE)
            .await()
            .nodes
        return nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull()
    }

    suspend fun send(node: Node, path: String, payload: ByteArray = ByteArray(0)) {
        messageClient.sendMessage(node.id, path, payload).await()
    }
}
