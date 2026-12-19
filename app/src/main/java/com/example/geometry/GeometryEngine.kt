package com.example.geometry

import com.example.model.AngleSnapMode
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.StrokePointMm
import com.example.model.UnitSystem
import com.example.model.Wall
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

data class SnappedWallPreview(
    val startMm: PointMm,
    val endMm: PointMm,
    val lengthMm: Double,
    val snappedAngleDeg: Int
)

/**
 * Pure real-world millimetre geometry engine for PlanSketch.
 * Handles configurable snap steps (1mm..10cm/off), angle snapping (45°, 15°, free),
 * exact wall resizing, whole-plan calibration rescaling, display-only unit formatting
 * (including feet+inches), hit testing, and planar closed-loop room detection.
 */
object GeometryEngine {

    /** Minimum wall length in millimetres (5 cm = 50 mm). Strokes shorter than this are discarded. */
    const val MIN_WALL_LENGTH_MM = 50.0
    const val MM_PER_INCH = 25.4
    const val MM_PER_FOOT = 304.8
    const val SQ_FT_PER_SQ_M = 10.7639104167

    fun snapToStep(point: PointMm, stepMm: Double?): PointMm {
        if (stepMm == null || stepMm <= 0.0) return point
        return PointMm(
            x = round(point.x / stepMm) * stepMm,
            y = round(point.y / stepMm) * stepMm
        )
    }

    fun polylineLengthMm(points: List<StrokePointMm>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 1 until points.size) {
            total += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        return total
    }

    fun findNearestEndpoint(
        point: PointMm,
        walls: List<Wall>,
        toleranceMm: Double,
        excludeWallId: String? = null
    ): PointMm? {
        var bestDist = toleranceMm
        var bestPoint: PointMm? = null
        for (wall in walls) {
            if (wall.id == excludeWallId) continue
            val dStart = point.distanceTo(wall.startMm)
            if (dStart < bestDist) {
                bestDist = dStart
                bestPoint = wall.startMm
            }
            val dEnd = point.distanceTo(wall.endMm)
            if (dEnd < bestDist) {
                bestDist = dEnd
                bestPoint = wall.endMm
            }
        }
        return bestPoint
    }

    fun findNearestPointOnWallBody(
        point: PointMm,
        walls: List<Wall>,
        toleranceMm: Double,
        excludeWallId: String? = null
    ): PointMm? {
        var bestDist = toleranceMm
        var bestProj: PointMm? = null
        for (wall in walls) {
            if (wall.id == excludeWallId) continue
            val proj = projectPointOnSegment(point, wall.startMm, wall.endMm)
            val d = point.distanceTo(proj)
            if (d < bestDist) {
                bestDist = d
                bestProj = proj
            }
        }
        return bestProj
    }

    /**
     * Snaps a single interactive point (used for Dimension tool and Calibration tool).
     */
    fun snapInteractivePoint(
        rawPointMm: PointMm,
        walls: List<Wall>,
        settings: ProjectSettings,
        endpointToleranceMm: Double
    ): Pair<PointMm, Boolean> {
        val magnet = findNearestEndpoint(rawPointMm, walls, endpointToleranceMm)
        if (magnet != null) return magnet to true
        val bodySnap = findNearestPointOnWallBody(rawPointMm, walls, endpointToleranceMm * 0.6)
        if (bodySnap != null) return bodySnap to true
        return snapToStep(rawPointMm, settings.snapStep.stepMm) to false
    }

    /**
     * Converts a raw freehand stroke into a clean architectural wall snapped to existing endpoints,
     * configurable snap step (1mm..10cm/off), and angle snap mode (45°, 15°, free).
     * Returns null if the stroke is shorter than 5 cm (50 mm).
     */
    fun computeSnappedWall(
        rawPoints: List<StrokePointMm>,
        existingWalls: List<Wall>,
        settings: ProjectSettings,
        endpointSnapToleranceMm: Double
    ): SnappedWallPreview? {
        if (rawPoints.size < 2) return null
        val rawStart = rawPoints.first().toPointMm()
        val rawEnd = rawPoints.last().toPointMm()
        val straightDist = rawStart.distanceTo(rawEnd)
        val pathDist = polylineLengthMm(rawPoints)
        if (straightDist < MIN_WALL_LENGTH_MM || pathDist < MIN_WALL_LENGTH_MM) {
            return null
        }

        val snapStepMm = settings.snapStep.stepMm

        // 1. Snap start point: existing endpoint -> wall body T-junction -> snap step
        val snappedStart = findNearestEndpoint(rawStart, existingWalls, endpointSnapToleranceMm)
            ?: findNearestPointOnWallBody(rawStart, existingWalls, endpointSnapToleranceMm * 0.75)
            ?: snapToStep(rawStart, snapStepMm)

        // 2. Check if rawEnd snaps directly to an existing endpoint (closes loops cleanly)
        val magnetEnd = findNearestEndpoint(rawEnd, existingWalls, endpointSnapToleranceMm)

        val dxRaw = rawEnd.x - snappedStart.x
        val dyRaw = rawEnd.y - snappedStart.y
        val rawAngleDeg = Math.toDegrees(atan2(dyRaw, dxRaw))
        val angleStep = settings.angleSnapMode.stepDegrees

        val (snappedEnd, angleDeg) = if (magnetEnd != null && snappedStart.distanceTo(magnetEnd) >= MIN_WALL_LENGTH_MM) {
            val a = Math.toDegrees(atan2(magnetEnd.y - snappedStart.y, magnetEnd.x - snappedStart.x))
            magnetEnd to normalizeDisplayAngle(a)
        } else if (angleStep != null) {
            val stepIndex = round(rawAngleDeg / angleStep).toInt()
            val snappedDeg = stepIndex * angleStep
            val snappedRad = Math.toRadians(snappedDeg)
            val ux = cos(snappedRad)
            val uy = sin(snappedRad)

            var projectedLen = max(MIN_WALL_LENGTH_MM, dxRaw * ux + dyRaw * uy)
            if (snapStepMm != null && snapStepMm > 0.0) {
                val is45Diagonal = settings.angleSnapMode == AngleSnapMode.SNAP_45 && abs(stepIndex) % 2 == 1
                val stepUnit = if (is45Diagonal) snapStepMm * sqrt(2.0) else snapStepMm
                projectedLen = max(MIN_WALL_LENGTH_MM, round(projectedLen / stepUnit) * stepUnit)
            }
            var candidateEnd = PointMm(
                x = snappedStart.x + ux * projectedLen,
                y = snappedStart.y + uy * projectedLen
            )
            val postMagnet = findNearestEndpoint(candidateEnd, existingWalls, endpointSnapToleranceMm * 0.8)
                ?: findNearestPointOnWallBody(candidateEnd, existingWalls, endpointSnapToleranceMm * 0.65)
            if (postMagnet != null && snappedStart.distanceTo(postMagnet) >= MIN_WALL_LENGTH_MM) {
                candidateEnd = postMagnet
            }
            candidateEnd to normalizeDisplayAngle(snappedDeg)
        } else {
            val endPt = findNearestPointOnWallBody(rawEnd, existingWalls, endpointSnapToleranceMm * 0.75)
                ?: snapToStep(rawEnd, snapStepMm)
            val a = Math.toDegrees(atan2(endPt.y - snappedStart.y, endPt.x - snappedStart.x))
            endPt to normalizeDisplayAngle(a)
        }

        val finalLength = snappedStart.distanceTo(snappedEnd)
        if (finalLength < MIN_WALL_LENGTH_MM) return null

        return SnappedWallPreview(
            startMm = snappedStart,
            endMm = snappedEnd,
            lengthMm = finalLength,
            snappedAngleDeg = angleDeg
        )
    }

    private fun normalizeDisplayAngle(deg: Double): Int {
        var normalized = ((round(deg).toInt() % 180) + 180) % 180
        if (normalized > 90) normalized = 180 - normalized
        return normalized
    }

    /**
     * Resizes a wall to an exact real-world length in mm, keeping `startMm` anchored.
     */
    fun resizeWallFromStart(wall: Wall, targetLengthMm: Double): Wall {
        val safeLength = targetLengthMm.coerceAtLeast(MIN_WALL_LENGTH_MM)
        val currentLength = wall.lengthMm
        if (currentLength < 1e-6) {
            return wall.copy(endMm = PointMm(wall.startMm.x + safeLength, wall.startMm.y))
        }
        val ux = (wall.endMm.x - wall.startMm.x) / currentLength
        val uy = (wall.endMm.y - wall.startMm.y) / currentLength
        return wall.copy(
            endMm = PointMm(
                x = wall.startMm.x + ux * safeLength,
                y = wall.startMm.y + uy * safeLength
            )
        )
    }

    /**
     * Calibration rescaling: uniformly scales all project geometry in real-world millimetres
     * around `anchorMm` by `scaleFactor = realDistanceMm / measuredDistanceMm`.
     */
    fun calibrateProjectGeometry(
        project: Project,
        anchorMm: PointMm,
        scaleFactor: Double
    ): Project {
        if (scaleFactor <= 0.0 || !scaleFactor.isFinite()) return project

        fun scalePoint(p: PointMm): PointMm = PointMm(
            x = anchorMm.x + (p.x - anchorMm.x) * scaleFactor,
            y = anchorMm.y + (p.y - anchorMm.y) * scaleFactor
        )

        return project.copy(
            walls = project.walls.map { w ->
                w.copy(
                    startMm = scalePoint(w.startMm),
                    endMm = scalePoint(w.endMm)
                )
            },
            rooms = project.rooms.map { r ->
                r.copy(polygonMm = r.polygonMm.map(::scalePoint))
            },
            labels = project.labels.map { l ->
                l.copy(positionMm = scalePoint(l.positionMm))
            },
            freehandNotes = project.freehandNotes.map { note ->
                note.copy(
                    pointsMm = note.pointsMm.map { sp ->
                        val scaled = scalePoint(sp.toPointMm())
                        sp.copy(x = scaled.x, y = scaled.y)
                    }
                )
            },
            dimensions = project.dimensions.map { dim ->
                dim.copy(
                    startMm = scalePoint(dim.startMm),
                    endMm = scalePoint(dim.endMm)
                )
            },
            openings = project.openings.map { op ->
                op.copy(
                    offsetAlongWallMm = op.offsetAlongWallMm * scaleFactor,
                    widthMm = (op.widthMm * scaleFactor).coerceIn(300.0, 6000.0)
                )
            },
            furniture = project.furniture.map { item ->
                item.copy(
                    centerMm = scalePoint(item.centerMm),
                    widthMm = (item.widthMm * scaleFactor).coerceIn(150.0, 12000.0),
                    depthMm = (item.depthMm * scaleFactor).coerceIn(150.0, 12000.0)
                )
            }
        )
    }

    fun projectPointOnSegment(p: PointMm, a: PointMm, b: PointMm): PointMm {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-9) return a
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
        return PointMm(a.x + t * dx, a.y + t * dy)
    }

    fun distancePointToSegmentMm(p: PointMm, a: PointMm, b: PointMm): Double {
        return p.distanceTo(projectPointOnSegment(p, a, b))
    }

    // -------------------------------------------------------------------------
    // Planar Closed-Loop Room Detection
    // -------------------------------------------------------------------------

    private data class Segment2D(val a: PointMm, val b: PointMm)

    fun findClosedRoomAtPoint(
        tapPointMm: PointMm,
        walls: List<Wall>,
        weldToleranceMm: Double = 75.0
    ): List<PointMm>? {
        if (walls.size < 3) return null

        val rawSegments = walls
            .filter { it.lengthMm >= 1.0 }
            .map { Segment2D(it.startMm, it.endMm) }
            .toMutableList()

        val allEndpoints = rawSegments.flatMap { listOf(it.a, it.b) }
        val clusters = mutableListOf<MutableList<PointMm>>()
        for (pt in allEndpoints) {
            val match = clusters.firstOrNull { cluster ->
                cluster.any { it.distanceTo(pt) <= weldToleranceMm }
            }
            if (match != null) {
                match.add(pt)
            } else {
                clusters.add(mutableListOf(pt))
            }
        }
        val clusterCenters = clusters.map { cluster ->
            PointMm(
                x = cluster.sumOf { it.x } / cluster.size,
                y = cluster.sumOf { it.y } / cluster.size
            )
        }
        fun weld(p: PointMm): PointMm {
            val idx = clusters.indexOfFirst { cluster -> cluster.any { it.distanceTo(p) <= weldToleranceMm } }
            return if (idx >= 0) clusterCenters[idx] else p
        }

        val weldedSegments = rawSegments.map { Segment2D(weld(it.a), weld(it.b)) }
            .filter { it.a.distanceTo(it.b) >= 1.0 }
            .toMutableList()

        for (i in weldedSegments.indices) {
            var a = weldedSegments[i].a
            var b = weldedSegments[i].b
            for (j in weldedSegments.indices) {
                if (i == j) continue
                val seg = weldedSegments[j]
                val projA = projectPointOnSegment(a, seg.a, seg.b)
                if (a.distanceTo(projA) <= weldToleranceMm) a = projA
                val projB = projectPointOnSegment(b, seg.a, seg.b)
                if (b.distanceTo(projB) <= weldToleranceMm) b = projB
            }
            weldedSegments[i] = Segment2D(a, b)
        }

        val splitParams = Array(weldedSegments.size) { mutableListOf(0.0, 1.0) }
        for (i in weldedSegments.indices) {
            val s1 = weldedSegments[i]
            for (j in i + 1 until weldedSegments.size) {
                val s2 = weldedSegments[j]
                val hit = segmentIntersectionParams(s1.a, s1.b, s2.a, s2.b)
                if (hit != null) {
                    val (t, u) = hit
                    if (t in 0.0001..0.9999) splitParams[i].add(t)
                    if (u in 0.0001..0.9999) splitParams[j].add(u)
                } else {
                    addParamIfPointOnSegment(s2.a, s1, splitParams[i], 2.0)
                    addParamIfPointOnSegment(s2.b, s1, splitParams[i], 2.0)
                    addParamIfPointOnSegment(s1.a, s2, splitParams[j], 2.0)
                    addParamIfPointOnSegment(s1.b, s2, splitParams[j], 2.0)
                }
            }
        }

        val vertices = mutableListOf<PointMm>()
        fun getOrCreateVertex(p: PointMm): Int {
            for (idx in vertices.indices) {
                if (vertices[idx].distanceTo(p) <= 2.0) return idx
            }
            vertices.add(p)
            return vertices.lastIndex
        }

        val edgeSet = mutableSetOf<Pair<Int, Int>>()
        for (i in weldedSegments.indices) {
            val seg = weldedSegments[i]
            val params = splitParams[i].sorted()
            for (k in 0 until params.size - 1) {
                val t0 = params[k]
                val t1 = params[k + 1]
                if (t1 - t0 < 1e-5) continue
                val p0 = PointMm(seg.a.x + (seg.b.x - seg.a.x) * t0, seg.a.y + (seg.b.y - seg.a.y) * t0)
                val p1 = PointMm(seg.a.x + (seg.b.x - seg.a.x) * t1, seg.a.y + (seg.b.y - seg.a.y) * t1)
                if (p0.distanceTo(p1) < 2.0) continue
                val u = getOrCreateVertex(p0)
                val v = getOrCreateVertex(p1)
                if (u != v) {
                    edgeSet.add(min(u, v) to max(u, v))
                }
            }
        }

        if (edgeSet.size < 3) return null

        val adjacency = HashMap<Int, MutableSet<Int>>()
        for ((u, v) in edgeSet) {
            adjacency.getOrPut(u) { mutableSetOf() }.add(v)
            adjacency.getOrPut(v) { mutableSetOf() }.add(u)
        }
        var pruned = true
        while (pruned) {
            pruned = false
            val toRemove = adjacency.entries.filter { it.value.size <= 1 }.map { it.key }
            for (node in toRemove) {
                val neighbors = adjacency.remove(node) ?: continue
                for (nb in neighbors) {
                    adjacency[nb]?.remove(node)
                }
                pruned = true
            }
        }

        if (adjacency.size < 3) return null

        val sortedNeighbors = HashMap<Int, List<Int>>()
        for ((u, neighbors) in adjacency) {
            val pu = vertices[u]
            sortedNeighbors[u] = neighbors.sortedBy { v ->
                val pv = vertices[v]
                atan2(pv.y - pu.y, pv.x - pu.x)
            }
        }

        val visitedHalfEdges = HashSet<Pair<Int, Int>>()
        val candidateFaces = mutableListOf<Pair<List<PointMm>, Double>>()

        for ((u, neighbors) in sortedNeighbors) {
            for (v in neighbors) {
                val startEdge = u to v
                if (startEdge in visitedHalfEdges) continue

                val faceIndices = mutableListOf<Int>()
                var currU = u
                var currV = v
                var guard = 0
                val maxSteps = edgeSet.size * 2 + 10
                var closed = false

                while (guard++ < maxSteps) {
                    val edge = currU to currV
                    if (edge in visitedHalfEdges) {
                        closed = (edge == startEdge)
                        break
                    }
                    visitedHalfEdges.add(edge)
                    faceIndices.add(currU)

                    val nextList = sortedNeighbors[currV] ?: break
                    val revIdx = nextList.indexOf(currU)
                    if (revIdx < 0) break
                    val nextIdx = (revIdx - 1 + nextList.size) % nextList.size
                    val nextW = nextList[nextIdx]
                    currU = currV
                    currV = nextW
                    if (currU == u && currV == v) {
                        closed = true
                        break
                    }
                }

                if (closed && faceIndices.size >= 3) {
                    val poly = faceIndices.map { vertices[it] }
                    val signedArea = signedShoelaceAreaMm2(poly)
                    if (signedArea > 10_000.0) {
                        candidateFaces.add(simplifyCollinearPolygon(poly) to signedArea)
                    }
                }
            }
        }

        return candidateFaces
            .filter { (poly, _) -> isPointInPolygon(tapPointMm, poly) }
            .minByOrNull { (_, area) -> area }
            ?.first
    }

    private fun addParamIfPointOnSegment(
        p: PointMm,
        seg: Segment2D,
        params: MutableList<Double>,
        tolMm: Double
    ) {
        val dx = seg.b.x - seg.a.x
        val dy = seg.b.y - seg.a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < 1e-9) return
        val t = ((p.x - seg.a.x) * dx + (p.y - seg.a.y) * dy) / lenSq
        if (t <= 0.0001 || t >= 0.9999) return
        val proj = PointMm(seg.a.x + t * dx, seg.a.y + t * dy)
        if (p.distanceTo(proj) <= tolMm) {
            params.add(t)
        }
    }

    private fun segmentIntersectionParams(
        p: PointMm,
        p2: PointMm,
        q: PointMm,
        q2: PointMm
    ): Pair<Double, Double>? {
        val rx = p2.x - p.x
        val ry = p2.y - p.y
        val sx = q2.x - q.x
        val sy = q2.y - q.y
        val denom = rx * sy - ry * sx
        if (abs(denom) < 1e-6) return null
        val qpx = q.x - p.x
        val qpy = q.y - p.y
        val t = (qpx * sy - qpy * sx) / denom
        val u = (qpx * ry - qpy * rx) / denom
        if (t in -0.0001..1.0001 && u in -0.0001..1.0001) {
            return t.coerceIn(0.0, 1.0) to u.coerceIn(0.0, 1.0)
        }
        return null
    }

    private fun simplifyCollinearPolygon(polygon: List<PointMm>): List<PointMm> {
        if (polygon.size <= 3) return polygon
        val result = mutableListOf<PointMm>()
        val n = polygon.size
        for (i in 0 until n) {
            val prev = polygon[(i - 1 + n) % n]
            val curr = polygon[i]
            val next = polygon[(i + 1) % n]
            val v1x = curr.x - prev.x
            val v1y = curr.y - prev.y
            val v2x = next.x - curr.x
            val v2y = next.y - curr.y
            val len1 = hypot(v1x, v1y)
            val len2 = hypot(v2x, v2y)
            if (len1 < 1e-3 || len2 < 1e-3) continue
            val cross = abs(v1x * v2y - v1y * v2x) / (len1 * len2)
            if (cross > 0.01) {
                result.add(curr)
            }
        }
        return if (result.size >= 3) result else polygon
    }

    fun signedShoelaceAreaMm2(polygon: List<PointMm>): Double {
        if (polygon.size < 3) return 0.0
        var sum = 0.0
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5
    }

    fun polygonAreaSqM(polygon: List<PointMm>): Double {
        return abs(signedShoelaceAreaMm2(polygon)) / 1_000_000.0
    }

    fun polygonPerimeterMm(polygon: List<PointMm>): Double {
        if (polygon.size < 2) return 0.0
        var totalMm = 0.0
        for (i in polygon.indices) {
            totalMm += polygon[i].distanceTo(polygon[(i + 1) % polygon.size])
        }
        return totalMm
    }

    fun polygonPerimeterM(polygon: List<PointMm>): Double = polygonPerimeterMm(polygon) / 1000.0

    fun isPointInPolygon(point: PointMm, polygon: List<PointMm>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val pi = polygon[i]
            val pj = polygon[j]
            val intersects = ((pi.y > point.y) != (pj.y > point.y)) &&
                (point.x < (pj.x - pi.x) * (point.y - pi.y) / (pj.y - pi.y + 1e-12) + pi.x)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    fun polygonVisualCenterMm(polygon: List<PointMm>): PointMm {
        if (polygon.isEmpty()) return PointMm(0.0, 0.0)
        if (polygon.size < 3) return polygon.first()

        var signedArea2 = 0.0
        var cx = 0.0
        var cy = 0.0
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[(i + 1) % polygon.size]
            val cross = a.x * b.y - b.x * a.y
            signedArea2 += cross
            cx += (a.x + b.x) * cross
            cy += (a.y + b.y) * cross
        }
        val centroid = if (abs(signedArea2) > 1e-3) {
            PointMm(cx / (3.0 * signedArea2), cy / (3.0 * signedArea2))
        } else {
            PointMm(polygon.sumOf { it.x } / polygon.size, polygon.sumOf { it.y } / polygon.size)
        }
        if (isPointInPolygon(centroid, polygon)) return centroid

        val minX = polygon.minOf { it.x }
        val maxX = polygon.maxOf { it.x }
        val minY = polygon.minOf { it.y }
        val maxY = polygon.maxOf { it.y }
        var bestPoint = centroid
        var bestClearance = -1.0
        val steps = 7
        for (ix in 1 until steps) {
            for (iy in 1 until steps) {
                val candidate = PointMm(
                    x = minX + (maxX - minX) * ix / steps,
                    y = minY + (maxY - minY) * iy / steps
                )
                if (!isPointInPolygon(candidate, polygon)) continue
                var minEdgeDist = Double.POSITIVE_INFINITY
                for (i in polygon.indices) {
                    val d = distancePointToSegmentMm(candidate, polygon[i], polygon[(i + 1) % polygon.size])
                    if (d < minEdgeDist) minEdgeDist = d
                }
                if (minEdgeDist > bestClearance) {
                    bestClearance = minEdgeDist
                    bestPoint = candidate
                }
            }
        }
        return bestPoint
    }

    // -------------------------------------------------------------------------
    // Hit Testing in Millimetres
    // -------------------------------------------------------------------------

    fun hitTestAllWalls(pointMm: PointMm, walls: List<Wall>, extraToleranceMm: Double): List<Wall> {
        val matches = mutableListOf<Pair<Wall, Double>>()
        for (wall in walls) {
            val threshold = max(wall.thicknessMm * 0.5, 40.0) + extraToleranceMm
            val dist = distancePointToSegmentMm(pointMm, wall.startMm, wall.endMm)
            if (dist <= threshold) {
                matches.add(wall to dist)
            }
        }
        return matches.sortedBy { it.second }.map { it.first }
    }

    fun hitTestWall(pointMm: PointMm, walls: List<Wall>, extraToleranceMm: Double): Wall? {
        return hitTestAllWalls(pointMm, walls, extraToleranceMm).firstOrNull()
    }

    fun hitTestAllDimensions(pointMm: PointMm, dimensions: List<DimensionLine>, toleranceMm: Double): List<DimensionLine> {
        val matches = mutableListOf<Pair<DimensionLine, Double>>()
        for (dim in dimensions) {
            val d = distancePointToSegmentMm(pointMm, dim.startMm, dim.endMm)
            if (d <= toleranceMm) {
                matches.add(dim to d)
            }
        }
        return matches.sortedBy { it.second }.map { it.first }
    }

    fun hitTestDimension(pointMm: PointMm, dimensions: List<DimensionLine>, toleranceMm: Double): DimensionLine? {
        return hitTestAllDimensions(pointMm, dimensions, toleranceMm).firstOrNull()
    }

    fun hitTestAllRooms(pointMm: PointMm, rooms: List<Room>, edgeToleranceMm: Double = 0.0): List<Room> {
        val inside = mutableListOf<Pair<Room, Double>>()
        val nearEdge = mutableListOf<Pair<Room, Double>>()
        for (room in rooms) {
            if (room.polygonMm.size < 3) continue
            if (isPointInPolygon(pointMm, room.polygonMm)) {
                inside.add(room to polygonAreaSqM(room.polygonMm))
            } else if (edgeToleranceMm > 0.0) {
                var minEdgeDist = Double.POSITIVE_INFINITY
                val n = room.polygonMm.size
                for (i in 0 until n) {
                    val d = distancePointToSegmentMm(pointMm, room.polygonMm[i], room.polygonMm[(i + 1) % n])
                    if (d < minEdgeDist) minEdgeDist = d
                }
                if (minEdgeDist <= edgeToleranceMm) {
                    nearEdge.add(room to minEdgeDist)
                }
            }
        }
        return inside.sortedBy { it.second }.map { it.first } +
            nearEdge.sortedBy { it.second }.map { it.first }
    }

    fun hitTestRoom(pointMm: PointMm, rooms: List<Room>, edgeToleranceMm: Double = 0.0): Room? {
        return hitTestAllRooms(pointMm, rooms, edgeToleranceMm).firstOrNull()
    }

    fun labelHalfSizeMm(label: PlanLabel): Pair<Double, Double> {
        val halfW = max(140.0, label.text.length * 42.0)
        val halfH = 90.0
        return halfW to halfH
    }

    fun hitTestAllLabels(pointMm: PointMm, labels: List<PlanLabel>, toleranceMm: Double): List<PlanLabel> {
        val matches = mutableListOf<Triple<PlanLabel, Double, Double>>()
        for (label in labels) {
            val (halfW, halfH) = labelHalfSizeMm(label)
            val dx = max(0.0, abs(pointMm.x - label.positionMm.x) - halfW)
            val dy = max(0.0, abs(pointMm.y - label.positionMm.y) - halfH)
            val boxDist = hypot(dx, dy)
            if (boxDist <= toleranceMm) {
                matches.add(Triple(label, boxDist, pointMm.distanceTo(label.positionMm)))
            }
        }
        return matches.sortedWith(compareBy<Triple<PlanLabel, Double, Double>> { it.second }.thenBy { it.third })
            .map { it.first }
    }

    fun hitTestLabel(pointMm: PointMm, labels: List<PlanLabel>, toleranceMm: Double): PlanLabel? {
        return hitTestAllLabels(pointMm, labels, toleranceMm).firstOrNull()
    }

    fun hitTestAllFreehandNotes(pointMm: PointMm, notes: List<FreehandNote>, toleranceMm: Double): List<FreehandNote> {
        val matches = mutableListOf<Pair<FreehandNote, Double>>()
        for (note in notes) {
            val pts = note.pointsMm
            if (pts.isEmpty()) continue
            val threshold = max(note.baseWidthMm * 0.5, 20.0) + toleranceMm
            var minDist = Double.POSITIVE_INFINITY
            if (pts.size == 1) {
                minDist = pointMm.distanceTo(pts[0].toPointMm())
            } else {
                for (i in 1 until pts.size) {
                    val d = distancePointToSegmentMm(pointMm, pts[i - 1].toPointMm(), pts[i].toPointMm())
                    if (d < minDist) minDist = d
                }
            }
            if (minDist <= threshold) {
                matches.add(note to minDist)
            }
        }
        return matches.sortedBy { it.second }.map { it.first }
    }

    fun hitTestFreehandNote(pointMm: PointMm, notes: List<FreehandNote>, toleranceMm: Double): FreehandNote? {
        return hitTestAllFreehandNotes(pointMm, notes, toleranceMm).firstOrNull()
    }

    // -------------------------------------------------------------------------
    // Display-Only Measurement Formatting & Parsing (Stored data stays in mm!)
    // -------------------------------------------------------------------------

    fun formatLength(
        lengthMm: Double,
        unitSystem: UnitSystem,
        decimals: Int = 2
    ): String {
        val dec = decimals.coerceIn(0, 3)
        return when (unitSystem) {
            UnitSystem.M -> String.format(Locale.US, "%.${dec}f m", lengthMm / 1000.0)
            UnitSystem.CM -> "${formatTrimmedDecimal(lengthMm / 10.0, dec)} cm"
            UnitSystem.MM -> "${formatTrimmedDecimal(lengthMm, dec)} mm"
            UnitSystem.FT_IN -> formatFeetInches(lengthMm, dec)
        }
    }

    private fun formatTrimmedDecimal(value: Double, decimals: Int): String {
        val dec = decimals.coerceIn(0, 3)
        if (dec == 0 || kotlin.math.abs(value - round(value)) < 1e-6) {
            return round(value).toLong().toString()
        }
        return String.format(Locale.US, "%.${dec}f", value)
            .trimEnd('0')
            .trimEnd('.')
    }

    private fun formatFeetInches(lengthMm: Double, decimals: Int): String {
        val totalInches = lengthMm / MM_PER_INCH
        val scale = 10.0.pow(decimals)
        val roundedTotalInches = round(totalInches * scale) / scale
        var feet = floor(roundedTotalInches / 12.0).toInt()
        var inches = roundedTotalInches - (feet * 12.0)
        if (inches >= 12.0 - 1e-6) {
            feet += 1
            inches = 0.0
        }
        val inchesStr = if (decimals == 0) {
            String.format(Locale.US, "%.0f", inches)
        } else {
            String.format(Locale.US, "%.${decimals}f", inches)
                .trimEnd('0')
                .trimEnd('.')
        }
        return if (feet > 0) {
            "${feet}' ${inchesStr}\""
        } else {
            "${inchesStr}\""
        }
    }

    fun formatNumericLength(
        lengthMm: Double,
        unitSystem: UnitSystem,
        decimals: Int = 2
    ): String {
        val dec = decimals.coerceIn(0, 3)
        return when (unitSystem) {
            UnitSystem.M -> String.format(Locale.US, "%.${dec}f", lengthMm / 1000.0)
            UnitSystem.CM -> formatTrimmedDecimal(lengthMm / 10.0, dec)
            UnitSystem.MM -> formatTrimmedDecimal(lengthMm, dec)
            UnitSystem.FT_IN -> formatFeetInches(lengthMm, dec)
        }
    }

    /**
     * Parses user-entered real-world lengths in the active unit system back into exact millimetres.
     * Strictly positive (> 0). Use [parseSignedLengthInputToMm] when 0 or validation of negative numbers is needed.
     */
    fun parseLengthInputToMm(input: String, unitSystem: UnitSystem): Double? {
        return parseSignedLengthInputToMm(input, unitSystem)?.takeIf { it > 0.0 }
    }

    /**
     * Parses user-entered real-world lengths in the active unit system into millimetres,
     * preserving 0 and negative values so callers can run explicit range validation messages.
     */
    fun parseSignedLengthInputToMm(input: String, unitSystem: UnitSystem): Double? {
        val trimmed = input.trim().replace(',', '.')
        if (trimmed.isEmpty()) return null
        return when (unitSystem) {
            UnitSystem.M -> trimmed.removeSuffix("m").trim().toDoubleOrNull()?.times(1000.0)
            UnitSystem.CM -> trimmed.removeSuffix("cm").trim().toDoubleOrNull()?.times(10.0)
            UnitSystem.MM -> trimmed.removeSuffix("mm").trim().toDoubleOrNull()
            UnitSystem.FT_IN -> parseFeetInchesSignedToMm(trimmed)
        }
    }

    /**
     * Returns an intuitive +/- stepper increment in millimetres for the user's chosen unit system.
     */
    fun stepperIncrementMm(unitSystem: UnitSystem, fine: Boolean = false): Double = when (unitSystem) {
        UnitSystem.M -> if (fine) 10.0 else 50.0     // 0.01m or 0.05m
        UnitSystem.CM -> if (fine) 10.0 else 50.0    // 1 cm or 5 cm
        UnitSystem.MM -> if (fine) 10.0 else 50.0    // 10 mm or 50 mm
        UnitSystem.FT_IN -> if (fine) MM_PER_INCH else MM_PER_INCH * 2.0 // 1" or 2"
    }

    private fun parseFeetInchesSignedToMm(raw: String): Double? {
        val trimmed = raw.trim()
        val isNeg = trimmed.startsWith("-")
        val body = if (isNeg) trimmed.substring(1).trim() else trimmed
        val normalized = body
            .lowercase(Locale.US)
            .replace("feet", "'")
            .replace("foot", "'")
            .replace("ft", "'")
            .replace("inches", "\"")
            .replace("inch", "\"")
            .replace("in", "\"")
            .trim()

        val absMm: Double = when {
            normalized.contains('\'') -> {
                val parts = normalized.split('\'', limit = 2)
                val feet = parts[0].trim().toDoubleOrNull() ?: return null
                val inchPart = parts.getOrElse(1) { "" }.replace("\"", "").trim()
                val inches = if (inchPart.isEmpty()) 0.0 else (inchPart.toDoubleOrNull() ?: return null)
                feet * MM_PER_FOOT + inches * MM_PER_INCH
            }
            normalized.contains('"') -> {
                val inches = normalized.replace("\"", "").trim().toDoubleOrNull() ?: return null
                inches * MM_PER_INCH
            }
            else -> {
                val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
                if (tokens.size == 2) {
                    val ft = tokens[0].toDoubleOrNull()
                    val inc = tokens[1].toDoubleOrNull()
                    if (ft != null && inc != null) {
                        ft * MM_PER_FOOT + inc * MM_PER_INCH
                    } else {
                        return null
                    }
                } else {
                    val decFeet = normalized.toDoubleOrNull() ?: return null
                    decFeet * MM_PER_FOOT
                }
            }
        }
        return if (isNeg) -absMm else absMm
    }

    fun formatArea(
        areaSqM: Double,
        unitSystem: UnitSystem = UnitSystem.M,
        decimals: Int = 2
    ): String {
        val dec = decimals.coerceIn(0, 3)
        return if (unitSystem == UnitSystem.FT_IN) {
            String.format(Locale.US, "%.${dec}f ft²", areaSqM * SQ_FT_PER_SQ_M)
        } else {
            String.format(Locale.US, "%.${dec}f m²", areaSqM)
        }
    }

    fun gridUnitLabel(unitSystem: UnitSystem): String = when (unitSystem) {
        UnitSystem.M -> "m"
        UnitSystem.CM -> "cm"
        UnitSystem.MM -> "mm"
        UnitSystem.FT_IN -> "in"
    }

    fun gridMmToDisplayValue(gridSizeMm: Double, unitSystem: UnitSystem): Double = when (unitSystem) {
        UnitSystem.M -> gridSizeMm / 1000.0
        UnitSystem.CM -> gridSizeMm / 10.0
        UnitSystem.MM -> gridSizeMm
        UnitSystem.FT_IN -> gridSizeMm / MM_PER_INCH
    }

    fun gridDisplayValueToMm(value: Double, unitSystem: UnitSystem): Double = when (unitSystem) {
        UnitSystem.M -> value * 1000.0
        UnitSystem.CM -> value * 10.0
        UnitSystem.MM -> value
        UnitSystem.FT_IN -> value * MM_PER_INCH
    }

    fun lerp(a: Double, b: Double, t: Float): Double = a + (b - a) * t.toDouble()

    fun resamplePolyline(points: List<PointMm>, count: Int): List<PointMm> {
        if (points.isEmpty() || count <= 1) return points
        if (points.size == 1) return List(count) { points.first() }
        val cumulative = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cumulative[i] = cumulative[i - 1] + points[i - 1].distanceTo(points[i])
        }
        val total = cumulative.last()
        if (total < 1e-6) return List(count) { points.first() }

        val out = ArrayList<PointMm>(count)
        var segIdx = 0
        for (k in 0 until count) {
            val targetDist = total * k / (count - 1)
            while (segIdx < points.size - 2 && cumulative[segIdx + 1] < targetDist) {
                segIdx++
            }
            val segStart = cumulative[segIdx]
            val segLen = (cumulative[segIdx + 1] - segStart).coerceAtLeast(1e-6)
            val localT = ((targetDist - segStart) / segLen).coerceIn(0.0, 1.0)
            val a = points[segIdx]
            val b = points[segIdx + 1]
            out.add(PointMm(a.x + (b.x - a.x) * localT, a.y + (b.y - a.y) * localT))
        }
        return out
    }
}
