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

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Scatter plot of a gesture path (replaces the closed-source OrsonCharts library).
 *
 * [points] are {x, y, z}; they are centred before drawing. With [threeD] the plot is an orthographic
 * projection you can rotate by dragging; otherwise x/y are drawn flat. Pinch zooms in both modes.
 * Points are joined in capture order, so the direction of the gesture is visible.
 */
@Composable
fun ScatterPlot(
    points: List<DoubleArray>,
    threeD: Boolean,
    axisLabels: List<String>,
    modifier: Modifier = Modifier,
) {
    var yaw by remember { mutableFloatStateOf(0.6f) }
    var pitch by remember { mutableFloatStateOf(-0.4f) }
    var zoom by remember(points) { mutableFloatStateOf(1f) }

    val centred = remember(points) {
        val mean = DoubleArray(3)
        points.forEach { p -> for (i in 0..2) mean[i] += p[i] / points.size }
        points.map { p -> DoubleArray(3) { i -> p[i] - mean[i] } }
    }
    val maxRadius = remember(centred) {
        centred.maxOfOrNull { sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]) }?.coerceAtLeast(1e-9) ?: 1.0
    }

    val textMeasurer = rememberTextMeasurer()
    val pointColor = MaterialTheme.colorScheme.primary
    val pathColor = pointColor.copy(alpha = 0.5f)
    val axisColor = MaterialTheme.colorScheme.outline
    val labelStyle = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(threeD) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(0.2f, 10f)
                    if (threeD) {
                        yaw += pan.x * 0.01f
                        pitch += pan.y * 0.01f
                    }
                }
            }
    ) {
        if (centred.isEmpty()) return@Canvas

        fun project(p: DoubleArray): Offset {
            if (!threeD) return Offset(p[0].toFloat(), p[1].toFloat())
            val cy = cos(yaw.toDouble()); val sy = sin(yaw.toDouble())
            val cp = cos(pitch.toDouble()); val sp = sin(pitch.toDouble())
            val x1 = cy * p[0] + sy * p[2]
            val z1 = -sy * p[0] + cy * p[2]
            val y1 = cp * p[1] - sp * z1
            return Offset(x1.toFloat(), y1.toFloat())
        }

        val pad = 16.dp.toPx()
        val centre = Offset(size.width / 2f, size.height / 2f)
        val scale = ((min(size.width, size.height) / 2f - pad) / maxRadius).toFloat() * zoom
        fun toScreen(p: DoubleArray): Offset { val q = project(p); return Offset(centre.x + q.x * scale, centre.y - q.y * scale) }

        // axes through the centroid
        val axisEnds = listOf(doubleArrayOf(maxRadius, 0.0, 0.0), doubleArrayOf(0.0, maxRadius, 0.0), doubleArrayOf(0.0, 0.0, maxRadius))
        val axisCount = if (threeD) 3 else 2
        for (i in 0 until axisCount) {
            val end = toScreen(axisEnds[i])
            drawLine(axisColor, centre, end, strokeWidth = 1.dp.toPx())
            drawText(textMeasurer, axisLabels.getOrElse(i) { "" }, end + Offset(4.dp.toPx(), 0f), labelStyle)
        }

        // path in capture order, then the points on top
        val screen = centred.map(::toScreen)
        for (i in 1 until screen.size) drawLine(pathColor, screen[i - 1], screen[i], strokeWidth = 1.5.dp.toPx())
        screen.forEach { drawCircle(pointColor, radius = 3.dp.toPx(), center = it) }
    }
}
