package fr.luba.poc.map

import kotlin.math.abs
import kotlin.math.floor

/**
 * **Edge** tool of the correction editor: a drawn line whose first and last points snap to the boundary replaces the
 * part of the boundary between them. By default, the shorter part is replaced; [replace] with `otherSide` replaces the
 * other one.
 */
object EdgeRedraw {
    /** Position on the boundary: segment [segment] (from point i to point i+1), fraction [t], projected point. */
    data class Anchor(val segment: Int, val t: Double, val point: Point) {
        fun position(): Double = segment + t
    }

    fun project(ring: List<Point>, p: Point): Anchor {
        var best = Anchor(0, 0.0, ring.first())
        var bestDistance = Double.MAX_VALUE
        for (i in ring.indices) {
            val a = ring[i]
            val b = ring[(i + 1) % ring.size]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = dx * dx + dy * dy
            val t = if (len == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / len).coerceIn(0.0, 1.0)
            val q = Point(a.x + t * dx, a.y + t * dy)
            val d = q.distance(p)
            if (d < bestDistance) { bestDistance = d; best = Anchor(i, t, q) }
        }
        return best
    }

    /** Part of the boundary followed in point order, from [from] to [to] (ends included). */
    fun arc(ring: List<Point>, from: Anchor, to: Anchor): List<Point> {
        val n = ring.size
        val s1 = from.position()
        val span = ((to.position() - s1) % n + n) % n
        val out = mutableListOf(from.point)
        var k = floor(s1).toInt() + 1
        repeat(n) {
            val idx = ((k % n) + n) % n
            val forward = ((idx - s1) % n + n) % n
            if (forward > 0 && forward < span) out.add(ring[idx])
            k++
        }
        out.add(to.point)
        return out
    }

    private fun length(points: List<Point>): Double = points.zipWithNext { a, b -> a.distance(b) }.sum()

    /**
     * Boundary where the line [line] (at least two points, ends snapped to the boundary) replaces the shorter part of the
     * boundary [ring] between its ends, or the other one if [otherSide]. Null if the ends coincide.
     */
    fun replace(ring: List<Point>, line: List<Point>, otherSide: Boolean = false): List<Point>? {
        if (ring.size < 3 || line.size < 2) return null
        val a = project(ring, line.first())
        val b = project(ring, line.last())
        if (a.point.distance(b.point) < 0.05) return null
        val ab = arc(ring, a, b)
        val ba = arc(ring, b, a)
        // Keep the longer arc: the line replaces the shorter arc.
        val keepBa = (length(ba) >= length(ab)) != otherSide
        val inner = line.subList(1, line.size - 1)
        val result = if (keepBa) {
            // a → line → b → kept arc from b to a
            listOf(a.point) + inner + ba.dropLast(1)
        } else {
            // b → reversed line → a → kept arc from a to b
            listOf(b.point) + inner.reversed() + ab.dropLast(1)
        }
        return dedupe(result).takeIf { it.size >= 3 }
    }

    /**
     * The two parts of [ring] cut along [line] (ends snapped to the boundary, as for [replace]): the larger part first.
     * Null when the line does not cut it into two valid zones (ends coincide, a part crossing itself or smaller than
     * [MapCorrections.MIN_ZONE_AREA_M2]).
     */
    fun split(ring: List<Point>, line: List<Point>): Pair<List<Point>, List<Point>>? {
        val one = replace(ring, line, false) ?: return null
        val two = replace(ring, line, true) ?: return null
        val parts = listOf(one, two).sortedByDescending { MapCorrections.polygonArea(it) }
        if (parts.any { MapCorrections.polygonArea(it) < MapCorrections.MIN_ZONE_AREA_M2 || MapCorrections.check(it, ShapeKind.ZONE) is ShapeResult.Refused }) return null
        // Both parts together are the zone: a line leaving it would add ground to one part.
        val total = MapCorrections.polygonArea(ring)
        if (abs(MapCorrections.polygonArea(parts[0]) + MapCorrections.polygonArea(parts[1]) - total) > maxOf(0.05, total * 0.01)) return null
        return parts[0] to parts[1]
    }

    /** Coinciding consecutive points (less than 1 mm) removed, ends included. */
    fun dedupe(points: List<Point>): List<Point> {
        val out = mutableListOf<Point>()
        for (p in points) if (out.isEmpty() || out.last().distance(p) > 1e-3) out.add(p)
        while (out.size > 1 && out.first().distance(out.last()) <= 1e-3) out.removeAt(out.size - 1)
        return out
    }
}

/** Point-by-point editing: move, insert, delete, and readable handles on a dense boundary. */
object PointEditing {
    fun move(points: List<Point>, index: Int, to: Point): List<Point> = points.toMutableList().also { it[index] = to }

    /** Inserts a point in the middle of segment [index] → [index]+1. */
    fun insertAfter(points: List<Point>, index: Int): List<Point> {
        val a = points[index]
        val b = points[(index + 1) % points.size]
        return points.toMutableList().also { it.add(index + 1, Point((a.x + b.x) / 2, (a.y + b.y) / 2)) }
    }

    fun remove(points: List<Point>, index: Int): List<Point>? =
        if (points.size <= 3) null else points.toMutableList().also { it.removeAt(index) }

    /**
     * Indices of the points that get a handle: a Mammotion point about every 50 cm would make the handles unreadable. A
     * point is kept only at least [minSpacing] (pixels) away from the previously kept one and from the first; all points
     * are kept at high zoom. [screen] gives the on-screen position of each point.
     */
    fun handles(points: List<Point>, minSpacing: Double, screen: (Point) -> Point): List<Int> {
        if (points.isEmpty()) return emptyList()
        val s = points.map(screen)
        val kept = mutableListOf(0)
        for (i in 1 until s.size) {
            if (s[i].distance(s[kept.last()]) >= minSpacing && s[i].distance(s[0]) >= minSpacing) kept.add(i)
        }
        return kept
    }

    /** Point closest to [p] among [candidates], within [reach] (same units as the points). */
    fun nearest(points: List<Point>, candidates: List<Int>, p: Point, reach: Double): Int? =
        candidates.filter { points[it].distance(p) <= reach }.minByOrNull { points[it].distance(p) }
}

/**
 * Where a dragged point lands: on a point of the map within [pointM], else on a line of the map within [lineM], else
 * where the finger is. A fingertip cannot line two outlines up to the centimetre; a shared corner or edge must be exact.
 */
object DragSnap {
    fun snap(m: Point, points: List<Point>, lines: List<List<Point>>, pointM: Double, lineM: Double): Point {
        points.minByOrNull { it.distance(m) }?.takeIf { it.distance(m) <= pointM }?.let { return it }
        var best: Point? = null
        var bestD = lineM
        for (line in lines) for (i in 0 until line.size - 1) {
            val q = closest(m, line[i], line[i + 1])
            val d = q.distance(m)
            if (d <= bestD) { bestD = d; best = q }
        }
        return best ?: m
    }

    /**
     * [snap] of point [index] of [draft] moved to [m], onto the other outlines and mowing paths of [map] and the points of
     * [draft] that are not its neighbours ([closed]: the first and last points are neighbours).
     */
    fun onMap(map: RobotMap, draft: List<Point>, index: Int, closed: Boolean, m: Point, pointM: Double, lineM: Double): Point {
        val n = draft.size
        val neighbours = setOf(index, index - 1, index + 1).map { if (closed) (it + n) % n else it }.toSet()
        val own = draft.filterIndexed { i, _ -> i !in neighbours }
        val shapeLines = map.shapes.filter { it.points.size >= 2 }.map { s ->
            if (s.points.size >= 3 && s.kind != ShapeKind.PASSAGE) s.points + s.points.first() else s.points }
        val paths = map.mowPaths.map { it.points }.filter { it.size >= 2 }
        return snap(m, own + shapeLines.flatten() + paths.flatten(), shapeLines + paths, pointM, lineM)
    }

    private fun closest(p: Point, a: Point, b: Point): Point {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val l = dx * dx + dy * dy
        val t = if (l == 0.0) 0.0 else (((p.x - a.x) * dx + (p.y - a.y) * dy) / l).coerceIn(0.0, 1.0)
        return Point(a.x + t * dx, a.y + t * dy)
    }
}

/** What the arrow buttons of the point editor move: the chosen point, or the side before or after it. */
enum class NudgeTarget { POINT, SIDE_BEFORE, SIDE_AFTER }

/**
 * Arrow-button moves of the point editor, [STEP_M] at a time: easier than dragging to shift a wall or a side by a few
 * centimetres. A side runs from the chosen point to the next (or previous) point that has a handle, so on a dense
 * outline the points between the two handles move with it.
 */
object Nudge {
    const val STEP_M = 0.05

    /**
     * Indices moved for [target] around the chosen point [index] of [points], given the indices with a handle; [closed]
     * outlines wrap round. Null when there is no such side (end of an open path).
     */
    fun indices(points: List<Point>, index: Int, handles: List<Int>, target: NudgeTarget, closed: Boolean): List<Int>? {
        val n = points.size
        if (index !in points.indices) return null
        if (target == NudgeTarget.POINT) return listOf(index)
        val hs = (handles.filter { it in points.indices } + index).distinct().sorted()
        val at = hs.indexOf(index)
        val other = when (target) {
            NudgeTarget.SIDE_AFTER -> hs.getOrNull(at + 1) ?: if (closed && hs.size > 1) hs.first() else return null
            else -> hs.getOrNull(at - 1) ?: if (closed && hs.size > 1) hs.last() else return null
        }
        val (from, to) = if (target == NudgeTarget.SIDE_AFTER) index to other else other to index
        return generateSequence(from) { i -> if (i == to) null else (i + 1) % n }.take(n).toList()
    }

    /** [points] with those at [indices] moved by ([dx], [dy]) m. */
    fun shift(points: List<Point>, indices: List<Int>, dx: Double, dy: Double): List<Point> {
        val moved = indices.toSet()
        return points.mapIndexed { i, p -> if (i in moved) Point(p.x + dx, p.y + dy) else p }
    }
}
