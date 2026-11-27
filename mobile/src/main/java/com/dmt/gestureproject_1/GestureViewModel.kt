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
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.dmt.gestureproject_1.shared.GestureCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MobileUiState(
    /** The points the active method analyses (see [GestureAnalysis.points3D]). */
    val points3D: List<Coord3D> = emptyList(),
    /** The 2D outline the descriptors come from; empty until first needed for the current capture. */
    val points2D: List<Coord2D> = emptyList(),
    val showing2D: Boolean = false,
    val classification: Constants.SHAPE_TYPE? = null,
    /** Shape that Training mode records captures as (chosen from the menu). */
    val recordAs: Constants.SHAPE_TYPE? = null,
    val method: RecognitionMethod = RecognitionMethod.CLASSIC,
    /** When on, analysed captures are also added to the recorded templates as [recordAs]. */
    val training: Boolean = false,
    val library: TemplateLibrary = TemplateLibrary(),
    /** One-off message for a snackbar; cleared by [GestureViewModel.messageShown]. */
    val message: String? = null,
) {
    val activeTemplates: List<Template> get() = library.forMethod(method)
}

/**
 * [templates] and [prefs] default to the app's real storage; tests pass their own so they leave the user's
 * recorded templates and settings alone. (@JvmOverloads keeps the one-argument constructor that the default
 * ViewModel factory needs.)
 */
class GestureViewModel @JvmOverloads constructor(
    application: Application,
    private val templates: TemplateStore = TemplateStore(application),
    private val prefs: SharedPreferences = application.getSharedPreferences("settings", Context.MODE_PRIVATE),
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MobileUiState(method = prefs.getString(KEY_METHOD, null)
            ?.let { name -> RecognitionMethod.entries.firstOrNull { it.name == name } } ?: RecognitionMethod.CLASSIC)
    )
    val uiState: StateFlow<MobileUiState> = _uiState.asStateFlow()

    private var lastCapture: GestureCapture? = null
    /** The capture most recently saved as a template, so tapping again can't save the same one twice. */
    private var savedCapture: GestureCapture? = null

    init {
        viewModelScope.launch {
            templates.load()
            templates.library.collect { library -> _uiState.update { it.copy(library = library) } }
        }
        viewModelScope.launch {
            GestureRepository.latestCapture.filterNotNull().collect(::onCapture)
        }
    }

    private fun onCapture(capture: GestureCapture) {
        lastCapture = capture
        showCapture(capture, _uiState.value.method, announceEmpty = true)
    }

    private fun showCapture(capture: GestureCapture, method: RecognitionMethod, announceEmpty: Boolean) {
        val points = GestureAnalysis.points3D(capture, method)
        if (points.isEmpty() && announceEmpty) showMessage(R.string.msg_no_movement)
        _uiState.update { it.copy(points3D = points, points2D = emptyList(), showing2D = false, classification = null) }
    }

    /** Switches between the 3D view and the 2D outline the descriptors are computed from. */
    fun toggleView() {
        val state = _uiState.value
        when {
            state.points3D.isEmpty() -> showMessage(R.string.msg_no_data)
            state.showing2D -> _uiState.update { it.copy(showing2D = false) }
            state.points3D.size < GestureAnalysis.MIN_POINTS -> showMessage(R.string.msg_too_few_points, state.points3D.size)
            else -> viewModelScope.launch {
                val flat = state.points2D.ifEmpty { withContext(Dispatchers.Default) { GestureAnalysis.shape2D(state.points3D, state.method) } }
                _uiState.update { it.copy(points2D = flat, showing2D = true) }
            }
        }
    }

    /**
     * Computes the Elliptic Fourier descriptors of the 2D outline and classifies them against the active
     * method's templates. In Training mode the capture is then added as a template of the chosen shape.
     * Works from either view: the 2D view is shown first if needed.
     */
    fun analyze() {
        val state = _uiState.value
        when {
            state.points3D.isEmpty() -> return showMessage(R.string.msg_no_data)
            state.points3D.size < GestureAnalysis.MIN_POINTS ->
                return showMessage(R.string.msg_too_few_points, state.points3D.size)
            state.training && state.recordAs == null -> return showMessage(R.string.msg_choose_shape)
        }
        viewModelScope.launch {
            val flat = state.points2D.ifEmpty { withContext(Dispatchers.Default) { GestureAnalysis.shape2D(state.points3D, state.method) } }
            _uiState.update { it.copy(points2D = flat, showing2D = true) }
            val descriptors = withContext(Dispatchers.Default) { GestureAnalysis.descriptors(flat) }
            val active = state.activeTemplates
            val classification = if (active.isEmpty()) null
            else withContext(Dispatchers.Default) { GestureAnalysis.classify(descriptors, active) }
            _uiState.update { it.copy(classification = classification) }

            val shape = state.recordAs
            val capture = lastCapture
            if (state.training && shape != null && capture != null && capture === savedCapture) {
                showMessage(R.string.msg_already_saved)
            } else if (state.training && shape != null) {
                try {
                    templates.addRecorded(Template(shape, descriptors, flat))
                    savedCapture = capture
                    val count = templates.library.value.recorded.count { it.shape == shape }
                    showMessage(R.string.msg_template_added, shape.name, count)
                } catch (e: Exception) {
                    Log.e(TAG, "Saving template failed", e)
                    showMessage(R.string.msg_template_failed, e.message ?: e.javaClass.simpleName)
                }
            } else if (active.isEmpty()) {
                showMessage(R.string.msg_no_templates)
            }
        }
    }

    fun setMethod(method: RecognitionMethod) {
        if (method == _uiState.value.method) return
        prefs.edit { putString(KEY_METHOD, method.name) }
        // Training records speed-independent templates, so it only makes sense with that method
        _uiState.update { it.copy(method = method, training = it.training && method == RecognitionMethod.SPEED_INDEPENDENT) }
        lastCapture?.let { showCapture(it, method, announceEmpty = false) }
    }

    fun setTraining(on: Boolean) {
        if (on) setMethod(RecognitionMethod.SPEED_INDEPENDENT)
        _uiState.update { it.copy(training = on) }
        if (on && _uiState.value.recordAs == null) showMessage(R.string.msg_choose_shape)
    }

    fun recordAs(shape: Constants.SHAPE_TYPE) {
        _uiState.update { it.copy(recordAs = shape) }
    }

    fun deleteRecorded(index: Int) {
        viewModelScope.launch {
            runCatching { templates.deleteRecorded(index) }.onFailure { failed(it) }
        }
    }

    /** Deletes all recorded templates, or only those of [shape]. */
    fun deleteAllRecorded(shape: Constants.SHAPE_TYPE? = null) {
        viewModelScope.launch {
            runCatching { templates.deleteAllRecorded(shape) }.onFailure { failed(it) }
        }
    }

    fun exportRecorded() {
        viewModelScope.launch {
            runCatching { templates.exportRecorded() }
                .onSuccess { showMessage(R.string.msg_exported, it.absolutePath) }
                .onFailure { failed(it) }
        }
    }

    fun messageShown() {
        _uiState.update { it.copy(message = null) }
    }

    private fun failed(e: Throwable) {
        Log.e(TAG, "Template operation failed", e)
        showMessage(R.string.msg_template_failed, e.message ?: e.javaClass.simpleName)
    }

    private fun showMessage(@StringRes id: Int, vararg args: Any) {
        val text = getApplication<Application>().getString(id, *args)
        _uiState.update { it.copy(message = text) }
    }

    private companion object {
        const val TAG = "GestureViewModel"
        const val KEY_METHOD = "recognition_method"
    }
}
