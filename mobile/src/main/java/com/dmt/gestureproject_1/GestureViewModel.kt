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

import android.app.Application
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dmt.gestureproject_1.shared.Channel
import com.dmt.gestureproject_1.shared.GestureCapture
import com.dmt.gestureproject_1.shared.LegacyGestureFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class MobileUiState(
    /** Classifier input: the accelerometer readings that pass the legacy noise filter. */
    val points3D: List<Coord3D> = emptyList(),
    /** [points3D] after PCA; empty until the 2D view is first shown for the current capture. */
    val points2D: List<Coord2D> = emptyList(),
    val showing2D: Boolean = false,
    val classification: Constants.SHAPE_TYPE? = null,
    /** Label written with saved descriptors (chosen from the menu); null = unlabelled. */
    val recordAs: Constants.SHAPE_TYPE? = null,
    /** One-off message for a snackbar; cleared by [GestureViewModel.messageShown]. */
    val message: String? = null,
)

class GestureViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MobileUiState())
    val uiState: StateFlow<MobileUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            GestureRepository.latestCapture.filterNotNull().collect(::onCapture)
        }
    }

    private fun onCapture(capture: GestureCapture) {
        // The classifier sees the same input the templates were recorded from: the raw accelerometer
        // readings selected by the original watch app's noise filter. The other channels are kept in the
        // capture for future use.
        val points = LegacyGestureFilter.select(capture.samples(Channel.ACCELEROMETER))
            .map { Coord3D(it[0].toDouble(), it[1].toDouble(), it[2].toDouble()) }
        if (points.isEmpty()) {
            showMessage(R.string.msg_no_movement)
            return
        }
        _uiState.update { it.copy(points3D = points, points2D = emptyList(), showing2D = false, classification = null) }
    }

    /** Switches between the raw 3D view and the PCA-flattened 2D view. */
    fun toggleView() {
        val state = _uiState.value
        when {
            state.points3D.isEmpty() -> showMessage(R.string.msg_no_data)
            state.showing2D -> _uiState.update { it.copy(showing2D = false) }
            state.points3D.size < GestureAnalysis.MIN_POINTS -> showMessage(R.string.msg_too_few_points, state.points3D.size)
            else -> {
                val flat = state.points2D.ifEmpty { GestureAnalysis.flattenTo2D(state.points3D) }
                _uiState.update { it.copy(points2D = flat, showing2D = true) }
            }
        }
    }

    /**
     * Computes the Elliptic Fourier descriptors of the 2D shape, classifies it and appends them to the file.
     * Works from either view: the capture is flattened (and the 2D view shown) first if needed.
     */
    fun analyze() {
        val state = _uiState.value
        when {
            state.points3D.isEmpty() -> return showMessage(R.string.msg_no_data)
            state.points3D.size < GestureAnalysis.MIN_POINTS ->
                return showMessage(R.string.msg_too_few_points, state.points3D.size)
        }
        viewModelScope.launch {
            val flat = state.points2D.ifEmpty { withContext(Dispatchers.Default) { GestureAnalysis.flattenTo2D(state.points3D) } }
            _uiState.update { it.copy(points2D = flat, showing2D = true) }
            val descriptors = withContext(Dispatchers.Default) { GestureAnalysis.descriptors(flat) }
            val classification = withContext(Dispatchers.Default) { GestureAnalysis.classify(descriptors) }
            _uiState.update { it.copy(classification = classification) }
            saveDescriptors(state.recordAs, descriptors)
        }
    }

    fun recordAs(shape: Constants.SHAPE_TYPE) {
        _uiState.update { it.copy(recordAs = shape) }
    }

    fun messageShown() {
        _uiState.update { it.copy(message = null) }
    }

    /**
     * Appends the descriptors to GESTURES/<SHAPE>_ShapeAnalysis_harmonics.txt in the app's external files
     * directory (Android/data/com.dmt.gestureproject_1/files/), labelled with the shape chosen in the menu.
     */
    private suspend fun saveDescriptors(shape: Constants.SHAPE_TYPE?, descriptors: List<List<Double>>) {
        val label = shape?.name ?: "UNSELECTED"
        val fileName = if (shape != null) "${shape.name}_ShapeAnalysis_harmonics.txt" else "unselectedShape.txt"
        try {
            val file = withContext(Dispatchers.IO) {
                val dir = File(getApplication<Application>().getExternalFilesDir(null), "GESTURES")
                if (!dir.exists() && !dir.mkdirs()) throw IOException("cannot create $dir")
                File(dir, fileName).also { it.appendText(GestureAnalysis.formatForFile(label, descriptors)) }
            }
            showMessage(R.string.msg_saved, file.name)
        } catch (e: IOException) {
            Log.e("GestureViewModel", "File write failed", e)
            showMessage(R.string.msg_save_failed, e.message ?: "")
        }
    }

    private fun showMessage(@StringRes id: Int, vararg args: Any) {
        val text = getApplication<Application>().getString(id, *args)
        _uiState.update { it.copy(message = text) }
    }
}
