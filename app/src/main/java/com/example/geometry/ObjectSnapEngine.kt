package com.example.geometry

import com.example.model.AlignOption
import com.example.model.AlignmentGuideLine
import com.example.model.DistributeOption
import com.example.model.FurnitureItem
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.SelectionTarget
import com.example.model.Wall
import com.example.model.WallOpening
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

data class RectMm(
    val minX: Double,
    val minY: Double,
    val maxX: Double,
    val maxY: Double
) {
    val width: Double get() = maxX - minX
    val height: Double get() = maxY - minY
    val centerX: Double get() = (minX + maxX) * 0.5
    val centerY: Double get() = (minY + maxY) * 0.5

    fun intersects(other: RectMm): Boolean {
        return maxX >= other.minX && minX <= other.maxX && maxY >= other.minY && minY <= other.maxY
    }

    fun contains(p: PointMm): Boolean {
        return p.x in minX..maxX && p.y in minY..maxY
    }
}

data class OpeningWorldGeometry(
    val opening: WallOpening,
    val wall: Wall,
    val startMm: PointMm,
    val endMm: PointMm,
    val centerMm: PointMm,
    val tangentX: Double,
    val tangentY: Double,
    val normalX: Double,
    val normalY: Double,
    val hingeMm: PointMm,
    val latchMm: PointMm,
    val openLeafTipMm: PointMm,
    val effectiveWidthMm: Double
)

data class SnapPositionResult(
    val snappedCenterMm: PointMm,
    val guides: List<AlignmentGuideLine>
)

/**
 * Pure millimetre geometry engine for Doors/Windows, Furniture OBBs,
 * live wall/object snapping with alignment guide lines, marquee selection,
 * and multi-select Align & Distribute operations.
 */
object ObjectSnapEngine {

    // -------------------------------------------------------------------------
    // Wall Openings (Doors & Windows)
    // -------------------------------------------------------------------------

    fun clampOpeningOffset(offsetMm: Double, widthMm: Double, wallLengthMm: Double): Double {
        if (wallLengthMm <= 1.0) return 0.0
        val effectiveHalf = min(widthMm * 0.5, wallLengthMm * 0.48)
        return offsetMm.coerceIn(effectiveHalf, max(effectiveHalf, wallLengthMm - effectiveHalf))
    }

    fun projectOffsetAlongWall(
        pointMm: PointMm,
        wall: Wall,
        widthMm: Double,
        snapStepMm: Double?
    ): Double {
        val len = wall.lengthMm
        if (len < 1e-6) return 0.0
        val tx = (wall.endMm.x - wall.startMm.x) / len
        val ty = (wall.endMm.y - wall.startMm.y) / len
        var proj = (pointMm.x - wall.startMm.x) * tx + (pointMm.y - wall.startMm.y) * ty
        if (snapStepMm != null && snapStepMm > 0.0) {
            proj = round(proj / snapStepMm) * snapStepMm
        }
        return clampOpeningOffset(proj, widthMm, len)
    }

    fun openingWorldGeometry(opening: WallOpening, wall: Wall): OpeningWorldGeometry? {
        val wallLen = wall.lengthMm
        if (wallLen < 50.0) return null
        val tx = (wall.endMm.x - wall.startMm.x) / wallLen
        val ty = (wall.endMm.y - wall.startMm.y) / wallLen
        // Unit normal rotated +90 deg
        val nx = -ty
        val ny = tx

        val effectiveW = min(opening.widthMm, wallLen * 0.96)
        val clampedOffset = clampOpeningOffset(opening.offsetAlongWallMm, effectiveW, wallLen)
        val halfW = effectiveW * 0.5

        val center = PointMm(wall.startMm.x + tx * clampedOffset, wall.startMm.y + ty * clampedOffset)
        val start = PointMm(center.x - tx * halfW, center.y - ty * halfW)
        val end = PointMm(center.x + tx * halfW, center.y + ty * halfW)

        val hinge = if (opening.hingeAtStart) start else end
        val latch = if (opening.hingeAtStart) end else start
        val sideSign = if (opening.swingSide >= 0) 1.0 else -1.0
        val openTip = PointMm(
            x = hinge.x + nx * sideSign * effectiveW,
            y = hinge.y + ny * sideSign * effectiveW
        )

        return OpeningWorldGeometry(
            opening = opening,
            wall = wall,
            startMm = start,
            endMm = end,
            centerMm = center,
            tangentX = tx,
            tangentY = ty,
            normalX = nx,
            normalY = ny,
            hingeMm = hinge,
            latchMm = latch,
            openLeafTipMm = openTip,
            effectiveWidthMm = effectiveW
        )
    }

    fun hitTestAllOpenings(
        pointMm: PointMm,
        openings: List<WallOpening>,
        walls: List<Wall>,
        extraToleranceMm: Double
    ): List<WallOpening> {
        val wallsById = walls.associateBy { it.id }
        val matches = mutableListOf<Pair<WallOpening, Double>>()
        for (op in openings) {
            val wall = wallsById[op.wallId] ?: continue
            val geom = openingWorldGeometry(op, wall) ?: continue
            val segDist = GeometryEngine.distancePointToSegmentMm(pointMm, geom.startMm, geom.endMm)
            val dist = if (op.kind == com.example.model.OpeningKind.DOOR) {
                val leafDist = GeometryEngine.distancePointToSegmentMm(pointMm, geom.hingeMm, geom.openLeafTipMm)
                min(segDist, leafDist)
            } else {
                segDist
            }
            val threshold = max(wall.thicknessMm * 0.55, 50.0) + extraToleranceMm
            if (dist <= threshold) {
                matches.add(op to dist)
            }
        }
        return matches.sortedBy { it.second }.map { it.first }
    }

    fun hitTestOpening(
        pointMm: PointMm,
        openings: List<WallOpening>,
        walls: List<Wall>,
        extraToleranceMm: Double
    ): WallOpening? {
        return hitTestAllOpenings(pointMm, openings, walls, extraToleranceMm).firstOrNull()
    }

    // -------------------------------------------------------------------------
    // Furniture Oriented Geometry & Handles
    // -------------------------------------------------------------------------

    fun furnitureCornersMm(item: FurnitureItem): List<PointMm> {
        val rad = Math.toRadians(item.rotationDeg.toDouble())
        val cosA = cos(rad)
        val sinA = sin(rad)
        val hw = item.widthMm * 0.5
        val hd = item.depthMm * 0.5

        fun localToWorld(lx: Double, ly: Double): PointMm = PointMm(
            x = item.centerMm.x + lx * cosA - ly * sinA,
            y = item.centerMm.y + lx * sinA + ly * cosA
        )
        return listOf(
            localToWorld(-hw, -hd), // top-left
            localToWorld(hw, -hd),  // top-right
            localToWorld(hw, hd),   // bottom-right (resize handle)
            localToWorld(-hw, hd)   // bottom-left
        )
    }

    fun furnitureAabbMm(item: FurnitureItem): RectMm {
        val corners = furnitureCornersMm(item)
        return RectMm(
            minX = corners.minOf { it.x },
            minY = corners.minOf { it.y },
            maxX = corners.maxOf { it.x },
            maxY = corners.maxOf { it.y }
        )
    }

    fun furnitureResizeHandleMm(item: FurnitureItem): PointMm = furnitureCornersMm(item)[2]

    fun furnitureRotateHandleMm(item: FurnitureItem, stemLengthMm: Double): PointMm {
        val rad = Math.toRadians(item.rotationDeg.toDouble())
        val sinA = sin(rad)
        val cosA = cos(rad)
        val ly = -(item.depthMm * 0.5 + stemLengthMm)
        return PointMm(
            x = item.centerMm.x - ly * sinA,
            y = item.centerMm.y + ly * cosA
        )
    }

    fun hitTestAllFurniture(
        pointMm: PointMm,
        furniture: List<FurnitureItem>,
        extraToleranceMm: Double
    ): List<FurnitureItem> {
        val inside = mutableListOf<FurnitureItem>()
        val near = mutableListOf<Pair<FurnitureItem, Double>>()
        // Check topmost (last drawn) first
        for (i in furniture.lastIndex downTo 0) {
            val item = furniture[i]
            val dx = pointMm.x - item.centerMm.x
            val dy = pointMm.y - item.centerMm.y
            val rad = Math.toRadians(-item.rotationDeg.toDouble())
            val lx = dx * cos(rad) - dy * sin(rad)
            val ly = dx * sin(rad) + dy * cos(rad)
            val halfW = item.widthMm * 0.5
            val halfD = item.depthMm * 0.5
            val outX = max(0.0, abs(lx) - halfW)
            val outY = max(0.0, abs(ly) - halfD)
            val boxDist = hypot(outX, outY)
            if (boxDist <= 1e-6) {
                inside.add(item)
            } else if (boxDist <= extraToleranceMm) {
                near.add(item to boxDist)
            }
        }
        return inside + near.sortedBy { it.second }.map { it.first }
    }

    fun hitTestFurniture(
        pointMm: PointMm,
        furniture: List<FurnitureItem>,
        extraToleranceMm: Double
    ): FurnitureItem? {
        return hitTestAllFurniture(pointMm, furniture, extraToleranceMm).firstOrNull()
    }

    /**
     * Returns all overlapping selectable objects at [pointMm] within [toleranceMm] in the exact
     * required priority order:
     * door/window -> label -> dimension -> furniture -> wall -> freehand -> room.
     */
    fun hitTestAllOrdered(
        project: Project,
        pointMm: PointMm,
        toleranceMm: Double
    ): List<SelectionTarget> {
        val hits = ArrayList<SelectionTarget>()
        hitTestAllOpenings(pointMm, project.openings, project.walls, toleranceMm)
            .forEach { hits.add(SelectionTarget.OpeningTarget(it.id)) }
        GeometryEngine.hitTestAllLabels(pointMm, project.labels, toleranceMm)
            .forEach { hits.add(SelectionTarget.LabelTarget(it.id)) }
        GeometryEngine.hitTestAllDimensions(pointMm, project.dimensions, toleranceMm)
            .forEach { hits.add(SelectionTarget.DimensionTarget(it.id)) }
        hitTestAllFurniture(pointMm, project.furniture, toleranceMm)
            .forEach { hits.add(SelectionTarget.FurnitureTarget(it.id)) }
        GeometryEngine.hitTestAllWalls(pointMm, project.walls, toleranceMm)
            .forEach { hits.add(SelectionTarget.WallTarget(it.id)) }
        GeometryEngine.hitTestAllFreehandNotes(pointMm, project.freehandNotes, toleranceMm)
            .forEach { hits.add(SelectionTarget.NoteTarget(it.id)) }
        GeometryEngine.hitTestAllRooms(pointMm, project.rooms, toleranceMm)
            .forEach { hits.add(SelectionTarget.RoomTarget(it.id)) }
        return hits
    }

    /**
     * Hit-test for walls, doors, and windows, prioritizing doors/windows over their host wall.
     */
    fun hitTestWallOrOpening(
        project: Project,
        pointMm: PointMm,
        toleranceMm: Double
    ): SelectionTarget? {
        hitTestOpening(pointMm, project.openings, project.walls, toleranceMm)?.let {
            return SelectionTarget.OpeningTarget(it.id)
        }
        GeometryEngine.hitTestWall(pointMm, project.walls, toleranceMm)?.let {
            return SelectionTarget.WallTarget(it.id)
        }
        return null
    }

    fun resizeFurnitureFromCorner(
        item: FurnitureItem,
        pointerMm: PointMm,
        snapStepMm: Double?
    ): FurnitureItem {
        val dx = pointerMm.x - item.centerMm.x
        val dy = pointerMm.y - item.centerMm.y
        val rad = Math.toRadians(-item.rotationDeg.toDouble())
        val lx = abs(dx * cos(rad) - dy * sin(rad))
        val ly = abs(dx * sin(rad) + dy * cos(rad))
        var newW = (lx * 2.0).coerceIn(200.0, 8000.0)
        var newD = (ly * 2.0).coerceIn(200.0, 8000.0)
        if (snapStepMm != null && snapStepMm > 0.0) {
            newW = max(200.0, round(newW / snapStepMm) * snapStepMm)
            newD = max(200.0, round(newD / snapStepMm) * snapStepMm)
        }
        return item.copy(widthMm = newW, depthMm = newD)
    }

    fun rotateFurnitureToward(
        item: FurnitureItem,
        pointerMm: PointMm,
        angleSnapStepDeg: Double?
    ): FurnitureItem {
        val angleRad = atan2(pointerMm.y - item.centerMm.y, pointerMm.x - item.centerMm.x)
        // Rotate handle sits at -90 deg in local frame
        var deg = Math.toDegrees(angleRad) + 90.0
        if (angleSnapStepDeg != null && angleSnapStepDeg > 0.0) {
            deg = round(deg / angleSnapStepDeg) * angleSnapStepDeg
        }
        val normalized = (((deg % 360.0) + 360.0) % 360.0).toFloat()
        return item.copy(rotationDeg = normalized)
    }

    // -------------------------------------------------------------------------
    // Object Snapping to Walls & Other Objects + Alignment Guide Lines
    // -------------------------------------------------------------------------

    fun snapFurniturePosition(
        candidate: FurnitureItem,
        walls: List<Wall>,
        otherFurniture: List<FurnitureItem>,
        snapToleranceMm: Double
    ): SnapPositionResult {
        val box = furnitureAabbMm(candidate)
        var bestDx = 0.0
        var bestDxDist = snapToleranceMm
        var guideX: AlignmentGuideLine? = null

        var bestDy = 0.0
        var bestDyDist = snapToleranceMm
        var guideY: AlignmentGuideLine? = null

        fun considerX(delta: Double, lineX: Double, spanMinY: Double, spanMaxY: Double, isWall: Boolean) {
            val d = abs(delta)
            // Slightly prefer wall flush snaps when equally close
            val weighted = if (isWall) d * 0.88 else d
            if (weighted < bestDxDist) {
                bestDxDist = weighted
                bestDx = delta
                guideX = AlignmentGuideLine(
                    startMm = PointMm(lineX, min(box.minY, spanMinY) - 180.0),
                    endMm = PointMm(lineX, max(box.maxY, spanMaxY) + 180.0),
                    isWallSnap = isWall
                )
            }
        }

        fun considerY(delta: Double, lineY: Double, spanMinX: Double, spanMaxX: Double, isWall: Boolean) {
            val d = abs(delta)
            val weighted = if (isWall) d * 0.88 else d
            if (weighted < bestDyDist) {
                bestDyDist = weighted
                bestDy = delta
                guideY = AlignmentGuideLine(
                    startMm = PointMm(min(box.minX, spanMinX) - 180.0, lineY),
                    endMm = PointMm(max(box.maxX, spanMaxX) + 180.0, lineY),
                    isWallSnap = isWall
                )
            }
        }

        // 1. Snap flush against Wall faces (vertical & horizontal walls)
        for (wall in walls) {
            val halfT = wall.thicknessMm * 0.5
            val isVertical = abs(wall.startMm.x - wall.endMm.x) < 12.0
            val isHorizontal = abs(wall.startMm.y - wall.endMm.y) < 12.0

            if (isVertical) {
                val wx = (wall.startMm.x + wall.endMm.x) * 0.5
                val wMinY = min(wall.startMm.y, wall.endMm.y)
                val wMaxY = max(wall.startMm.y, wall.endMm.y)
                if (box.maxY >= wMinY - 400.0 && box.minY <= wMaxY + 400.0) {
                    val rightFace = wx + halfT
                    val leftFace = wx - halfT
                    // Snap left edge of furniture to right face of wall
                    considerX(rightFace - box.minX, rightFace, wMinY, wMaxY, isWall = true)
                    // Snap right edge of furniture to left face of wall
                    considerX(leftFace - box.maxX, leftFace, wMinY, wMaxY, isWall = true)
                }
            }
            if (isHorizontal) {
                val wy = (wall.startMm.y + wall.endMm.y) * 0.5
                val wMinX = min(wall.startMm.x, wall.endMm.x)
                val wMaxX = max(wall.startMm.x, wall.endMm.x)
                if (box.maxX >= wMinX - 400.0 && box.minX <= wMaxX + 400.0) {
                    val bottomFace = wy + halfT
                    val topFace = wy - halfT
                    // Snap top edge of furniture to bottom face of wall
                    considerY(bottomFace - box.minY, bottomFace, wMinX, wMaxX, isWall = true)
                    // Snap bottom edge of furniture to top face of wall
                    considerY(topFace - box.maxY, topFace, wMinX, wMaxX, isWall = true)
                }
            }
        }

        // 2. Snap to Other Furniture Items (edges, centers, and flush side-by-side contact)
        for (other in otherFurniture) {
            if (other.id == candidate.id) continue
            val ob = furnitureAabbMm(other)

            // X alignments
            considerX(ob.minX - box.minX, ob.minX, ob.minY, ob.maxY, isWall = false)
            considerX(ob.centerX - box.centerX, ob.centerX, ob.minY, ob.maxY, isWall = false)
            considerX(ob.maxX - box.maxX, ob.maxX, ob.minY, ob.maxY, isWall = false)
            considerX(ob.maxX - box.minX, ob.maxX, ob.minY, ob.maxY, isWall = false)
            considerX(ob.minX - box.maxX, ob.minX, ob.minY, ob.maxY, isWall = false)

            // Y alignments
            considerY(ob.minY - box.minY, ob.minY, ob.minX, ob.maxX, isWall = false)
            considerY(ob.centerY - box.centerY, ob.centerY, ob.minX, ob.maxX, isWall = false)
            considerY(ob.maxY - box.maxY, ob.maxY, ob.minX, ob.maxX, isWall = false)
            considerY(ob.maxY - box.minY, ob.maxY, ob.minX, ob.maxX, isWall = false)
            considerY(ob.minY - box.maxY, ob.minY, ob.minX, ob.maxX, isWall = false)
        }

        val guides = buildList {
            guideX?.let { add(it) }
            guideY?.let { add(it) }
        }
        return SnapPositionResult(
            snappedCenterMm = PointMm(candidate.centerMm.x + bestDx, candidate.centerMm.y + bestDy),
            guides = guides
        )
    }

    fun snapWallMoveDelta(
        wall: Wall,
        proposedDelta: PointMm,
        otherWalls: List<Wall>,
        snapToleranceMm: Double
    ): Pair<PointMm, List<AlignmentGuideLine>> {
        val movedStart = wall.startMm + proposedDelta
        val movedEnd = wall.endMm + proposedDelta
        var bestDx = 0.0
        var bestDxDist = snapToleranceMm
        var guideX: AlignmentGuideLine? = null

        var bestDy = 0.0
        var bestDyDist = snapToleranceMm
        var guideY: AlignmentGuideLine? = null

        val myPts = listOf(movedStart, movedEnd)
        for (other in otherWalls) {
            if (other.id == wall.id) continue
            for (op in listOf(other.startMm, other.endMm)) {
                for (mp in myPts) {
                    val dx = op.x - mp.x
                    if (abs(dx) < bestDxDist) {
                        bestDxDist = abs(dx)
                        bestDx = dx
                        guideX = AlignmentGuideLine(
                            startMm = PointMm(op.x, min(mp.y, op.y) - 160.0),
                            endMm = PointMm(op.x, max(mp.y, op.y) + 160.0),
                            isWallSnap = true
                        )
                    }
                    val dy = op.y - mp.y
                    if (abs(dy) < bestDyDist) {
                        bestDyDist = abs(dy)
                        bestDy = dy
                        guideY = AlignmentGuideLine(
                            startMm = PointMm(min(mp.x, op.x) - 160.0, op.y),
                            endMm = PointMm(max(mp.x, op.x) + 160.0, op.y),
                            isWallSnap = true
                        )
                    }
                }
            }
        }

        val guides = buildList {
            guideX?.let { add(it) }
            guideY?.let { add(it) }
        }
        return PointMm(proposedDelta.x + bestDx, proposedDelta.y + bestDy) to guides
    }

    // -------------------------------------------------------------------------
    // Marquee Multi-Selection & Align / Distribute Engine
    // -------------------------------------------------------------------------

    fun targetsInMarquee(project: Project, marquee: RectMm): Set<SelectionTarget> {
        val wallsById = project.walls.associateBy { it.id }
        val result = mutableSetOf<SelectionTarget>()

        project.furniture.forEach { item ->
            if (furnitureAabbMm(item).intersects(marquee)) {
                result.add(SelectionTarget.FurnitureTarget(item.id))
            }
        }
        project.openings.forEach { op ->
            val wall = wallsById[op.wallId] ?: return@forEach
            val geom = openingWorldGeometry(op, wall) ?: return@forEach
            if (marquee.contains(geom.centerMm)) {
                result.add(SelectionTarget.OpeningTarget(op.id))
            }
        }
        project.walls.forEach { wall ->
            val box = RectMm(
                min(wall.startMm.x, wall.endMm.x),
                min(wall.startMm.y, wall.endMm.y),
                max(wall.startMm.x, wall.endMm.x),
                max(wall.startMm.y, wall.endMm.y)
            )
            if (box.intersects(marquee)) {
                result.add(SelectionTarget.WallTarget(wall.id))
            }
        }
        project.labels.forEach { label ->
            if (marquee.contains(label.positionMm)) {
                result.add(SelectionTarget.LabelTarget(label.id))
            }
        }
        project.dimensions.forEach { dim ->
            val mid = PointMm((dim.startMm.x + dim.endMm.x) * 0.5, (dim.startMm.y + dim.endMm.y) * 0.5)
            if (marquee.contains(mid) || marquee.contains(dim.startMm) || marquee.contains(dim.endMm)) {
                result.add(SelectionTarget.DimensionTarget(dim.id))
            }
        }
        project.freehandNotes.forEach { note ->
            if (note.pointsMm.any { marquee.contains(it.toPointMm()) }) {
                result.add(SelectionTarget.NoteTarget(note.id))
            }
        }
        project.rooms.forEach { room ->
            if (room.polygonMm.size >= 3) {
                val center = GeometryEngine.polygonVisualCenterMm(room.polygonMm)
                if (marquee.contains(center) || room.polygonMm.all { marquee.contains(it) }) {
                    result.add(SelectionTarget.RoomTarget(room.id))
                }
            }
        }
        return result
    }

    private data class MovableTargetBox(
        val target: SelectionTarget,
        val box: RectMm
    )

    private fun extractUnlockedMovableBoxes(
        project: Project,
        targets: Set<SelectionTarget>
    ): List<MovableTargetBox> {
        val list = mutableListOf<MovableTargetBox>()
        for (target in targets) {
            when (target) {
                is SelectionTarget.FurnitureTarget -> {
                    val item = project.furniture.firstOrNull { it.id == target.furnitureId && !it.isLocked } ?: continue
                    list.add(MovableTargetBox(target, furnitureAabbMm(item)))
                }
                is SelectionTarget.WallTarget -> {
                    val w = project.walls.firstOrNull { it.id == target.wallId && !it.isLocked } ?: continue
                    list.add(
                        MovableTargetBox(
                            target,
                            RectMm(
                                min(w.startMm.x, w.endMm.x),
                                min(w.startMm.y, w.endMm.y),
                                max(w.startMm.x, w.endMm.x),
                                max(w.startMm.y, w.endMm.y)
                            )
                        )
                    )
                }
                is SelectionTarget.LabelTarget -> {
                    val l = project.labels.firstOrNull { it.id == target.labelId && !it.isLocked } ?: continue
                    list.add(MovableTargetBox(target, RectMm(l.positionMm.x, l.positionMm.y, l.positionMm.x, l.positionMm.y)))
                }
                is SelectionTarget.DimensionTarget -> {
                    val d = project.dimensions.firstOrNull { it.id == target.dimensionId && !it.isLocked } ?: continue
                    list.add(
                        MovableTargetBox(
                            target,
                            RectMm(
                                min(d.startMm.x, d.endMm.x),
                                min(d.startMm.y, d.endMm.y),
                                max(d.startMm.x, d.endMm.x),
                                max(d.startMm.y, d.endMm.y)
                            )
                        )
                    )
                }
                is SelectionTarget.NoteTarget -> {
                    val n = project.freehandNotes.firstOrNull { it.id == target.noteId && !it.isLocked } ?: continue
                    if (n.pointsMm.isEmpty()) continue
                    list.add(
                        MovableTargetBox(
                            target,
                            RectMm(
                                n.pointsMm.minOf { it.x },
                                n.pointsMm.minOf { it.y },
                                n.pointsMm.maxOf { it.x },
                                n.pointsMm.maxOf { it.y }
                            )
                        )
                    )
                }
                is SelectionTarget.RoomTarget, is SelectionTarget.OpeningTarget -> Unit
            }
        }
        return list
    }

    private fun applyTranslationMap(project: Project, deltas: Map<SelectionTarget, PointMm>): Project {
        if (deltas.isEmpty()) return project
        return project.copy(
            furniture = project.furniture.map { item ->
                val d = deltas[SelectionTarget.FurnitureTarget(item.id)]
                if (d != null) item.copy(centerMm = item.centerMm + d) else item
            },
            walls = project.walls.map { wall ->
                val d = deltas[SelectionTarget.WallTarget(wall.id)]
                if (d != null) wall.copy(startMm = wall.startMm + d, endMm = wall.endMm + d) else wall
            },
            labels = project.labels.map { label ->
                val d = deltas[SelectionTarget.LabelTarget(label.id)]
                if (d != null) label.copy(positionMm = label.positionMm + d) else label
            },
            dimensions = project.dimensions.map { dim ->
                val d = deltas[SelectionTarget.DimensionTarget(dim.id)]
                if (d != null) dim.copy(startMm = dim.startMm + d, endMm = dim.endMm + d) else dim
            },
            freehandNotes = project.freehandNotes.map { note ->
                val d = deltas[SelectionTarget.NoteTarget(note.id)]
                if (d != null) {
                    note.copy(pointsMm = note.pointsMm.map { it.copy(x = it.x + d.x, y = it.y + d.y) })
                } else note
            }
        )
    }

    fun alignTargets(
        project: Project,
        targets: Set<SelectionTarget>,
        option: AlignOption
    ): Project {
        val boxes = extractUnlockedMovableBoxes(project, targets)
        if (boxes.size < 2) return project

        val groupMinX = boxes.minOf { it.box.minX }
        val groupMaxX = boxes.maxOf { it.box.maxX }
        val groupCenterX = (groupMinX + groupMaxX) * 0.5
        val groupMinY = boxes.minOf { it.box.minY }
        val groupMaxY = boxes.maxOf { it.box.maxY }
        val groupCenterY = (groupMinY + groupMaxY) * 0.5

        val deltas = HashMap<SelectionTarget, PointMm>(boxes.size)
        for (entry in boxes) {
            val delta = when (option) {
                AlignOption.LEFT -> PointMm(groupMinX - entry.box.minX, 0.0)
                AlignOption.CENTER_H -> PointMm(groupCenterX - entry.box.centerX, 0.0)
                AlignOption.RIGHT -> PointMm(groupMaxX - entry.box.maxX, 0.0)
                AlignOption.TOP -> PointMm(0.0, groupMinY - entry.box.minY)
                AlignOption.MIDDLE_V -> PointMm(0.0, groupCenterY - entry.box.centerY)
                AlignOption.BOTTOM -> PointMm(0.0, groupMaxY - entry.box.maxY)
            }
            deltas[entry.target] = delta
        }
        return applyTranslationMap(project, deltas)
    }

    fun distributeTargets(
        project: Project,
        targets: Set<SelectionTarget>,
        option: DistributeOption
    ): Project {
        val boxes = extractUnlockedMovableBoxes(project, targets)
        if (boxes.size < 3) return project

        val deltas = HashMap<SelectionTarget, PointMm>(boxes.size)
        when (option) {
            DistributeOption.HORIZONTAL -> {
                val sorted = boxes.sortedBy { it.box.centerX }
                val firstCenter = sorted.first().box.centerX
                val lastCenter = sorted.last().box.centerX
                val step = (lastCenter - firstCenter) / (sorted.size - 1)
                for (i in 1 until sorted.lastIndex) {
                    val desiredCenter = firstCenter + step * i
                    deltas[sorted[i].target] = PointMm(desiredCenter - sorted[i].box.centerX, 0.0)
                }
            }
            DistributeOption.VERTICAL -> {
                val sorted = boxes.sortedBy { it.box.centerY }
                val firstCenter = sorted.first().box.centerY
                val lastCenter = sorted.last().box.centerY
                val step = (lastCenter - firstCenter) / (sorted.size - 1)
                for (i in 1 until sorted.lastIndex) {
                    val desiredCenter = firstCenter + step * i
                    deltas[sorted[i].target] = PointMm(0.0, desiredCenter - sorted[i].box.centerY)
                }
            }
        }
        return applyTranslationMap(project, deltas)
    }
}
