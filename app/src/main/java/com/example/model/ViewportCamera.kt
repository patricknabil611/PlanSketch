package com.example.model

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.min

/**
 * Viewport camera transforming real-world millimetres into screen pixels.
 * Uses ONE single scale value (`scalePxPerMm` = pixels per millimetre) solely for rendering
 * and pointer hit-testing.
 */
data class ViewportCamera(
    val centerMmX: Double = 0.0,
    val centerMmY: Double = 0.0,
    val scalePxPerMm: Float = DEFAULT_SCALE_PX_PER_MM
) {
    fun worldToScreen(
        pointMm: PointMm,
        canvasWidthPx: Float,
        canvasHeightPx: Float
    ): Offset {
        val sx = (canvasWidthPx * 0.5f) + ((pointMm.x - centerMmX) * scalePxPerMm).toFloat()
        val sy = (canvasHeightPx * 0.5f) + ((pointMm.y - centerMmY) * scalePxPerMm).toFloat()
        return Offset(sx, sy)
    }

    fun screenToWorld(
        screenPx: Offset,
        canvasWidthPx: Float,
        canvasHeightPx: Float
    ): PointMm {
        val wx = centerMmX + ((screenPx.x - canvasWidthPx * 0.5f) / scalePxPerMm).toDouble()
        val wy = centerMmY + ((screenPx.y - canvasHeightPx * 0.5f) / scalePxPerMm).toDouble()
        return PointMm(wx, wy)
    }

    fun mmToPx(mm: Double): Float = (mm * scalePxPerMm).toFloat()

    fun pxToMm(px: Float): Double = px.toDouble() / scalePxPerMm.toDouble()

    /**
     * Pan by screen delta pixels and zoom smoothly around a focal screen point.
     */
    fun panAndZoom(
        panDeltaPx: Offset,
        zoomFactor: Float,
        focalScreenPx: Offset,
        canvasWidthPx: Float,
        canvasHeightPx: Float
    ): ViewportCamera {
        val worldBefore = screenToWorld(focalScreenPx, canvasWidthPx, canvasHeightPx)
        val clampedScale = (scalePxPerMm * zoomFactor).coerceIn(MIN_SCALE_PX_PER_MM, MAX_SCALE_PX_PER_MM)

        // Keep worldBefore pinned at focalScreenPx after scaling, then apply panDeltaPx
        val newCenterX = worldBefore.x - ((focalScreenPx.x + panDeltaPx.x - canvasWidthPx * 0.5f) / clampedScale)
        val newCenterY = worldBefore.y - ((focalScreenPx.y + panDeltaPx.y - canvasHeightPx * 0.5f) / clampedScale)

        return ViewportCamera(
            centerMmX = newCenterX,
            centerMmY = newCenterY,
            scalePxPerMm = clampedScale
        )
    }

    companion object {
        // Default: ~0.12 px/mm => 1000 mm (1 m) = 120 px (~8m visible across a 1080px phone screen)
        const val DEFAULT_SCALE_PX_PER_MM = 0.12f
        const val MIN_SCALE_PX_PER_MM = 0.015f  // ~70m wide view
        const val MAX_SCALE_PX_PER_MM = 1.8f    // ~60cm ultra-detail zoom

        fun fitProject(
            project: Project,
            canvasWidthPx: Float,
            canvasHeightPx: Float,
            paddingFraction: Float = 0.2f
        ): ViewportCamera {
            if (canvasWidthPx <= 1f || canvasHeightPx <= 1f) return ViewportCamera()
            val allPoints = buildList {
                project.walls.forEach {
                    add(it.startMm)
                    add(it.endMm)
                }
                project.rooms.forEach { room -> addAll(room.polygonMm) }
                project.labels.forEach { add(it.positionMm) }
                project.freehandNotes.forEach { note ->
                    note.pointsMm.forEach { add(it.toPointMm()) }
                }
                project.dimensions.forEach {
                    add(it.startMm)
                    add(it.endMm)
                }
                project.furniture.forEach { item ->
                    val halfW = item.widthMm * 0.5
                    val halfD = item.depthMm * 0.5
                    add(PointMm(item.centerMm.x - halfW, item.centerMm.y - halfD))
                    add(PointMm(item.centerMm.x + halfW, item.centerMm.y + halfD))
                }
            }
            if (allPoints.isEmpty()) {
                return ViewportCamera(
                    centerMmX = 0.0,
                    centerMmY = 0.0,
                    scalePxPerMm = (min(canvasWidthPx, canvasHeightPx) / 8000f)
                        .coerceIn(MIN_SCALE_PX_PER_MM, DEFAULT_SCALE_PX_PER_MM * 1.5f)
                )
            }
            var minX = Double.POSITIVE_INFINITY
            var maxX = Double.NEGATIVE_INFINITY
            var minY = Double.POSITIVE_INFINITY
            var maxY = Double.NEGATIVE_INFINITY
            for (pt in allPoints) {
                if (pt.x < minX) minX = pt.x
                if (pt.x > maxX) maxX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.y > maxY) maxY = pt.y
            }
            val spanX = max(maxX - minX, 1500.0)
            val spanY = max(maxY - minY, 1500.0)
            val usableW = canvasWidthPx * (1f - paddingFraction * 2f)
            val usableH = canvasHeightPx * (1f - paddingFraction * 2f)
            val scale = min(usableW / spanX.toFloat(), usableH / spanY.toFloat())
                .coerceIn(MIN_SCALE_PX_PER_MM, MAX_SCALE_PX_PER_MM)
            return ViewportCamera(
                centerMmX = (minX + maxX) * 0.5,
                centerMmY = (minY + maxY) * 0.5,
                scalePxPerMm = scale
            )
        }
    }
}
