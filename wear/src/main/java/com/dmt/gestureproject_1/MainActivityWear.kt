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

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text

class MainActivityWear : ComponentActivity() {

    private val viewModel: WearViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WearApp(viewModel) }
    }

    override fun onStop() {
        viewModel.cancelCapture()   // never leave the sensors running when the app isn't visible
        super.onStop()
    }
}

@Composable
fun WearApp(viewModel: WearViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()

    // keep the screen (and so the activity and its sensors) alive for the whole capture
    val view = LocalView.current
    val recording = status == CaptureStatus.Recording
    DisposableEffect(recording) {
        view.keepScreenOn = recording
        onDispose { view.keepScreenOn = false }
    }

    MaterialTheme {
        AppScaffold {
            ScreenScaffold { contentPadding ->
                Column(
                    modifier = Modifier.fillMaxSize().padding(contentPadding).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text = statusText(status), textAlign = TextAlign.Center)
                    Button(
                        onClick = viewModel::captureAndSend,
                        enabled = !status.isBusy,
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text(stringResource(R.string.send_data))
                    }
                }
            }
        }
    }
}

@Composable
private fun statusText(status: CaptureStatus): String = when (status) {
    CaptureStatus.Ready -> stringResource(R.string.status_ready)
    CaptureStatus.FindingPhone -> stringResource(R.string.status_finding_phone)
    CaptureStatus.Recording -> stringResource(R.string.status_recording)
    CaptureStatus.Sending -> stringResource(R.string.status_sending)
    is CaptureStatus.Sent -> stringResource(R.string.status_sent, status.accelerometerSamples)
    CaptureStatus.NoPhone -> stringResource(R.string.status_no_phone)
    CaptureStatus.NoSensorData -> stringResource(R.string.status_no_sensor)
    is CaptureStatus.Failed -> stringResource(R.string.status_failed, status.reason)
}
