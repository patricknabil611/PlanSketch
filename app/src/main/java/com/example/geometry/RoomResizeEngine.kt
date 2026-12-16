package com.example.geometry

import com.example.model.PointMm
import com.example.model.Project
import com.example.model.Wall
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

enum class RoomDimensionAxis(val label: String) {
    WIDTH("Width"),
    LENGTH("Length")
}

/**
 * Exact real-world dimensions and local orthonormal axes of a rectangular room,
 * anchored at its top-left corner (`topLeftMm`).
 */
data class RectangularRoomMetrics(
    val topLeftMm: PointMm,
    val widthDir: PointMm,
    val lengthDir: PointMm,
    val widthMm: Double,
    val lengthMm: Double
) {
    val areaSqM: Double
        get() = (widthMm * lengthMm) / 1_000_000.0
}

sealed class RoomResizeResult {
    data class Success(val project: Project) : RoomResizeResult()
    data class Blocked(val reason: String) : RoomResizeResult()
}

/**
 * Pure geometry helpers for detecting rectangular rooms and resizing their Width or Length
 * while keeping the top-left corner fixed, moving the opposite wall, keeping connected walls,
 * doors, windows, and adjacent rooms attached, and respecting locked objects.
 */
object RoomResizeEngine {

    const val MIN_ROOM_SIDE_MM = 200.0
    const val MAX_ROOM_SIDE_MM = 50_000.0
    private const val BOUNDARY_TOL_MM = 25.0
    private const val RIGHT_ANGLE_DOT_TOL = 0.035 // ~2 degrees

    /**
     * Returns [RectangularRoomMetrics] if [polygonMm] is a rectangle (including rectangles
     * with collinear subdivision vertices along walls), or `null` for non-rectangular rooms
     * (L-shapes, triangles, pentagons, skewed quads, etc.).
     */
    fun analyzeRectangularRoom(polygonMm: List<PointMm>): RectangularRoomMetrics? {
        val corners = simplifyPolygonToCorners(polygonMm)
        if (corners.size != 4) return null

        val edgeLengths = DoubleArray(4)
        val edgeUnits = Array(4) { PointMm(0.0, 0.0) }
        for (i in 0 until 4) {
            val a = corners[i]
            val b = corners[(i + 1) % 4]
            val len = a.distanceTo(b)
            if (len < GeometryEngine.MIN_WALL_LENGTH_MM) return null
            edgeLengths[i] = len
            edgeUnits[i] = PointMm((b.x - a.x) / len, (b.y - a.y) / len)
        }

        // Verify all 4 interior corners are ~90 degrees
        for (i in 0 until 4) {
            val prev = edgeUnits[(i + 3) % 4]
            val next = edgeUnits[i]
            val dot = prev.x * next.x + prev.y * next.y
            if (abs(dot) > RIGHT_ANGLE_DOT_TOL) return null
        }

        // Verify opposite edges match in length
        val tol02 = max(5.0, 0.01 * max(edgeLengths[0], edgeLengths[2]))
        val tol13 = max(5.0, 0.01 * max(edgeLengths[1], edgeLengths[3]))
        if (abs(edgeLengths[0] - edgeLengths[2]) > tol02) return null
        if (abs(edgeLengths[1] - edgeLengths[3]) > tol13) return null

        // Locate the top-left corner (min Y, tie-broken by min X; fallback to closest to bbox top-left)
        val minX = corners.minOf { it.x }
        val minY = corners.minOf { it.y }
        val topCandidates = corners.indices.filter { abs(corners[it].y - minY) <= 5.0 }
        val topLeftIdx = if (topCandidates.isNotEmpty()) {
            topCandidates.minBy { corners[it].x }
        } else {
            val bboxTopLeft = PointMm(minX, minY)
            corners.indices.minWith(
                compareBy<Int> { corners[it].distanceTo(bboxTopLeft) }
                    .thenBy { corners[it].y }
                    .thenBy { corners[it].x }
            )
        }

        val topLeft = corners[topLeftIdx]
        val adjA = corners[(topLeftIdx + 1) % 4]
        val adjB = corners[(topLeftIdx + 3) % 4]
        val vecA = adjA - topLeft
        val vecB = adjB - topLeft

        // Assign Width to the more horizontal edge from top-left, Length to the more vertical edge
        val (widthVec, lengthVec) = if (abs(vecA.x) >= abs(vecB.x)) {
            vecA to vecB
        } else {
            vecB to vecA
        }

        val widthMm = hypot(widthVec.x, widthVec.y)
        val lengthMm = hypot(lengthVec.x, lengthVec.y)
        if (widthMm < GeometryEngine.MIN_WALL_LENGTH_MM || lengthMm < GeometryEngine.MIN_WALL_LENGTH_MM) {
            return null
        }

        return RectangularRoomMetrics(
            topLeftMm = topLeft,
            widthDir = PointMm(widthVec.x / widthMm, widthVec.y / widthMm),
            lengthDir = PointMm(lengthVec.x / lengthMm, lengthVec.y / lengthMm),
            widthMm = widthMm,
            lengthMm = lengthMm
        )
    }

    /**
     * Resizes a rectangular room along [axis] to [newDimensionMm], anchoring the top-left corner,
     * moving the opposite wall, stretching/shrinking side and connected walls, keeping doors and
     * windows attached, updating shared adjacent room polygons, and blocking if any affected
     * object is locked or would become invalid.
     */
    fun resizeRectangularRoom(
        project: Project,
        roomId: String,
        axis: RoomDimensionAxis,
        newDimensionMm: Double
    ): RoomResizeResult {
        val room = project.rooms.firstOrNull { it.id == roomId }
            ?: return RoomResizeResult.Blocked("Room not found")
        if (room.isLocked) {
            return RoomResizeResult.Blocked("Room is locked — unlock first to resize")
        }
        val metrics = analyzeRectangularRoom(room.polygonMm)
            ?: return RoomResizeResult.Blocked("Only rectangular rooms can be resized by width or length")

        if (!newDimensionMm.isFinite() || newDimensionMm < MIN_ROOM_SIDE_MM || newDimensionMm > MAX_ROOM_SIDE_MM) {
            return RoomResizeResult.Blocked("Dimension must be between 20 cm and 50 m")
        }

        val axisDir: PointMm
        val perpDir: PointMm
        val oldSpanMm: Double
        val perpSpanMm: Double
        if (axis == RoomDimensionAxis.WIDTH) {
            axisDir = metrics.widthDir
            perpDir = metrics.lengthDir
            oldSpanMm = metrics.widthMm
            perpSpanMm = metrics.lengthMm
        } else {
            axisDir = metrics.lengthDir
            perpDir = metrics.widthDir
            oldSpanMm = metrics.lengthMm
            perpSpanMm = metrics.widthMm
        }

        val deltaMm = newDimensionMm - oldSpanMm
        if (abs(deltaMm) < 0.5) {
            return RoomResizeResult.Success(project)
        }

        val deltaVec = PointMm(axisDir.x * deltaMm, axisDir.y * deltaMm)
        val topLeft = metrics.topLeftMm

        fun uOf(p: PointMm): Double = (p.x - topLeft.x) * axisDir.x + (p.y - topLeft.y) * axisDir.y
        fun vOf(p: PointMm): Double = (p.x - topLeft.x) * perpDir.x + (p.y - topLeft.y) * perpDir.y
        fun isOnMovingBoundary(p: PointMm): Boolean {
            val u = uOf(p)
            val v = vOf(p)
            return abs(u - oldSpanMm) <= BOUNDARY_TOL_MM &&
                v >= -BOUNDARY_TOL_MM &&
                v <= perpSpanMm + BOUNDARY_TOL_MM
        }

        // 1. Update walls touching the moving opposite boundary
        data class WallChange(
            val oldWall: Wall,
            val newWall: Wall,
            val moveStart: Boolean,
            val moveEnd: Boolean
        )

        val wallChanges = HashMap<String, WallChange>()
        val updatedWalls = ArrayList<Wall>(project.walls.size)
        for (wall in project.walls) {
            val moveStart = isOnMovingBoundary(wall.startMm)
            val moveEnd = isOnMovingBoundary(wall.endMm)
            if (!moveStart && !moveEnd) {
                updatedWalls.add(wall)
                continue
            }
            if (wall.isLocked) {
                return RoomResizeResult.Blocked("Cannot resize: a connected wall is locked")
            }
            val newStart = if (moveStart) wall.startMm + deltaVec else wall.startMm
            val newEnd = if (moveEnd) wall.endMm + deltaVec else wall.endMm
            if (newStart.distanceTo(newEnd) < GeometryEngine.MIN_WALL_LENGTH_MM) {
                return RoomResizeResult.Blocked("Cannot resize: a connected wall would become too short")
            }
            val updated = wall.copy(startMm = newStart, endMm = newEnd)
            updatedWalls.add(updated)
            wallChanges[wall.id] = WallChange(wall, updated, moveStart, moveEnd)
        }

        // 2. Keep doors & windows attached to moved / stretched / shrunk walls
        val updatedOpenings = ArrayList<com.example.model.WallOpening>(project.openings.size)
        for (opening in project.openings) {
            val change = wallChanges[opening.wallId]
            if (change == null) {
                updatedOpenings.add(opening)
                continue
            }
            val bothMoved = change.moveStart && change.moveEnd
            if (bothMoved) {
                // Translating opposite wall: opening rides along at identical offset
                if (opening.isLocked) {
                    return RoomResizeResult.Blocked(
                        "Cannot resize: a locked ${opening.kind.displayName.lowercase()} is on the moving wall"
                    )
                }
                updatedOpenings.add(opening)
                continue
            }

            // Stretching or shrinking wall: preserve world position and clamp inside new wall length
            val oldWall = change.oldWall
            val newWall = change.newWall
            val oldLen = oldWall.lengthMm.coerceAtLeast(1e-6)
            val newLen = newWall.lengthMm.coerceAtLeast(1e-6)
            if (newLen < opening.widthMm + 80.0) {
                return RoomResizeResult.Blocked(
                    "Cannot resize: wall would be too short for attached ${opening.kind.displayName.lowercase()}"
                )
            }
            val oldUx = (oldWall.endMm.x - oldWall.startMm.x) / oldLen
            val oldUy = (oldWall.endMm.y - oldWall.startMm.y) / oldLen
            val oldCenter = PointMm(
                x = oldWall.startMm.x + oldUx * opening.offsetAlongWallMm,
                y = oldWall.startMm.y + oldUy * opening.offsetAlongWallMm
            )
            val newUx = (newWall.endMm.x - newWall.startMm.x) / newLen
            val newUy = (newWall.endMm.y - newWall.startMm.y) / newLen
            val projectedOffset = (oldCenter.x - newWall.startMm.x) * newUx +
                (oldCenter.y - newWall.startMm.y) * newUy
            val clampedOffset = ObjectSnapEngine.clampOpeningOffset(projectedOffset, opening.widthMm, newLen)
            if (opening.isLocked && abs(clampedOffset - projectedOffset) > 1.0) {
                return RoomResizeResult.Blocked(
                    "Cannot resize: a locked ${opening.kind.displayName.lowercase()} blocks shrinking this wall"
                )
            }
            updatedOpenings.add(opening.copy(offsetAlongWallMm = clampedOffset))
        }

        // 3. Update the resized room polygon and any adjacent rooms sharing the moving boundary
        val updatedRooms = ArrayList<com.example.model.Room>(project.rooms.size)
        for (r in project.rooms) {
            val touchesMovingEdge = r.polygonMm.any { isOnMovingBoundary(it) }
            if (!touchesMovingEdge) {
                updatedRooms.add(r)
                continue
            }
            if (r.id != roomId && r.isLocked) {
                return RoomResizeResult.Blocked("Cannot resize: adjacent room \"${r.name}\" is locked")
            }
            val newPoly = r.polygonMm.map { pt ->
                if (isOnMovingBoundary(pt)) pt + deltaVec else pt
            }
            if (GeometryEngine.polygonAreaSqM(newPoly) < 0.04) {
                return RoomResizeResult.Blocked("Cannot resize past adjacent room \"${r.name}\"")
            }
            updatedRooms.add(r.copy(polygonMm = newPoly))
        }

        // 4. Keep unlocked dimension lines anchored to the moving room boundary in sync
        val updatedDimensions = project.dimensions.map { dim ->
            if (dim.isLocked) {
                dim
            } else {
                val ms = isOnMovingBoundary(dim.startMm)
                val me = isOnMovingBoundary(dim.endMm)
                if (!ms && !me) {
                    dim
                } else {
                    val ns = if (ms) dim.startMm + deltaVec else dim.startMm
                    val ne = if (me) dim.endMm + deltaVec else dim.endMm
                    if (ns.distanceTo(ne) >= 10.0) dim.copy(startMm = ns, endMm = ne) else dim
                }
            }
        }

        return RoomResizeResult.Success(
            project.copy(
                walls = updatedWalls,
                openings = updatedOpenings,
                rooms = updatedRooms,
                dimensions = updatedDimensions
            )
        )
    }

    private fun simplifyPolygonToCorners(polygonMm: List<PointMm>): List<PointMm> {
        if (polygonMm.size < 3) return polygonMm
        val deduped = ArrayList<PointMm>(polygonMm.size)
        for (pt in polygonMm) {
            if (deduped.isEmpty() || deduped.last().distanceTo(pt) >= 1.0) {
                deduped.add(pt)
            }
        }
        if (deduped.size > 1 && deduped.first().distanceTo(deduped.last()) < 1.0) {
            deduped.removeAt(deduped.lastIndex)
        }
        if (deduped.size < 3) return deduped

        // Iteratively remove collinear midpoint vertices along straight walls
        val result = deduped.toMutableList()
        var changed = true
        while (changed && result.size >= 4) {
            changed = false
            var i = 0
            while (i < result.size && result.size >= 4) {
                val prev = result[(i - 1 + result.size) % result.size]
                val curr = result[i]
                val next = result[(i + 1) % result.size]
                val distToChord = GeometryEngine.distancePointToSegmentMm(curr, prev, next)
                val v1 = curr - prev
                val v2 = next - curr
                val dot = v1.x * v2.x + v1.y * v2.y
                if (distToChord < 2.0 && dot > 0.0) {
                    result.removeAt(i)
                    changed = true
                } else {
                    i++
                }
            }
        }
        return result
    }
}
