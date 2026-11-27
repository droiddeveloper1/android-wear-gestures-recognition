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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.res.pluralStringResource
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
                var showTemplates by rememberSaveable { mutableStateOf(false) }
                if (showTemplates) {
                    TemplatesScreen(viewModel, onBack = { showTemplates = false })
                } else {
                    GestureScreen(viewModel, onOpenTemplates = { showTemplates = true })
                }
            }
        }
    }

    override fun onDestroy() {
        bleep?.release()
        bleep = null
        super.onDestroy()
    }
}

internal val SHAPES = listOf(
    Constants.SHAPE_TYPE.CIRCLE to R.string.action_circle,
    Constants.SHAPE_TYPE.TRIANGLE to R.string.action_triangle,
    Constants.SHAPE_TYPE.VEE to R.string.action_vee,
    Constants.SHAPE_TYPE.LINE to R.string.action_line,
    Constants.SHAPE_TYPE.SIGMOID to R.string.action_sigmoid,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GestureScreen(viewModel: GestureViewModel, onOpenTemplates: () -> Unit) {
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
                actions = {
                    TextButton(onClick = onOpenTemplates) { Text(stringResource(R.string.templates)) }
                },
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

            MethodSelector(state.method, viewModel::setMethod)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.training), modifier = Modifier.weight(1f))
                Switch(checked = state.training, onCheckedChange = viewModel::setTraining)
            }
            if (state.training) {
                // the shape to record only matters in Training mode, so it is chosen right here
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.record_as), style = MaterialTheme.typography.bodyMedium)
                    ShapeChipRow(selected = state.recordAs, onSelect = { shape -> shape?.let(viewModel::recordAs) })
                }
            }
            Text(text = templateStatus(state), style = MaterialTheme.typography.bodySmall)

            state.classification?.let {
                Text(stringResource(R.string.classification, it.name), style = MaterialTheme.typography.titleLarge)
            }

            if (state.points3D.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_state), textAlign = TextAlign.Center)
                }
            } else {
                Text(stringResource(R.string.plot_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(
                        when {
                            !state.showing2D -> R.string.plot_subtitle_3d
                            state.method == RecognitionMethod.CLASSIC -> R.string.plot_subtitle_2d_classic
                            else -> R.string.plot_subtitle_2d_speed_independent
                        }
                    ) + " · " + stringResource(
                        if (state.method == RecognitionMethod.CLASSIC) R.string.received_samples_classic
                        else R.string.received_samples_speed_independent,
                        state.points3D.size,
                    ),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MethodSelector(method: RecognitionMethod, onSelect: (RecognitionMethod) -> Unit) {
    val options = listOf(
        RecognitionMethod.CLASSIC to R.string.method_classic,
        RecognitionMethod.SPEED_INDEPENDENT to R.string.method_speed_independent,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = method == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(stringResource(label)) }
        }
    }
}

@Composable
private fun templateStatus(state: MobileUiState): String {
    val shape = state.recordAs
    return when {
        state.training && shape != null -> stringResource(R.string.training_as, shape.name)
        state.training -> stringResource(R.string.training_no_shape)
        state.activeTemplates.isEmpty() -> stringResource(R.string.no_active_templates)
        else -> pluralStringResource(
            R.plurals.active_templates,
            state.activeTemplates.size,
            state.activeTemplates.size,
            state.activeTemplates.groupingBy { it.shape }.eachCount().entries.joinToString(", ") { "${it.key.name} ${it.value}" },
        )
    }
}
