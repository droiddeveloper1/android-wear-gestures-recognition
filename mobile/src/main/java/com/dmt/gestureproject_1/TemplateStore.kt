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
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Loads the built-in templates (every `*.txt` in assets/templates, grouped by the method each file declares)
 * and keeps the templates recorded on this phone in the app's private storage.
 *
 * [recordedDir] and [exportDir] default to the app's real locations; tests pass temporary directories so
 * they never touch the user's recorded templates.
 */
class TemplateStore(
    context: Context,
    recordedDir: File = context.applicationContext.filesDir,
    private val exportDir: File? = null,
) {

    private val appContext = context.applicationContext
    private val recordedFile = File(recordedDir, RECORDED_FILE)
    private val writeLock = Mutex()

    private val _library = MutableStateFlow(TemplateLibrary())
    val library: StateFlow<TemplateLibrary> = _library.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        val builtIn = appContext.assets.list(ASSET_DIR).orEmpty().filter { it.endsWith(".txt") }.mapNotNull { name ->
            try {
                appContext.assets.open("$ASSET_DIR/$name").bufferedReader().use { TemplateFormat.parse(it.readText()) }
            } catch (e: Exception) {
                Log.e(TAG, "Skipping bad template asset $name", e)
                null
            }
        }.groupBy({ it.method }, { it.templates }).mapValues { (_, lists) -> lists.flatten() }

        val recorded = try {
            if (recordedFile.exists()) TemplateFormat.parse(recordedFile.readText()).templates else emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Could not read recorded templates", e)
            emptyList()
        }
        _library.value = TemplateLibrary(builtIn, recorded)
    }

    suspend fun addRecorded(template: Template) = updateRecorded { it + template }

    suspend fun deleteRecorded(index: Int) = updateRecorded { list -> list.filterIndexed { i, _ -> i != index } }

    /** Deletes every recorded template, or only those of [shape]. */
    suspend fun deleteAllRecorded(shape: Constants.SHAPE_TYPE? = null) =
        updateRecorded { list -> if (shape == null) emptyList() else list.filter { it.shape != shape } }

    /**
     * Writes the recorded templates to GESTURES/speed_independent_templates.txt in the app's external files
     * directory (readable over USB/adb). Copying that file into mobile/src/main/assets/templates/ makes them
     * built-in templates of the next build.
     */
    suspend fun exportRecorded(): File = withContext(Dispatchers.IO) {
        val dir = exportDir ?: File(appContext.getExternalFilesDir(null), EXPORT_DIR)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("cannot create $dir")
        File(dir, EXPORT_FILE).also { it.writeText(formatRecorded(_library.value.recorded)) }
    }

    private suspend fun updateRecorded(change: (List<Template>) -> List<Template>) = writeLock.withLock {
        val updated = change(_library.value.recorded)
        withContext(Dispatchers.IO) {
            // write a temporary file and rename it, so a crash mid-write can't corrupt the recorded set
            val tmp = File(recordedFile.parentFile, "$RECORDED_FILE.tmp")
            tmp.writeText(formatRecorded(updated))
            if (!tmp.renameTo(recordedFile)) {
                recordedFile.delete()
                if (!tmp.renameTo(recordedFile)) throw IOException("cannot replace $recordedFile")
            }
        }
        _library.update { it.copy(recorded = updated) }
    }

    private fun formatRecorded(templates: List<Template>) = TemplateFormat.format(
        TemplateFile(RecognitionMethod.SPEED_INDEPENDENT, templates),
        header = "Gesture templates recorded on the phone (Training mode).",
    )

    internal companion object {
        private const val TAG = "TemplateStore"
        private const val ASSET_DIR = "templates"
        const val RECORDED_FILE = "recorded_templates.txt"
        private const val EXPORT_DIR = "GESTURES"
        const val EXPORT_FILE = "speed_independent_templates.txt"
    }
}
