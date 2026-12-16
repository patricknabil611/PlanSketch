package com.example.geometry

import androidx.compose.ui.geometry.Offset
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.Room
import com.example.model.ViewportCamera
import com.example.model.Wall
import com.example.model.WallOpening
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

data class CachedWall(
    val wall: Wall,
    val boundsMm: RectMm
)

data class CachedOpening(
    val opening: WallOpening,
    val hostWall: Wall,
    val geometry: OpeningWorldGeometry,
    val boundsMm: RectMm
)

data class CachedRoom(
    val room: Room,
    val boundsMm: RectMm,
    val visualCenterMm: PointMm,
    val areaSqM: Double
)

data class CachedFurniture(
    val item: FurnitureItem,
    val boundsMm: RectMm
)

data class CachedNote(
    val note: FreehandNote,
    val boundsMm: RectMm
)

data class CachedDimension(
    val dimension: DimensionLine,
    val boundsMm: RectMm
)

data class CachedLabel(
    val label: PlanLabel,
    val boundsMm: RectMm
)

data class FloorPlanRenderCache(
    val walls: List<CachedWall>,
    val openings: List<CachedOpening>,
    val rooms: List<CachedRoom>,
    val furniture: List<CachedFurniture>,
    val notes: List<CachedNote>,
    val dimensions: List<CachedDimension>,
    val labels: List<CachedLabel>,
    val totalObjectCount: Int
)

/**
 * High-performance viewport culler and precomputed geometry cache so the drafting canvas
 * stays smooth at 60fps even with 500+ architectural objects by skipping everything outside
 * the currently visible world bounds.
 */
object CanvasViewportCuller {

    fun buildCache(project: Project): FloorPlanRenderCache {
        val wallsById = HashMap<String, Wall>(project.walls.size)
        val cachedWalls = ArrayList<CachedWall>(project.walls.size)
        for (wall in project.walls) {
            wallsById[wall.id] = wall
            val pad = max(wall.thicknessMm * 0.6, 120.0)
            cachedWalls.add(
                CachedWall(
                    wall = wall,
                    boundsMm = RectMm(
                        minX = min(wall.startMm.x, wall.endMm.x) - pad,
                        minY = min(wall.startMm.y, wall.endMm.y) - pad,
                        maxX = max(wall.startMm.x, wall.endMm.x) + pad,
                        maxY = max(wall.startMm.y, wall.endMm.y) + pad
                    )
                )
            )
        }

        val cachedOpenings = ArrayList<CachedOpening>(project.openings.size)
        for (opening in project.openings) {
            val wall = wallsById[opening.wallId] ?: continue
            val geom = ObjectSnapEngine.openingWorldGeometry(opening, wall) ?: continue
            val extra = if (opening.kind == OpeningKind.DOOR) opening.widthMm else wall.thicknessMm
            val minX = minOf(geom.startMm.x, geom.endMm.x, geom.openLeafTipMm.x) - extra * 0.25
            val minY = minOf(geom.startMm.y, geom.endMm.y, geom.openLeafTipMm.y) - extra * 0.25
            val maxX = maxOf(geom.startMm.x, geom.endMm.x, geom.openLeafTipMm.x) + extra * 0.25
            val maxY = maxOf(geom.startMm.y, geom.endMm.y, geom.openLeafTipMm.y) + extra * 0.25
            cachedOpenings.add(
                CachedOpening(
                    opening = opening,
                    hostWall = wall,
                    geometry = geom,
                    boundsMm = RectMm(minX, minY, maxX, maxY)
                )
            )
        }

        val cachedRooms = ArrayList<CachedRoom>(project.rooms.size)
        for (room in project.rooms) {
            if (room.polygonMm.size < 3) continue
            var minX = Double.POSITIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            for (pt in room.polygonMm) {
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
            }
            cachedRooms.add(
                CachedRoom(
                    room = room,
                    boundsMm = RectMm(minX, minY, maxX, maxY),
                    visualCenterMm = GeometryEngine.polygonVisualCenterMm(room.polygonMm),
                    areaSqM = GeometryEngine.polygonAreaSqM(room.polygonMm)
                )
            )
        }

        val cachedFurniture = ArrayList<CachedFurniture>(project.furniture.size)
        for (item in project.furniture) {
            val halfDiag = hypot(item.widthMm, item.depthMm) * 0.5 + 120.0
            cachedFurniture.add(
                CachedFurniture(
                    item = item,
                    boundsMm = RectMm(
                        minX = item.centerMm.x - halfDiag,
                        minY = item.centerMm.y - halfDiag,
                        maxX = item.centerMm.x + halfDiag,
                        maxY = item.centerMm.y + halfDiag
                    )
                )
            )
        }

        val cachedNotes = ArrayList<CachedNote>(project.freehandNotes.size)
        for (note in project.freehandNotes) {
            if (note.pointsMm.size < 2) continue
            var minX = Double.POSITIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            for (pt in note.pointsMm) {
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
            }
            val pad = max(note.baseWidthMm, 60.0)
            cachedNotes.add(
                CachedNote(
                    note = note,
                    boundsMm = RectMm(minX - pad, minY - pad, maxX + pad, maxY + pad)
                )
            )
        }

        val cachedDims = ArrayList<CachedDimension>(project.dimensions.size)
        for (dim in project.dimensions) {
            val pad = 160.0
            cachedDims.add(
                CachedDimension(
                    dimension = dim,
                    boundsMm = RectMm(
                        minX = min(dim.startMm.x, dim.endMm.x) - pad,
                        minY = min(dim.startMm.y, dim.endMm.y) - pad,
                        maxX = max(dim.startMm.x, dim.endMm.x) + pad,
                        maxY = max(dim.startMm.y, dim.endMm.y) + pad
                    )
                )
            )
        }

        val cachedLabels = ArrayList<CachedLabel>(project.labels.size)
        for (label in project.labels) {
            val halfW = max(350.0, label.text.length * 90.0)
            val halfH = 220.0
            cachedLabels.add(
                CachedLabel(
                    label = label,
                    boundsMm = RectMm(
                        minX = label.positionMm.x - halfW,
                        minY = label.positionMm.y - halfH,
                        maxX = label.positionMm.x + halfW,
                        maxY = label.positionMm.y + halfH
                    )
                )
            )
        }

        val total = cachedWalls.size + cachedOpenings.size + cachedRooms.size +
            cachedFurniture.size + cachedNotes.size + cachedDims.size + cachedLabels.size

        return FloorPlanRenderCache(
            walls = cachedWalls,
            openings = cachedOpenings,
            rooms = cachedRooms,
            furniture = cachedFurniture,
            notes = cachedNotes,
            dimensions = cachedDims,
            labels = cachedLabels,
            totalObjectCount = total
        )
    }

    fun visibleWorldRect(
        camera: ViewportCamera,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        marginPx: Float = 72f
    ): RectMm {
        val topLeft = camera.screenToWorld(Offset(-marginPx, -marginPx), canvasWidthPx, canvasHeightPx)
        val bottomRight = camera.screenToWorld(
            Offset(canvasWidthPx + marginPx, canvasHeightPx + marginPx),
            canvasWidthPx,
            canvasHeightPx
        )
        return RectMm(
            minX = min(topLeft.x, bottomRight.x),
            minY = min(topLeft.y, bottomRight.y),
            maxX = max(topLeft.x, bottomRight.x),
            maxY = max(topLeft.y, bottomRight.y)
        )
    }

    fun rectsIntersect(a: RectMm, b: RectMm): Boolean {
        return a.maxX >= b.minX && a.minX <= b.maxX && a.maxY >= b.minY && a.minY <= b.maxY
    }

    /**
     * Counts how many cached objects intersect the visible viewport (used for LOD and verification tests).
     */
    fun countVisibleObjects(cache: FloorPlanRenderCache, visibleRect: RectMm): Int {
        var count = 0
        for (w in cache.walls) if (rectsIntersect(w.boundsMm, visibleRect)) count++
        for (o in cache.openings) if (rectsIntersect(o.boundsMm, visibleRect)) count++
        for (r in cache.rooms) if (rectsIntersect(r.boundsMm, visibleRect)) count++
        for (f in cache.furniture) if (rectsIntersect(f.boundsMm, visibleRect)) count++
        for (n in cache.notes) if (rectsIntersect(n.boundsMm, visibleRect)) count++
        for (d in cache.dimensions) if (rectsIntersect(d.boundsMm, visibleRect)) count++
        for (l in cache.labels) if (rectsIntersect(l.boundsMm, visibleRect)) count++
        return count
    }
}
