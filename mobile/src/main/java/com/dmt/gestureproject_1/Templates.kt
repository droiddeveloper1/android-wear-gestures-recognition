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

/**
 * How a capture is turned into descriptors. Templates only match captures processed the same way, so each
 * template file records its method and only templates of the active method are compared.
 */
enum class RecognitionMethod {
    /** The original pipeline: noise-filtered samples in time order (used by the 2015 built-in templates). */
    CLASSIC,

    /** Samples resampled to equal spacing along the path, so uneven drawing speed doesn't change the result. */
    SPEED_INDEPENDENT,
}

/** One recorded example of a shape. [outline] is the 2D shape it came from (empty for the 2015 templates). */
data class Template(
    val shape: Constants.SHAPE_TYPE,
    val descriptors: List<List<Double>>,
    val outline: List<Coord2D> = emptyList(),
)

data class TemplateFile(val method: RecognitionMethod, val templates: List<Template>)

/**
 * Plain-text template files:
 * ```
 * # comment
 * method: SPEED_INDEPENDENT
 *
 * CIRCLE:
 * ax,ay,bx,by        (one line per harmonic; harmonic 0 is the centroid term)
 * ...
 * points: x,y;x,y;...   (optional 2D outline)
 * ```
 * Without a method line the file is [RecognitionMethod.CLASSIC], so the descriptor files written by earlier
 * versions of the app can be read too. Templates labelled with an unknown shape (e.g. UNSELECTED) are skipped.
 */
object TemplateFormat {

    fun parse(text: String): TemplateFile {
        var method = RecognitionMethod.CLASSIC
        val templates = mutableListOf<Template>()
        var shape: Constants.SHAPE_TYPE? = null
        var skipping = false
        var rows = mutableListOf<List<Double>>()
        var outline = emptyList<Coord2D>()

        fun flush() {
            val s = shape
            if (s != null && rows.isNotEmpty()) templates += Template(s, rows.toList(), outline)
            shape = null; skipping = false; rows = mutableListOf(); outline = emptyList()
        }

        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            fun fail(why: String): Nothing = throw IllegalArgumentException("line ${index + 1}: $why")
            when {
                line.isEmpty() || line.startsWith("#") -> Unit
                line.startsWith("method:") -> {
                    val name = line.removePrefix("method:").trim()
                    method = RecognitionMethod.entries.firstOrNull { it.name == name } ?: fail("unknown method '$name'")
                }
                line.startsWith("points:") -> {
                    if (shape == null && !skipping) fail("points without a shape")
                    outline = line.removePrefix("points:").trim().split(';').filter { it.isNotBlank() }.map { pair ->
                        val xy = pair.split(',').map { it.trim().toDoubleOrNull() ?: fail("bad point '$pair'") }
                        if (xy.size != 2) fail("bad point '$pair'")
                        Coord2D(xy[0], xy[1])
                    }
                }
                line.endsWith(":") -> {
                    flush()
                    val name = line.removeSuffix(":").trim()
                    val known = Constants.SHAPE_TYPE.entries.firstOrNull { it.name == name && it != Constants.SHAPE_TYPE.UNKNOWN }
                    if (known == null) skipping = true else shape = known
                }
                else -> {
                    if (shape == null && !skipping) fail("values without a shape")
                    val values = line.split(',').map { it.trim().toDoubleOrNull() ?: fail("bad number in '$line'") }
                    if (values.size != 4) fail("expected 4 values, got ${values.size}")
                    if (!skipping) rows += values
                }
            }
        }
        flush()
        return TemplateFile(method, templates)
    }

    fun format(file: TemplateFile, header: String? = null): String = buildString {
        header?.lines()?.forEach { append("# ").append(it).append('\n') }
        append("method: ").append(file.method.name).append("\n")
        file.templates.forEach { t ->
            append('\n').append(t.shape.name).append(":\n")
            t.descriptors.forEach { row -> append(row.joinToString(",")).append('\n') }
            if (t.outline.isNotEmpty()) {
                append("points: ").append(t.outline.joinToString(";") { "${it.a},${it.b}" }).append('\n')
            }
        }
    }
}

/** All templates available to the classifier. */
data class TemplateLibrary(
    /** Shipped with the app (assets/templates), by method. */
    val builtIn: Map<RecognitionMethod, List<Template>> = emptyMap(),
    /** Recorded on this phone in Training mode (always [RecognitionMethod.SPEED_INDEPENDENT]). */
    val recorded: List<Template> = emptyList(),
) {
    fun forMethod(method: RecognitionMethod): List<Template> =
        builtIn[method].orEmpty() + if (method == RecognitionMethod.SPEED_INDEPENDENT) recorded else emptyList()
}
