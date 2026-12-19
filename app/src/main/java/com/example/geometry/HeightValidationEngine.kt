package com.example.geometry

import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.UnitSystem
import com.example.model.Wall

/**
 * Resolves real-world vertical heights (room ceilings, wall effective heights) and validates
 * positive dimensions, non-negative elevations, and ceiling clearance constraints.
 */
object HeightValidationEngine {

    private const val WALL_ROOM_ASSOCIATION_TOLERANCE_MM = 180.0
    private const val CEILING_EPSILON_MM = 0.5

    /**
     * Resolves the ceiling height governing a wall (ignoring any explicit override on the wall itself).
     * Uses the tallest adjacent/containing room's ceiling height so shared walls never leave a gap,
     * falling back to the project's default ceiling height.
     */
    fun resolveProjectDefaultCeilingMm(settings: ProjectSettings): Double {
        val defaultCeiling = com.example.model.DefaultHeightsMm().ceilingHeightMm
        val heightsCeiling = settings.defaultHeights.ceilingHeightMm
        val wallHeightFallback = settings.defaultWallHeightMm
        val resolved = if (
            kotlin.math.abs(heightsCeiling - defaultCeiling) < 0.5 &&
            kotlin.math.abs(wallHeightFallback - defaultCeiling) > 0.5 &&
            wallHeightFallback > 100.0
        ) {
            wallHeightFallback
        } else {
            heightsCeiling
        }
        return resolved.coerceAtLeast(100.0)
    }

    fun resolveCeilingForWallMm(
        wall: Wall,
        rooms: List<Room>,
        settings: ProjectSettings
    ): Double {
        val adjacentRooms = rooms.filter { room -> isWallAssociatedWithRoom(wall, room) }
        if (adjacentRooms.isNotEmpty()) {
            return adjacentRooms.maxOf { it.ceilingHeightMm }.coerceAtLeast(100.0)
        }
        return resolveProjectDefaultCeilingMm(settings)
    }

    /**
     * Resolves a wall's actual 3D height in mm: explicit override if set (e.g. half wall),
     * otherwise automatically follows the associated room's ceiling height (or default ceiling).
     */
    fun resolveWallEffectiveHeightMm(
        wall: Wall,
        rooms: List<Room>,
        settings: ProjectSettings
    ): Double {
        val override = wall.heightMm
        if (override != null && override > 0.0) {
            return override
        }
        return resolveCeilingForWallMm(wall, rooms, settings)
    }

    /**
     * Resolves the ceiling height at a 2D plan coordinate (smallest enclosing room's ceiling,
     * or project default ceiling if outside all rooms).
     */
    fun resolveCeilingAtPointMm(
        pointMm: PointMm,
        rooms: List<Room>,
        settings: ProjectSettings
    ): Double {
        val enclosing = rooms
            .filter { it.polygonMm.size >= 3 && GeometryEngine.isPointInPolygon(pointMm, it.polygonMm) }
            .minByOrNull { GeometryEngine.polygonAreaSqM(it.polygonMm) }
        return (enclosing?.ceilingHeightMm ?: resolveProjectDefaultCeilingMm(settings)).coerceAtLeast(100.0)
    }

    fun isWallAssociatedWithRoom(wall: Wall, room: Room): Boolean {
        val poly = room.polygonMm
        if (poly.size < 3) return false
        val mid = wall.midpointMm
        if (GeometryEngine.isPointInPolygon(mid, poly)) return true
        var minEdgeDist = Double.POSITIVE_INFINITY
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val dMid = GeometryEngine.distancePointToSegmentMm(mid, a, b)
            if (dMid < minEdgeDist) minEdgeDist = dMid
        }
        if (minEdgeDist <= WALL_ROOM_ASSOCIATION_TOLERANCE_MM) return true
        // Also check if both endpoints lie near the room boundary
        var dStart = Double.POSITIVE_INFINITY
        var dEnd = Double.POSITIVE_INFINITY
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            dStart = minOf(dStart, GeometryEngine.distancePointToSegmentMm(wall.startMm, a, b))
            dEnd = minOf(dEnd, GeometryEngine.distancePointToSegmentMm(wall.endMm, a, b))
        }
        return dStart <= WALL_ROOM_ASSOCIATION_TOLERANCE_MM && dEnd <= WALL_ROOM_ASSOCIATION_TOLERANCE_MM
    }

    fun validatePositiveDimension(valueMm: Double?, label: String): String? {
        if (valueMm == null || !valueMm.isFinite() || valueMm <= 0.0) {
            return "$label must be greater than 0."
        }
        return null
    }

    fun validateHeightAndElevation(
        heightMm: Double?,
        elevationMm: Double?,
        maxCeilingMm: Double,
        unitSystem: UnitSystem,
        decimals: Int,
        ceilingLabel: String = "ceiling"
    ): String? {
        if (heightMm == null || !heightMm.isFinite() || heightMm <= 0.0) {
            return "Height must be greater than 0."
        }
        if (elevationMm == null || !elevationMm.isFinite() || elevationMm < 0.0) {
            return "Elevation cannot be negative (0 or above)."
        }
        val topMm = elevationMm + heightMm
        if (topMm > maxCeilingMm + CEILING_EPSILON_MM) {
            val topStr = GeometryEngine.formatLength(topMm, unitSystem, decimals)
            val ceilStr = GeometryEngine.formatLength(maxCeilingMm, unitSystem, decimals)
            return "Elevation + height ($topStr) exceeds $ceilingLabel ($ceilStr)."
        }
        return null
    }

    /**
     * Validates a wall's explicit height override against its hosted openings.
     */
    fun validateWallHeight(
        wall: Wall,
        newHeightMm: Double?,
        project: Project
    ): String? {
        if (newHeightMm != null && (!newHeightMm.isFinite() || newHeightMm <= 0.0)) {
            return "Wall height must be greater than 0."
        }
        val effectiveHeightMm = newHeightMm ?: resolveWallEffectiveHeightMm(
            wall = wall.copy(heightMm = null),
            rooms = project.rooms,
            settings = project.settings
        )
        val unit = project.settings.unitSystem
        val dec = project.settings.dimensionDecimals
        val wallOpenings = project.openings.filter { it.wallId == wall.id }
        for (op in wallOpenings) {
            val topMm = op.sillHeightMm + op.heightMm
            if (topMm > effectiveHeightMm + CEILING_EPSILON_MM) {
                val topStr = GeometryEngine.formatLength(topMm, unit, dec)
                val wallStr = GeometryEngine.formatLength(effectiveHeightMm, unit, dec)
                return "Wall height ($wallStr) is below ${op.kind.displayName.lowercase()} top ($topStr)."
            }
        }
        return null
    }

    /**
     * Validates a room's ceiling height against positive constraint and contained items/openings.
     */
    fun validateRoomCeilingHeight(
        room: Room,
        newCeilingHeightMm: Double?,
        project: Project
    ): String? {
        if (newCeilingHeightMm == null || !newCeilingHeightMm.isFinite() || newCeilingHeightMm <= 0.0) {
            return "Ceiling height must be greater than 0."
        }
        val unit = project.settings.unitSystem
        val dec = project.settings.dimensionDecimals
        for (item in project.furniture) {
            if (GeometryEngine.isPointInPolygon(item.centerMm, room.polygonMm)) {
                val topMm = item.elevationMm + item.heightMm
                if (topMm > newCeilingHeightMm + CEILING_EPSILON_MM) {
                    val topStr = GeometryEngine.formatLength(topMm, unit, dec)
                    val ceilStr = GeometryEngine.formatLength(newCeilingHeightMm, unit, dec)
                    return "Ceiling ($ceilStr) is lower than ${item.name} ($topStr)."
                }
            }
        }
        // Validate openings hosted on auto-height walls whose effective height is lowered by this room
        if (project.openings.isNotEmpty()) {
            val updatedRooms = project.rooms.map { r ->
                if (r.id == room.id) r.copy(ceilingHeightMm = newCeilingHeightMm) else r
            }
            val wallsById = project.walls.associateBy { it.id }
            for (op in project.openings) {
                val hostWall = wallsById[op.wallId] ?: continue
                if (hostWall.heightMm != null) continue // Explicit wall height override does not follow room ceiling
                val oldWallH = resolveWallEffectiveHeightMm(hostWall, project.rooms, project.settings)
                val newWallH = resolveWallEffectiveHeightMm(hostWall, updatedRooms, project.settings)
                if (newWallH < oldWallH - CEILING_EPSILON_MM) {
                    val topMm = op.sillHeightMm + op.heightMm
                    if (topMm > newWallH + CEILING_EPSILON_MM) {
                        val topStr = GeometryEngine.formatLength(topMm, unit, dec)
                        val ceilStr = GeometryEngine.formatLength(newCeilingHeightMm, unit, dec)
                        return "Ceiling ($ceilStr) is lower than ${op.kind.displayName.lowercase()} top ($topStr)."
                    }
                }
            }
        }
        return null
    }
}
