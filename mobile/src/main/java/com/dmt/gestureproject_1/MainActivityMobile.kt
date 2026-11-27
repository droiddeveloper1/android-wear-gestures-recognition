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

import android.media.MediaPlayer
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

class MainActivityMobile : ComponentActivity() {

    private val viewModel: GestureViewModel by viewModels()
    private var bleep: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        bleep = MediaPlayer.create(this, R.raw.bleep1)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // audio click when the watch starts measuring
                GestureRepository.captureStarted.collect {
                    bleep?.run { seekTo(0); start() }
                }
            }
        }

        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                GestureScreen(viewModel)
            }
        }
    }

    override fun onDestroy() {
        bleep?.release()
        bleep = null
        super.onDestroy()
    }
}

private val SHAPES = listOf(
    Constants.SHAPE_TYPE.CIRCLE to R.string.action_circle,
    Constants.SHAPE_TYPE.SQUARE to R.string.action_square,
    Constants.SHAPE_TYPE.TRIANGLE to R.string.action_triangle,
    Constants.SHAPE_TYPE.VEE to R.string.action_vee,
    Constants.SHAPE_TYPE.LINE to R.string.action_line,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GestureScreen(viewModel: GestureViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val scope = rememberCoroutineScope()
    LaunchedEffect(state.message) {
        state.message?.let {
            // clear at once so the same message posted again (e.g. a second tap) is shown again; the snackbar
            // runs in the screen's scope because clearing the message restarts (and would cancel) this effect
            viewModel.messageShown()
            scope.launch { snackbarHostState.showSnackbar(it) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = { RecordAsMenu(onSelect = viewModel::recordAs) },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = viewModel::toggleView, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.toggle_view), textAlign = TextAlign.Center)
                }
                Button(onClick = viewModel::analyze, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.analyze), textAlign = TextAlign.Center)
                }
            }

            state.classification?.let {
                Text(stringResource(R.string.classification, it.name), style = MaterialTheme.typography.titleLarge)
            }
            Text(
                text = state.recordAs?.let { stringResource(R.string.record_as_label, it.name) } ?: stringResource(R.string.record_as_none),
                style = MaterialTheme.typography.bodySmall,
            )

            if (state.points3D.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_state), textAlign = TextAlign.Center)
                }
            } else {
                Text(stringResource(R.string.plot_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(if (state.showing2D) R.string.plot_subtitle_2d else R.string.plot_subtitle_3d) +
                        " · " + stringResource(R.string.received_samples, state.points3D.size),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (state.showing2D) {
                    ScatterPlot(
                        points = state.points2D.map { doubleArrayOf(it.a, it.b, 0.0) },
                        threeD = false,
                        axisLabels = listOf("PC1", "PC2"),
                    )
                } else {
                    ScatterPlot(
                        points = state.points3D.map { doubleArrayOf(it.x, it.y, it.z) },
                        threeD = true,
                        axisLabels = listOf("X (m/s²)", "Y (m/s²)", "Z (m/s²)"),
                    )
                }
            }
        }
    }
}

/** Overflow menu choosing the label for saved descriptors (the old options menu). */
@Composable
private fun RecordAsMenu(onSelect: (Constants.SHAPE_TYPE) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(painterResource(android.R.drawable.ic_menu_more), contentDescription = stringResource(R.string.record_as_menu))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.record_as_menu)) }, onClick = {}, enabled = false)
            SHAPES.forEach { (shape, label) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    onClick = { onSelect(shape); expanded = false },
                )
            }
        }
    }
}
