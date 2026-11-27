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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Scatter plot of a gesture path (replaces the closed-source OrsonCharts library).
 *
 * [points] are {x, y, z}. With [threeD] the plot is an orthographic view of a gridded bounding box that you
 * rotate by dragging; otherwise x/y are drawn on a framed 2D grid. Pinch zooms in both modes.
 * Grid lines sit at round values of the original (un-centred) data and are labelled with them. Every axis
 * uses the same scale, so the gesture's shape isn't distorted.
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

    val mean = remember(points) {
        DoubleArray(3).also { m -> points.forEach { p -> for (i in 0..2) m[i] += p[i] / points.size } }
    }
    val centred = remember(points) { points.map { p -> DoubleArray(3) { i -> p[i] - mean[i] } } }
    val maxRadius = remember(centred) {
        centred.maxOfOrNull { sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]) }?.coerceAtLeast(1e-9) ?: 1.0
    }

    val textMeasurer = rememberTextMeasurer()
    val colors = PlotColors(
        point = MaterialTheme.colorScheme.primary,
        path = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
        frame = MaterialTheme.colorScheme.outline,
        grid = MaterialTheme.colorScheme.outlineVariant,
    )
    val tickStyle = TextStyle(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
    val titleStyle = tickStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium)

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
        val labels = Labels(textMeasurer, tickStyle, titleStyle, axisLabels)
        if (threeD) {
            draw3D(centred, mean, maxRadius, zoom, yaw, pitch, colors, labels)
        } else {
            draw2D(centred, mean, maxRadius, zoom, colors, labels)
        }
    }
}

private class PlotColors(val point: Color, val path: Color, val frame: Color, val grid: Color)

private class Labels(
    val measurer: TextMeasurer,
    val tick: TextStyle,
    val title: TextStyle,
    val axisTitles: List<String>,
)

/** Framed x/y chart: grid at round values, tick labels on the left and bottom, axis titles outside. */
private fun DrawScope.draw2D(
    centred: List<DoubleArray>,
    mean: DoubleArray,
    maxRadius: Double,
    zoom: Float,
    colors: PlotColors,
    labels: Labels,
) {
    val tickHeight = labels.measurer.measure("0", labels.tick).size.height
    val titleHeight = labels.measurer.measure("X", labels.title).size.height
    val plot = Rect(
        left = 48.dp.toPx(),
        top = titleHeight + 8.dp.toPx(),
        right = size.width - 8.dp.toPx(),
        bottom = size.height - tickHeight - titleHeight - 12.dp.toPx(),
    )
    if (plot.width <= 0f || plot.height <= 0f) return

    val scale = ((min(plot.width, plot.height) / 2f - 12.dp.toPx()) / maxRadius).toFloat() * zoom
    // screen position of an original-coordinate value on each axis
    fun sx(value: Double) = plot.center.x + ((value - mean[0]) * scale).toFloat()
    fun sy(value: Double) = plot.center.y - ((value - mean[1]) * scale).toFloat()

    val xMin = mean[0] + (plot.left - plot.center.x) / scale
    val xMax = mean[0] + (plot.right - plot.center.x) / scale
    val yMin = mean[1] - (plot.bottom - plot.center.y) / scale
    val yMax = mean[1] - (plot.top - plot.center.y) / scale
    val step = niceStep(min(xMax - xMin, yMax - yMin) / 5)
    val gap = 4.dp.toPx()

    for (v in ticks(xMin, xMax, step)) {
        val x = sx(v)
        drawLine(colors.grid, Offset(x, plot.top), Offset(x, plot.bottom), strokeWidth = 1f)
        val text = labels.measurer.measure(formatTick(v, step), labels.tick)
        drawText(text, topLeft = Offset(x - text.size.width / 2f, plot.bottom + gap))
    }
    for (v in ticks(yMin, yMax, step)) {
        val y = sy(v)
        drawLine(colors.grid, Offset(plot.left, y), Offset(plot.right, y), strokeWidth = 1f)
        val text = labels.measurer.measure(formatTick(v, step), labels.tick)
        drawText(text, topLeft = Offset(plot.left - gap - text.size.width, y - text.size.height / 2f))
    }
    drawRect(colors.frame, topLeft = plot.topLeft, size = plot.size, style = Stroke(1.dp.toPx()))

    val xTitle = labels.measurer.measure(labels.axisTitles.getOrElse(0) { "" }, labels.title)
    drawText(xTitle, topLeft = Offset(plot.center.x - xTitle.size.width / 2f, size.height - xTitle.size.height))
    val yTitle = labels.measurer.measure(labels.axisTitles.getOrElse(1) { "" }, labels.title)
    drawText(yTitle, topLeft = Offset(0f, 0f))

    clipRect(plot.left, plot.top, plot.right, plot.bottom) {
        val screen = centred.map { Offset(plot.center.x + (it[0] * scale).toFloat(), plot.center.y - (it[1] * scale).toFloat()) }
        drawPathAndPoints(screen, colors)
    }
}

/**
 * Orthographic 3D view inside a cube around the data. The three faces furthest from the viewer carry a
 * grid (so it never covers the data), and each axis is labelled along the outermost box edge parallel to it.
 */
private fun DrawScope.draw3D(
    centred: List<DoubleArray>,
    mean: DoubleArray,
    maxRadius: Double,
    zoom: Float,
    yaw: Float,
    pitch: Float,
    colors: PlotColors,
    labels: Labels,
) {
    val cy = cos(yaw.toDouble()); val sy = sin(yaw.toDouble())
    val cp = cos(pitch.toDouble()); val sp = sin(pitch.toDouble())
    /** Rotated coordinates {screen x, screen y (up), depth (towards the viewer)}. */
    fun rotate(p: DoubleArray): DoubleArray {
        val x1 = cy * p[0] + sy * p[2]
        val z1 = -sy * p[0] + cy * p[2]
        return doubleArrayOf(x1, cp * p[1] - sp * z1, sp * p[1] + cp * z1)
    }

    val r = maxRadius
    val centre = Offset(size.width / 2f, size.height / 2f)
    // the box's corners reach r·√3 from the centre; leave room for the labels around it
    val scale = ((min(size.width, size.height) / 2f - 40.dp.toPx()) / (r * sqrt(3.0))).toFloat() * zoom
    fun toScreen(p: DoubleArray): Offset {
        val q = rotate(p)
        return Offset(centre.x + (q[0] * scale).toFloat(), centre.y - (q[1] * scale).toFloat())
    }
    /** A point with [value] on [axis] and the given values on the other axes. */
    fun point(axis: Int, value: Double, other: Map<Int, Double>) =
        DoubleArray(3) { i -> if (i == axis) value else other.getValue(i) }

    val step = niceStep(2 * r / 4)
    // per axis: (original value, centred position) of each tick, at round values of the original data
    val axisTicks = (0..2).map { i -> ticks(mean[i] - r, mean[i] + r, step).map { it to it - mean[i] } }

    // back faces: for each axis, the side (±r) whose face centre is further from the viewer
    val backSide = DoubleArray(3) { i ->
        val plusDepth = rotate(DoubleArray(3) { j -> if (j == i) r else 0.0 })[2]
        if (plusDepth < 0) r else -r
    }
    for (face in 0..2) {
        val (a, b) = (0..2).filter { it != face }
        for ((lineAxis, crossAxis) in listOf(a to b, b to a)) {
            for ((_, c) in axisTicks[crossAxis]) {
                val fixed = mapOf(face to backSide[face], crossAxis to c)
                drawLine(colors.grid, toScreen(point(lineAxis, -r, fixed)), toScreen(point(lineAxis, r, fixed)), strokeWidth = 1f)
            }
        }
    }

    // the 12 box edges
    for (axis in 0..2) {
        val (a, b) = (0..2).filter { it != axis }
        for (ea in listOf(-r, r)) for (eb in listOf(-r, r)) {
            val fixed = mapOf(a to ea, b to eb)
            drawLine(colors.frame, toScreen(point(axis, -r, fixed)), toScreen(point(axis, r, fixed)), strokeWidth = 1.dp.toPx())
        }
    }

    drawPathAndPoints(centred.map(::toScreen), colors)

    // tick labels and title along the outermost edge parallel to each axis
    val gap = 6.dp.toPx()
    val tickHeight = labels.measurer.measure("0", labels.tick).size.height
    for (axis in 0..2) {
        val (a, b) = (0..2).filter { it != axis }
        val edge = listOf(-r, r).flatMap { ea -> listOf(-r, r).map { eb -> mapOf(a to ea, b to eb) } }
            .maxBy { val m = toScreen(point(axis, 0.0, it)) - centre; hypot(m.x, m.y) }
        val mid = toScreen(point(axis, 0.0, edge))
        val outward = (mid - centre).let { val len = hypot(it.x, it.y); if (len < 1f) Offset(0f, 1f) else it / len }

        for ((value, c) in axisTicks[axis]) {
            val text = labels.measurer.measure(formatTick(value, step), labels.tick)
            val anchor = toScreen(point(axis, c, edge)) + outward * gap
            drawText(text, topLeft = labelTopLeft(anchor, outward, text.size.width.toFloat(), text.size.height.toFloat()))
        }
        val title = labels.measurer.measure(labels.axisTitles.getOrElse(axis) { "" }, labels.title)
        val anchor = mid + outward * (2 * gap + tickHeight + 4.dp.toPx())
        drawText(title, topLeft = labelTopLeft(anchor, outward, title.size.width.toFloat(), title.size.height.toFloat()))
    }
}

private fun DrawScope.drawPathAndPoints(screen: List<Offset>, colors: PlotColors) {
    for (i in 1 until screen.size) drawLine(colors.path, screen[i - 1], screen[i], strokeWidth = 1.5.dp.toPx())
    screen.forEach { drawCircle(colors.point, radius = 3.dp.toPx(), center = it) }
}

/** Top-left for a label of the given size placed beside [anchor] on the [outward] side, clear of the box. */
private fun labelTopLeft(anchor: Offset, outward: Offset, width: Float, height: Float) = Offset(
    anchor.x - width / 2f + outward.x * width / 2f,
    anchor.y - height / 2f + outward.y * height / 2f,
)

/** A round grid spacing (1, 2 or 5 × 10ⁿ) close to [raw]. */
internal fun niceStep(raw: Double): Double {
    if (raw <= 0.0 || raw.isNaN() || raw.isInfinite()) return 1.0
    val magnitude = 10.0.pow(floor(log10(raw)))
    return magnitude * when (raw / magnitude) {
        in 0.0..1.5 -> 1.0
        in 1.5..3.5 -> 2.0
        in 3.5..7.5 -> 5.0
        else -> 10.0
    }
}

/** Multiples of [step] within [min]..[max]. */
internal fun ticks(min: Double, max: Double, step: Double): List<Double> {
    val first = ceil(min / step - 1e-9).toLong()
    val last = floor(max / step + 1e-9).toLong()
    return (first..last).map { it * step }
}

/** Formats a tick value with just enough decimals for [step]. */
internal fun formatTick(value: Double, step: Double): String {
    val decimals = max(0, -floor(log10(step) + 1e-9).toInt())
    val v = if (abs(value) < step * 1e-6) 0.0 else value   // avoid "-0.0"
    return String.format(Locale.US, "%.${decimals}f", v)
}
