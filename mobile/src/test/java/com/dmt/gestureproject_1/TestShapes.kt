package com.dmt.gestureproject_1

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Synthetic 2D gesture outlines for tests. [speedSkew] > 0 makes the drawing speed uneven: samples crowd at the
 * start (slow) and thin out towards the end (fast), as when part of a gesture is drawn more slowly.
 */
object TestShapes {
    fun polygon(corners: List<Pair<Double, Double>>, n: Int, closed: Boolean, speedSkew: Double = 0.0): List<Coord2D> {
        val path = if (closed) corners + corners.first() else corners
        val segs = path.zipWithNext()
        val lengths = segs.map { (a, b) -> Math.hypot(b.first - a.first, b.second - a.second) }
        val total = lengths.sum()
        return List(n) { i ->
            val u = i / (n - 1.0)
            val s = u.pow(1 + speedSkew) * total
            var acc = 0.0
            var point = path.last()
            for ((k, seg) in segs.withIndex()) {
                if (s <= acc + lengths[k] || k == segs.lastIndex) {
                    val t = if (lengths[k] == 0.0) 0.0 else ((s - acc) / lengths[k]).coerceIn(0.0, 1.0)
                    point = Pair(seg.first.first + t * (seg.second.first - seg.first.first), seg.first.second + t * (seg.second.second - seg.first.second))
                    break
                }
                acc += lengths[k]
            }
            Coord2D(point.first, point.second)
        }
    }

    fun circle(n: Int, speedSkew: Double = 0.0) = List(n) { i ->
        val u = i / n.toDouble()
        val p = 2 * Math.PI * u.pow(1 + speedSkew)
        Coord2D(5 * cos(p), 5 * sin(p))
    }

    fun all(speedSkew: Double = 0.0): List<Pair<String, List<Coord2D>>> = listOf(
        "circle" to circle(40, speedSkew),
        "square" to polygon(listOf(-4.0 to -4.0, 4.0 to -4.0, 4.0 to 4.0, -4.0 to 4.0), 40, closed = true, speedSkew),
        "triangle" to polygon(listOf(0.0 to 5.0, 4.5 to -3.0, -4.5 to -3.0), 40, closed = true, speedSkew),
        "vee" to polygon(listOf(-4.0 to 5.0, 0.0 to -5.0, 4.0 to 5.0), 40, closed = false, speedSkew),
        "line" to polygon(listOf(-6.0 to 0.0, 6.0 to 0.5), 40, closed = false, speedSkew),
    )
}
