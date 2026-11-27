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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Lists the built-in template counts and the templates recorded on this phone, filtered by shape, with delete
 * and export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(viewModel: GestureViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmDeleteAll by remember { mutableStateOf(false) }
    // null = all shapes; saved as a name so it survives rotation
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = filterName?.let { Constants.SHAPE_TYPE.valueOf(it) }

    BackHandler(onBack = onBack)
    LaunchedEffect(state.message) {
        state.message?.let {
            viewModel.messageShown()
            scope.launch { snackbarHostState.showSnackbar(it) }
        }
    }

    val recorded = state.library.recorded
    val recordedCounts = remember(recorded) { recorded.groupingBy { it.shape }.eachCount() }
    // number each recorded template within its shape (CIRCLE #1, #2, ...), keeping its index in the full list
    val numbered = remember(recorded) {
        val seen = mutableMapOf<Constants.SHAPE_TYPE, Int>()
        recorded.mapIndexed { index, t -> Triple(index, t, seen.merge(t.shape, 1, Int::plus)!!) }
    }
    val shown = if (filter == null) numbered else numbered.filter { it.second.shape == filter }
    val shapeName = filter?.let { shapeLabel(it) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.templates)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(
                        R.string.builtin_counts,
                        state.library.builtIn[RecognitionMethod.CLASSIC].orEmpty().size,
                        state.library.builtIn[RecognitionMethod.SPEED_INDEPENDENT].orEmpty().size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                Text(stringResource(R.string.recorded_title, recorded.size), style = MaterialTheme.typography.titleMedium)
            }
            item {
                ShapeChipRow(
                    selected = filter,
                    onSelect = { filterName = it?.name },
                    allLabel = stringResource(R.string.filter_all) + " (${recorded.size})",
                    counts = recordedCounts,
                )
            }
            if (filter != null) {
                item {
                    Text(
                        stringResource(R.string.builtin_for_shape, shapeName!!,
                            state.library.builtIn[RecognitionMethod.CLASSIC].orEmpty().count { it.shape == filter }),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (filter == null) stringResource(R.string.recorded_none) else stringResource(R.string.recorded_none_shape, shapeName!!),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::exportRecorded) { Text(stringResource(R.string.export_all)) }
                        OutlinedButton(onClick = { confirmDeleteAll = true }) {
                            Text(if (filter == null) stringResource(R.string.delete_all) else stringResource(R.string.delete_all_shape, shapeName!!))
                        }
                    }
                }
                items(shown, key = { it.first }) { (index, template, number) ->
                    HorizontalDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) {
                        Outline(template.outline, Modifier.size(56.dp))
                        Text(stringResource(R.string.template_item, template.shape.name, number), modifier = Modifier.weight(1f))
                        TextButton(onClick = { viewModel.deleteRecorded(index) }) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            text = {
                Text(
                    if (filter == null) stringResource(R.string.delete_all_confirm, recorded.size)
                    else stringResource(R.string.delete_shape_confirm, shown.size, shapeName!!)
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDeleteAll = false; viewModel.deleteAllRecorded(filter) }) {
                    Text(if (filter == null) stringResource(R.string.delete_all) else stringResource(R.string.delete_all_shape, shapeName!!))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Small drawing of a template's 2D outline, closed as the descriptors see it. */
@Composable
private fun Outline(points: List<Coord2D>, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val minX = points.minOf { it.a }; val maxX = points.maxOf { it.a }
        val minY = points.minOf { it.b }; val maxY = points.maxOf { it.b }
        val span = max(maxX - minX, maxY - minY).takeIf { it > 0 } ?: 1.0
        val scale = (size.minDimension * 0.9f / span).toFloat()
        val cx = ((minX + maxX) / 2).toFloat(); val cy = ((minY + maxY) / 2).toFloat()
        fun at(p: Coord2D) = Offset(center.x + (p.a.toFloat() - cx) * scale, center.y - (p.b.toFloat() - cy) * scale)
        (points + points.first()).zipWithNext { a, b -> drawLine(color, at(a), at(b), strokeWidth = 1.5.dp.toPx()) }
    }
}

@Composable
private fun shapeLabel(shape: Constants.SHAPE_TYPE): String =
    SHAPES.firstOrNull { it.first == shape }?.let { stringResource(it.second) } ?: shape.name

/**
 * One chip per shape, single choice. With [allLabel], a first chip selects all shapes (null). With [counts],
 * each chip shows its count, including 0.
 */
@Composable
internal fun ShapeChipRow(
    selected: Constants.SHAPE_TYPE?,
    onSelect: (Constants.SHAPE_TYPE?) -> Unit,
    modifier: Modifier = Modifier,
    allLabel: String? = null,
    counts: Map<Constants.SHAPE_TYPE, Int>? = null,
) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (allLabel != null) {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(allLabel) })
        }
        SHAPES.forEach { (shape, label) ->
            FilterChip(
                selected = selected == shape,
                onClick = { onSelect(shape) },
                label = { Text(stringResource(label) + (counts?.let { " (${it[shape] ?: 0})" } ?: "")) },
            )
        }
    }
}
