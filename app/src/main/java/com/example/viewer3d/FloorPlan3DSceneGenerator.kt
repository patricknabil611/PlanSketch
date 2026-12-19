package com.example.viewer3d

import com.example.extensions.ExtrudedWallSpec
import com.example.extensions.FloorPlan3DSceneBuilder
import com.example.extensions.FloorPlan3DSceneSpec
import com.example.extensions.FloorSlabSpec
import com.example.geometry.GeometryEngine
import com.example.geometry.HeightValidationEngine
import com.example.model.ArchitecturalPalette
import com.example.model.FurnitureCategory
import com.example.model.OpeningKind
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Wall
import com.example.model.WallOpening
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic 2D-to-3D architectural geometry generator.
 * Always regenerates the 3D scene directly from the 2D millimetre Project model
 * using real per-room ceiling heights, per-wall heights/overrides, opening elevations,
 * and per-item heights & floor elevations so 2D and 3D never disagree.
 */
object FloorPlan3DSceneGenerator : FloorPlan3DSceneBuilder {

    const val EYE_LEVEL_HEIGHT_M = 1.60
    private const val MM_TO_M = 0.001

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }
    private val payloadAdapter by lazy {
        moshi.adapter(Scene3DPayload::class.java)
    }

    override fun buildScene(
        project: Project,
        ceilingHeightMm: Double
    ): FloorPlan3DSceneSpec {
        return FloorPlan3DSceneSpec(
            projectId = project.id,
            defaultCeilingHeightMm = ceilingHeightMm,
            walls = project.walls.map { w ->
                val resolvedH = HeightValidationEngine.resolveWallEffectiveHeightMm(w, project.rooms, project.settings)
                ExtrudedWallSpec(
                    wallId = w.id,
                    startMm = w.startMm,
                    endMm = w.endMm,
                    thicknessMm = w.thicknessMm,
                    heightMm = resolvedH,
                    colorArgb = w.colorArgb
                )
            },
            slabs = project.rooms.map { r ->
                FloorSlabSpec(
                    roomId = r.id,
                    name = r.name,
                    polygonMm = r.polygonMm,
                    elevationMm = 0.0,
                    colorArgb = r.colorArgb
                )
            }
        )
    }

    fun defaultFurnitureHeightMm(category: FurnitureCategory): Double = category.defaultHeightMm

    fun toJson(project: Project): String {
        return payloadAdapter.toJson(generatePayload(project))
    }

    private fun formatHeightAndElevLabel(
        heightMm: Double,
        elevationMm: Double,
        settings: ProjectSettings
    ): String {
        val h = GeometryEngine.formatLength(heightMm, settings.unitSystem, settings.dimensionDecimals)
        return if (elevationMm > 1.0) {
            val e = GeometryEngine.formatLength(elevationMm, settings.unitSystem, settings.dimensionDecimals)
            "H $h · E $e"
        } else {
            "H $h"
        }
    }

    fun generatePayload(project: Project): Scene3DPayload {
        val defaultCeilingMm = HeightValidationEngine.resolveProjectDefaultCeilingMm(project.settings)
        val defaultWallHeightM = defaultCeilingMm * MM_TO_M

        // Compute world bounds in metres to center the plan cleanly around (0, 0)
        var minX = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var minZ = Double.POSITIVE_INFINITY
        var maxZ = Double.NEGATIVE_INFINITY

        fun includePointMm(xMm: Double, yMm: Double) {
            val xm = xMm * MM_TO_M
            val zm = yMm * MM_TO_M
            if (xm < minX) minX = xm
            if (xm > maxX) maxX = xm
            if (zm < minZ) minZ = zm
            if (zm > maxZ) maxZ = zm
        }

        project.walls.forEach { w ->
            includePointMm(w.startMm.x, w.startMm.y)
            includePointMm(w.endMm.x, w.endMm.y)
        }
        project.rooms.forEach { r ->
            r.polygonMm.forEach { pt -> includePointMm(pt.x, pt.y) }
        }
        project.furniture.forEach { f ->
            val halfSpan = max(f.widthMm, f.depthMm) * 0.5
            includePointMm(f.centerMm.x - halfSpan, f.centerMm.y - halfSpan)
            includePointMm(f.centerMm.x + halfSpan, f.centerMm.y + halfSpan)
        }

        val hasGeometry = minX.isFinite() && maxX.isFinite()
        val originX = if (hasGeometry) (minX + maxX) * 0.5 else 0.0
        val originZ = if (hasGeometry) (minZ + maxZ) * 0.5 else 0.0
        val spanM = if (hasGeometry) max(4.0, hypot(maxX - minX, maxZ - minZ)) else 10.0

        val openingsByWall = project.openings.groupBy { it.wallId }
        val wallBlocks = mutableListOf<WallBlock3D>()
        val doors = mutableListOf<Door3D>()
        val windows = mutableListOf<Window3D>()

        for (wall in project.walls) {
            val effectiveWallHeightMm = HeightValidationEngine.resolveWallEffectiveHeightMm(
                wall = wall,
                rooms = project.rooms,
                settings = project.settings
            ).coerceAtLeast(100.0)
            buildWallWithOpenings(
                wall = wall,
                openings = openingsByWall[wall.id].orEmpty(),
                wallHeightMm = effectiveWallHeightMm,
                settings = project.settings,
                originX = originX,
                originZ = originZ,
                outBlocks = wallBlocks,
                outDoors = doors,
                outWindows = windows
            )
        }

        val rooms = project.rooms.mapNotNull { room ->
            if (room.polygonMm.size < 3) return@mapNotNull null
            val areaSqM = GeometryEngine.polygonAreaSqM(room.polygonMm)
            val centerMm = GeometryEngine.polygonVisualCenterMm(room.polygonMm)
            val ceilingMm = room.ceilingHeightMm.coerceAtLeast(100.0)
            val ceilingFormatted = GeometryEngine.formatLength(
                ceilingMm,
                project.settings.unitSystem,
                project.settings.dimensionDecimals
            )
            RoomSlab3D(
                id = room.id,
                name = room.name.ifBlank { "Room" },
                areaLabel = GeometryEngine.formatArea(
                    areaSqM = areaSqM,
                    unitSystem = project.settings.unitSystem,
                    decimals = project.settings.dimensionDecimals
                ),
                polygon = room.polygonMm.map { pt ->
                    Point2DM(
                        x = pt.x * MM_TO_M - originX,
                        z = pt.y * MM_TO_M - originZ
                    )
                },
                colorHex = roomFloorColorHex(room.colorArgb),
                labelX = centerMm.x * MM_TO_M - originX,
                labelZ = centerMm.y * MM_TO_M - originZ,
                ceilingHeightM = ceilingMm * MM_TO_M,
                heightLabel = "Ceiling $ceilingFormatted"
            )
        }

        val furniture = project.furniture.map { item ->
            val hMm = item.heightMm.coerceAtLeast(20.0)
            val eMm = item.elevationMm.coerceAtLeast(0.0)
            Furniture3D(
                id = item.id,
                category = item.category.name,
                name = item.name,
                cx = item.centerMm.x * MM_TO_M - originX,
                cz = item.centerMm.y * MM_TO_M - originZ,
                widthM = (item.widthMm * MM_TO_M).coerceAtLeast(0.08),
                depthM = (item.depthMm * MM_TO_M).coerceAtLeast(0.08),
                heightM = hMm * MM_TO_M,
                elevationM = eMm * MM_TO_M,
                rotationRad = -Math.toRadians(item.rotationDeg.toDouble()),
                colorHex = argbToOpaqueHex(item.colorArgb),
                heightLabel = formatHeightAndElevLabel(hMm, eMm, project.settings)
            )
        }

        // Choose a natural eye-level walkthrough vantage point inside the largest room (or plan center)
        val largestRoom = project.rooms.maxByOrNull { GeometryEngine.polygonAreaSqM(it.polygonMm) }
        val (walkX, walkZ, lookX, lookZ) = if (largestRoom != null && largestRoom.polygonMm.size >= 3) {
            val roomCenter = GeometryEngine.polygonVisualCenterMm(largestRoom.polygonMm)
            val rx = roomCenter.x * MM_TO_M - originX
            val rz = roomCenter.y * MM_TO_M - originZ
            val distToCenter = hypot(-rx, -rz)
            if (distToCenter > 0.6) {
                Quadruple(rx, rz, 0.0, 0.0)
            } else {
                Quadruple(rx, rz + 0.5, rx, rz - 1.5)
            }
        } else {
            Quadruple(0.0, (spanM * 0.22).coerceAtLeast(1.2), 0.0, -1.0)
        }

        val maxWallHeightM = max(
            defaultWallHeightM,
            wallBlocks.maxOfOrNull { it.wallTotalHeightM } ?: defaultWallHeightM
        )

        return Scene3DPayload(
            projectName = project.name,
            wallHeightM = maxWallHeightM,
            centerX = 0.0,
            centerZ = 0.0,
            spanM = spanM,
            walkthroughStartX = walkX,
            walkthroughStartZ = walkZ,
            walkthroughLookX = lookX,
            walkthroughLookZ = lookZ,
            wallBlocks = wallBlocks,
            doors = doors,
            windows = windows,
            rooms = rooms,
            furniture = furniture,
            boardBackgroundHex = argbToOpaqueHex(project.settings.resolvedBoardBackgroundArgb())
        )
    }

    private fun buildWallWithOpenings(
        wall: Wall,
        openings: List<WallOpening>,
        wallHeightMm: Double,
        settings: ProjectSettings,
        originX: Double,
        originZ: Double,
        outBlocks: MutableList<WallBlock3D>,
        outDoors: MutableList<Door3D>,
        outWindows: MutableList<Window3D>
    ) {
        val dxMm = wall.endMm.x - wall.startMm.x
        val dyMm = wall.endMm.y - wall.startMm.y
        val lengthMm = hypot(dxMm, dyMm)
        if (lengthMm < 10.0) return

        val ux = dxMm / lengthMm
        val uy = dyMm / lengthMm
        val yawRad = -atan2(dyMm, dxMm)
        val thicknessM = (wall.thicknessMm * MM_TO_M).coerceAtLeast(0.04)
        val wallHeightM = wallHeightMm * MM_TO_M
        val wallColorHex = wallSurfaceColorHex(wall.colorArgb)
        val wallMidX = ((wall.startMm.x + wall.endMm.x) * 0.5) * MM_TO_M - originX
        val wallMidZ = ((wall.startMm.y + wall.endMm.y) * 0.5) * MM_TO_M - originZ
        val wallHeightLabel = "H ${GeometryEngine.formatLength(wallHeightMm, settings.unitSystem, settings.dimensionDecimals)}"
        var emittedPrimaryLabel = false

        fun addWallBlock(
            startAlongMm: Double,
            endAlongMm: Double,
            bottomMm: Double,
            topMm: Double
        ) {
            val segLenMm = endAlongMm - startAlongMm
            val segHeightMm = topMm - bottomMm
            if (segLenMm < 5.0 || segHeightMm < 5.0) return
            val midAlongMm = (startAlongMm + endAlongMm) * 0.5
            val midXMm = wall.startMm.x + ux * midAlongMm
            val midYMm = wall.startMm.y + uy * midAlongMm
            val isPrimary = !emittedPrimaryLabel
            emittedPrimaryLabel = true
            outBlocks.add(
                WallBlock3D(
                    wallId = wall.id,
                    cx = midXMm * MM_TO_M - originX,
                    cy = (bottomMm + topMm) * 0.5 * MM_TO_M,
                    cz = midYMm * MM_TO_M - originZ,
                    lengthM = segLenMm * MM_TO_M,
                    heightM = segHeightMm * MM_TO_M,
                    thicknessM = thicknessM,
                    yawRad = yawRad,
                    colorHex = wallColorHex,
                    wallTotalHeightM = wallHeightM,
                    wallMidX = wallMidX,
                    wallMidZ = wallMidZ,
                    heightLabel = wallHeightLabel,
                    isPrimaryLabelBlock = isPrimary
                )
            )
        }

        // Clamp and sort openings along the wall so cutouts never overlap or extend past endpoints
        data class ClampedOpening(
            val source: WallOpening,
            val startMm: Double,
            val endMm: Double,
            val sillMm: Double,
            val topMm: Double
        )

        val sorted = openings
            .mapNotNull { op ->
                val halfW = op.widthMm * 0.5
                val s = (op.offsetAlongWallMm - halfW).coerceIn(0.0, lengthMm)
                val e = (op.offsetAlongWallMm + halfW).coerceIn(0.0, lengthMm)
                if (e - s < 50.0) return@mapNotNull null
                val maxSill = (wallHeightMm - 100.0).coerceAtLeast(0.0)
                val sill = op.sillHeightMm.coerceIn(0.0, maxSill)
                val top = (sill + op.heightMm).coerceIn((sill + 50.0).coerceAtMost(wallHeightMm), wallHeightMm)
                if (top - sill < 20.0) return@mapNotNull null
                ClampedOpening(op, s, e, sill, top)
            }
            .sortedBy { it.startMm }

        // Resolve any overlapping intervals cleanly so piers & lintels are strictly disjoint
        val disjoint = mutableListOf<ClampedOpening>()
        var cursorMm = 0.0
        for (item in sorted) {
            val clippedStart = max(item.startMm, cursorMm)
            if (item.endMm - clippedStart < 50.0) continue
            disjoint.add(item.copy(startMm = clippedStart))
            cursorMm = item.endMm
        }

        if (disjoint.isEmpty()) {
            addWallBlock(0.0, lengthMm, 0.0, wallHeightMm)
            return
        }

        var currentMm = 0.0
        for (op in disjoint) {
            // Solid full-height pier before opening
            if (op.startMm - currentMm > 5.0) {
                addWallBlock(currentMm, op.startMm, 0.0, wallHeightMm)
            }
            // Spandrel wall below sill (e.g., under windows or elevated doors)
            if (op.sillMm > 5.0) {
                addWallBlock(op.startMm, op.endMm, 0.0, op.sillMm)
            }
            // Lintel header wall above opening
            if (wallHeightMm - op.topMm > 5.0) {
                addWallBlock(op.startMm, op.endMm, op.topMm, wallHeightMm)
            }

            val midAlongMm = (op.startMm + op.endMm) * 0.5
            val cx = (wall.startMm.x + ux * midAlongMm) * MM_TO_M - originX
            val cz = (wall.startMm.y + uy * midAlongMm) * MM_TO_M - originZ
            val widthM = (op.endMm - op.startMm) * MM_TO_M
            val heightM = (op.topMm - op.sillMm) * MM_TO_M
            val sillM = op.sillMm * MM_TO_M
            val openingLabel = formatHeightAndElevLabel(op.topMm - op.sillMm, op.sillMm, settings)

            val openingColorHex = op.source.colorArgb?.let { argbToOpaqueHex(it) }

            if (op.source.kind == OpeningKind.DOOR) {
                outDoors.add(
                    Door3D(
                        id = op.source.id,
                        wallId = wall.id,
                        cx = cx,
                        cz = cz,
                        widthM = widthM,
                        heightM = heightM,
                        sillM = sillM,
                        thicknessM = thicknessM,
                        yawRad = yawRad,
                        swingSide = if (op.source.swingSide >= 0) 1 else -1,
                        hingeAtStart = op.source.hingeAtStart,
                        heightLabel = openingLabel,
                        colorHex = openingColorHex
                    )
                )
            } else {
                outWindows.add(
                    Window3D(
                        id = op.source.id,
                        wallId = wall.id,
                        cx = cx,
                        cz = cz,
                        widthM = widthM,
                        heightM = heightM,
                        sillM = sillM,
                        thicknessM = thicknessM,
                        yawRad = yawRad,
                        heightLabel = openingLabel,
                        colorHex = openingColorHex
                    )
                )
            }
            currentMm = op.endMm
        }

        // Trailing solid full-height pier after last opening
        if (lengthMm - currentMm > 5.0) {
            addWallBlock(currentMm, lengthMm, 0.0, wallHeightMm)
        }
    }

    /**
     * Converts default dark architectural ink into a bright gallery plaster finish in 3D,
     * while preserving intentional custom wall accent colors.
     */
    private fun wallSurfaceColorHex(argb: Long): String {
        return if (argb == ArchitecturalPalette.WALL_SLATE) {
            "#F1EFE9"
        } else {
            argbToOpaqueHex(argb)
        }
    }

    /**
     * Blends translucent 2D floor tint over warm architectural sand/white so 3D floors
     * look distinct from plaster walls and remain crisp and matte.
     */
    private fun roomFloorColorHex(argb: Long): String {
        val a = ((argb ushr 24) and 0xFFL).toDouble() / 255.0
        val r = ((argb ushr 16) and 0xFFL).toDouble()
        val g = ((argb ushr 8) and 0xFFL).toDouble()
        val b = (argb and 0xFFL).toDouble()
        val effectiveAlpha = min(1.0, max(0.64, a * 2.1))
        val outR = (r * effectiveAlpha + 232.0 * (1.0 - effectiveAlpha)).toInt().coerceIn(0, 255)
        val outG = (g * effectiveAlpha + 226.0 * (1.0 - effectiveAlpha)).toInt().coerceIn(0, 255)
        val outB = (b * effectiveAlpha + 214.0 * (1.0 - effectiveAlpha)).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", outR, outG, outB)
    }

    private fun argbToOpaqueHex(argb: Long): String {
        val r = (argb ushr 16) and 0xFFL
        val g = (argb ushr 8) and 0xFFL
        val b = argb and 0xFFL
        return String.format("#%02X%02X%02X", r, g, b)
    }

    private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
