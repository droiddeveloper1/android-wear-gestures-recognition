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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text

class MainActivityWear : ComponentActivity() {

    private val viewModel: WearViewModel by viewModels { WearViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WearApp(viewModel) }
    }

    override fun onStop() {
        viewModel.stopAll()   // never leave the sensors running when the app isn't visible
        super.onStop()
    }
}

@Composable
fun WearApp(viewModel: WearViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val view = LocalView.current
    DisposableEffect(state.keepScreenOn) {
        view.keepScreenOn = state.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    MaterialTheme {
        AppScaffold {
            val listState = rememberScalingLazyListState()
            ScreenScaffold(scrollState = listState) { contentPadding ->
                ScalingLazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxWidth()) {
                    if (state.autoDetect) {
                        item {
                            Text(
                                text = state.detectorState?.let { phaseText(it) } ?: statusText(state.status),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (state.detectorState != null && state.status != CaptureStatus.Ready) {
                            item { Text(statusText(state.status), textAlign = TextAlign.Center) }
                        }
                    } else {
                        item { Text(statusText(state.status), textAlign = TextAlign.Center) }
                        item {
                            Button(onClick = viewModel::captureAndSend, enabled = !state.status.isBusy) {
                                Text(stringResource(R.string.send_data))
                            }
                        }
                    }
                    item {
                        SwitchButton(
                            checked = state.autoDetect,
                            onCheckedChange = viewModel::setAutoDetect,
                            enabled = !state.status.isBusy || state.autoDetect,
                            label = { Text(stringResource(R.string.auto_detect)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        SwitchButton(
                            checked = state.flickToArm,
                            onCheckedChange = viewModel::setFlickToArm,
                            label = { Text(stringResource(R.string.flick_to_arm)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun phaseText(phase: MotionGestureDetector.State): String = when (phase) {
    MotionGestureDetector.State.WAITING_FOR_FLICK -> stringResource(R.string.phase_waiting_for_flick)
    MotionGestureDetector.State.SETTLING -> stringResource(R.string.phase_settling)
    MotionGestureDetector.State.READY -> stringResource(R.string.phase_ready)
    MotionGestureDetector.State.RECORDING -> stringResource(R.string.status_recording)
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
    CaptureStatus.NoMotionSensor -> stringResource(R.string.status_no_motion_sensor)
    is CaptureStatus.Discarded -> stringResource(
        if (status.reason == MotionGestureDetector.Reason.TOO_SHORT) R.string.status_too_short else R.string.status_too_long
    )
    is CaptureStatus.Failed -> stringResource(R.string.status_failed, status.reason)
}
