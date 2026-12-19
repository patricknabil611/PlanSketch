package com.example.ui.editor

import android.graphics.Paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import com.example.geometry.CanvasViewportCuller
import com.example.geometry.FloorPlanRenderCache
import com.example.geometry.GeometryEngine
import com.example.geometry.ObjectSnapEngine
import com.example.geometry.RectMm
import com.example.model.AlignmentGuideLine
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.Project
import com.example.model.SelectionTarget
import com.example.model.ViewportCamera
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.DraftingCanvasColors
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Renders Doors (wall gap + leaf + 90° swing arc), Windows (wall gap + thin double glazing line),
 * Furniture items (oriented architectural blocks + name + real dimensions + resize/rotate handles),
 * Alignment Guide Lines, and Marquee Selection Rectangles.
 * Uses viewport culling and LOD skipping for 60fps performance with 500+ objects.
 */
object CanvasObjectRenderer {

    fun DrawScope.drawOpenings(
        cache: FloorPlanRenderCache,
        visibleWorldRect: RectMm,
        camera: ViewportCamera,
        selectedTargets: Set<SelectionTarget>,
        canvasColors: DraftingCanvasColors,
        densityPx: Float
    ) {
        if (cache.openings.isEmpty()) return
        val w = size.width
        val h = size.height

        for (entry in cache.openings) {
            if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
            val opening = entry.opening
            val wall = entry.hostWall
            val geom = entry.geometry
            val isSelected = SelectionTarget.OpeningTarget(opening.id) in selectedTargets

            val sPx = camera.worldToScreen(geom.startMm, w, h)
            val ePx = camera.worldToScreen(geom.endMm, w, h)
            val wallThickPx = max(4.5f * densityPx, camera.mmToPx(wall.thicknessMm))
            val nx = geom.normalX.toFloat()
            val ny = geom.normalY.toFloat()
            val halfThick = wallThickPx * 0.5f

            val accent = when {
                isSelected -> canvasColors.selectionAccent
                opening.colorArgb != null -> Color(opening.colorArgb)
                opening.kind == OpeningKind.DOOR -> canvasColors.defaultWallOnCanvas
                else -> canvasColors.windowAccent
            }

            // 1. Cut clean opening gap through the rendered wall
            drawLine(
                color = canvasColors.canvasBackground,
                start = sPx,
                end = ePx,
                strokeWidth = wallThickPx + 2.5f * densityPx,
                cap = StrokeCap.Butt
            )

            if (isSelected) {
                drawLine(
                    color = canvasColors.selectionAccent.copy(alpha = 0.25f),
                    start = sPx,
                    end = ePx,
                    strokeWidth = wallThickPx + 10f * densityPx,
                    cap = StrokeCap.Round
                )
            }

            // 2. Jamb caps at both sides of opening
            val openingLenPx = hypot(ePx.x - sPx.x, ePx.y - sPx.y)
            if (openingLenPx >= 6f * densityPx) {
                drawLine(
                    color = accent,
                    start = Offset(sPx.x - nx * halfThick, sPx.y - ny * halfThick),
                    end = Offset(sPx.x + nx * halfThick, sPx.y + ny * halfThick),
                    strokeWidth = 2f * densityPx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = accent,
                    start = Offset(ePx.x - nx * halfThick, ePx.y - ny * halfThick),
                    end = Offset(ePx.x + nx * halfThick, ePx.y + ny * halfThick),
                    strokeWidth = 2f * densityPx,
                    cap = StrokeCap.Round
                )
            }

            if (opening.kind == OpeningKind.DOOR) {
                val hingePx = camera.worldToScreen(geom.hingeMm, w, h)
                val latchPx = camera.worldToScreen(geom.latchMm, w, h)
                val openTipPx = camera.worldToScreen(geom.openLeafTipMm, w, h)
                val radiusPx = hypot(openTipPx.x - hingePx.x, openTipPx.y - hingePx.y)

                // Door leaf
                drawLine(
                    color = accent,
                    start = hingePx,
                    end = openTipPx,
                    strokeWidth = 3f * densityPx,
                    cap = StrokeCap.Round
                )

                // Quarter-circle swing arc from latch to open tip (skip when tiny on screen)
                if (radiusPx > 6f * densityPx) {
                    val startAngle = Math.toDegrees(atan2((latchPx.y - hingePx.y).toDouble(), (latchPx.x - hingePx.x).toDouble())).toFloat()
                    val endAngle = Math.toDegrees(atan2((openTipPx.y - hingePx.y).toDouble(), (openTipPx.x - hingePx.x).toDouble())).toFloat()
                    var sweep = endAngle - startAngle
                    while (sweep > 180f) sweep -= 360f
                    while (sweep < -180f) sweep += 360f

                    drawArc(
                        color = accent.copy(alpha = if (isSelected) 0.9f else 0.55f),
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(hingePx.x - radiusPx, hingePx.y - radiusPx),
                        size = Size(radiusPx * 2f, radiusPx * 2f),
                        style = Stroke(
                            width = 1.4f * densityPx,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    )
                }
            } else {
                // Window: crisp thin double parallel glazing lines
                val paneOffset = max(2.2f * densityPx, halfThick * 0.42f)
                val line1Start = Offset(sPx.x + nx * paneOffset, sPx.y + ny * paneOffset)
                val line1End = Offset(ePx.x + nx * paneOffset, ePx.y + ny * paneOffset)
                val line2Start = Offset(sPx.x - nx * paneOffset, sPx.y - ny * paneOffset)
                val line2End = Offset(ePx.x - nx * paneOffset, ePx.y - ny * paneOffset)

                drawLine(
                    color = accent.copy(alpha = 0.14f),
                    start = sPx,
                    end = ePx,
                    strokeWidth = paneOffset * 2f,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = accent,
                    start = line1Start,
                    end = line1End,
                    strokeWidth = 1.6f * densityPx,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = accent,
                    start = line2Start,
                    end = line2End,
                    strokeWidth = 1.6f * densityPx,
                    cap = StrokeCap.Butt
                )
            }

            if (isSelected) {
                val midPx = camera.worldToScreen(geom.centerMm, w, h)
                val endHandleRadius = 6f * densityPx
                if (openingLenPx >= 14f * densityPx) {
                    drawCircle(canvasColors.endpointHandleFill, radius = endHandleRadius, center = sPx)
                    drawCircle(
                        color = canvasColors.selectionAccent,
                        radius = endHandleRadius,
                        center = sPx,
                        style = Stroke(width = 2f * densityPx)
                    )
                    drawCircle(canvasColors.endpointHandleFill, radius = endHandleRadius, center = ePx)
                    drawCircle(
                        color = canvasColors.selectionAccent,
                        radius = endHandleRadius,
                        center = ePx,
                        style = Stroke(width = 2f * densityPx)
                    )
                }
                drawCircle(canvasColors.endpointHandleFill, radius = 7f * densityPx, center = midPx)
                drawCircle(
                    color = canvasColors.selectionAccent,
                    radius = 7f * densityPx,
                    center = midPx,
                    style = Stroke(width = 2.4f * densityPx)
                )
            }
        }
    }

    fun DrawScope.drawFurnitureItems(
        project: Project,
        cache: FloorPlanRenderCache,
        visibleWorldRect: RectMm,
        highDensityLod: Boolean,
        camera: ViewportCamera,
        selectedTargets: Set<SelectionTarget>,
        canvasColors: DraftingCanvasColors,
        namePaint: Paint,
        dimPaint: Paint,
        densityPx: Float
    ) {
        if (cache.furniture.isEmpty()) return
        val w = size.width
        val h = size.height
        val singleSelectedId = (selectedTargets.singleOrNull() as? SelectionTarget.FurnitureTarget)?.furnitureId

        for (entry in cache.furniture) {
            if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
            val item = entry.item
            val isSelected = SelectionTarget.FurnitureTarget(item.id) in selectedTargets
            val centerPx = camera.worldToScreen(item.centerMm, w, h)
            val rawW = camera.mmToPx(item.widthMm)
            val rawD = camera.mmToPx(item.depthMm)
            val widthPx = max(8f * densityPx, rawW)
            val depthPx = max(8f * densityPx, rawD)
            val baseColor = Color(item.colorArgb)
            val borderColor = if (isSelected) canvasColors.selectionAccent else baseColor

            withTransform({
                rotate(degrees = item.rotationDeg, pivot = centerPx)
            }) {
                val topLeft = Offset(centerPx.x - widthPx * 0.5f, centerPx.y - depthPx * 0.5f)
                val rectSize = Size(widthPx, depthPx)
                val corner = CornerRadius(4f * densityPx, 4f * densityPx)

                if (isSelected) {
                    drawRoundRect(
                        color = canvasColors.selectionAccent.copy(alpha = 0.16f),
                        topLeft = Offset(topLeft.x - 4f * densityPx, topLeft.y - 4f * densityPx),
                        size = Size(widthPx + 8f * densityPx, depthPx + 8f * densityPx),
                        cornerRadius = CornerRadius(6f * densityPx, 6f * densityPx)
                    )
                }

                // Base block fill
                drawRoundRect(
                    color = baseColor.copy(alpha = item.fillOpacity.coerceIn(0.05f, 1f)),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner
                )

                // Architectural category detail silhouette inside rectangle (LOD skip if tiny)
                if (min(rawW, rawD) >= 18f * densityPx) {
                    drawCategoryDetail(
                        category = item.category,
                        topLeft = topLeft,
                        size = rectSize,
                        strokeColor = borderColor.copy(alpha = 0.55f),
                        densityPx = densityPx
                    )
                }

                // Crisp perimeter outline
                drawRoundRect(
                    color = borderColor,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = corner,
                    style = Stroke(
                        width = if (isSelected) 2.2f * densityPx else 1.5f * densityPx,
                        pathEffect = if (item.isLocked) PathEffect.dashPathEffect(floatArrayOf(8f, 5f), 0f) else null
                    )
                )
            }

            // Label & exact real-world dimensions inside item when large enough and not overloaded
            val minLabelPx = if (highDensityLod) 56f * densityPx else 34f * densityPx
            if (min(rawW, rawD) >= minLabelPx) {
                val adaptiveNameColor = BoardBackgroundEngine.readableTextOverFill(
                    fillColorArgb = item.colorArgb,
                    fillAlpha = item.fillOpacity,
                    boardBgColor = canvasColors.canvasBackground,
                    defaultTextColor = canvasColors.roomLabelText
                )
                val adaptiveDimColor = BoardBackgroundEngine.readableTextOverFill(
                    fillColorArgb = item.colorArgb,
                    fillAlpha = item.fillOpacity,
                    boardBgColor = canvasColors.canvasBackground,
                    defaultTextColor = canvasColors.roomAreaText
                )
                namePaint.color = adaptiveNameColor.toArgb()
                dimPaint.color = adaptiveDimColor.toArgb()
                val nameLabel = if (item.isLocked) "🔒 ${item.name}" else item.name
                drawContext.canvas.nativeCanvas.drawText(
                    nameLabel,
                    centerPx.x,
                    centerPx.y - 2f * densityPx,
                    namePaint
                )
                if (project.settings.showDimensionLabels && (!highDensityLod || isSelected)) {
                    val wStr = GeometryEngine.formatLength(item.widthMm, project.settings.unitSystem, project.settings.dimensionDecimals)
                    val dStr = GeometryEngine.formatLength(item.depthMm, project.settings.unitSystem, project.settings.dimensionDecimals)
                    drawContext.canvas.nativeCanvas.drawText(
                        "$wStr × $dStr",
                        centerPx.x,
                        centerPx.y + 12f * densityPx,
                        dimPaint
                    )
                }
            }

            // Interactive Resize (corner) & Rotate (lollipop) handles when singly selected and unlocked
            if (item.id == singleSelectedId && !item.isLocked) {
                val resizeMm = ObjectSnapEngine.furnitureResizeHandleMm(item)
                val resizePx = camera.worldToScreen(resizeMm, w, h)
                val halfHandle = 7f * densityPx
                drawRoundRect(
                    color = canvasColors.endpointHandleFill,
                    topLeft = Offset(resizePx.x - halfHandle, resizePx.y - halfHandle),
                    size = Size(halfHandle * 2f, halfHandle * 2f),
                    cornerRadius = CornerRadius(3f * densityPx)
                )
                drawRoundRect(
                    color = canvasColors.selectionAccent,
                    topLeft = Offset(resizePx.x - halfHandle, resizePx.y - halfHandle),
                    size = Size(halfHandle * 2f, halfHandle * 2f),
                    cornerRadius = CornerRadius(3f * densityPx),
                    style = Stroke(width = 2.2f * densityPx)
                )

                val stemMm = camera.pxToMm(28f * densityPx)
                val rotMm = ObjectSnapEngine.furnitureRotateHandleMm(item, stemMm)
                val topEdgeMidMm = ObjectSnapEngine.furnitureRotateHandleMm(item, 0.0)
                val rotPx = camera.worldToScreen(rotMm, w, h)
                val topMidPx = camera.worldToScreen(topEdgeMidMm, w, h)

                drawLine(
                    color = canvasColors.selectionAccent,
                    start = topMidPx,
                    end = rotPx,
                    strokeWidth = 1.8f * densityPx
                )
                drawCircle(canvasColors.endpointHandleFill, radius = 8f * densityPx, center = rotPx)
                drawCircle(
                    color = canvasColors.selectionAccent,
                    radius = 8f * densityPx,
                    center = rotPx,
                    style = Stroke(width = 2.2f * densityPx)
                )
            }
        }
    }

    private fun DrawScope.drawCategoryDetail(
        category: FurnitureCategory,
        topLeft: Offset,
        size: Size,
        strokeColor: Color,
        densityPx: Float
    ) {
        val stroke = Stroke(width = 1.1f * densityPx)
        val x = topLeft.x
        val y = topLeft.y
        val w = size.width
        val h = size.height

        when (category) {
            FurnitureCategory.BED -> {
                // Headboard + two pillows + duvet line
                val pillowH = h * 0.19f
                val pad = w * 0.08f
                val pillowW = (w - pad * 3f) * 0.5f
                drawRoundRect(strokeColor, Offset(x + pad, y + h * 0.06f), Size(pillowW, pillowH), CornerRadius(3f * densityPx), style = stroke)
                drawRoundRect(strokeColor, Offset(x + pad * 2f + pillowW, y + h * 0.06f), Size(pillowW, pillowH), CornerRadius(3f * densityPx), style = stroke)
                drawLine(strokeColor, Offset(x, y + h * 0.34f), Offset(x + w, y + h * 0.34f), 1.1f * densityPx)
            }
            FurnitureCategory.SOFA -> {
                // Backrest & side armrests
                val arm = w * 0.10f
                val back = h * 0.26f
                drawLine(strokeColor, Offset(x + arm, y + back), Offset(x + w - arm, y + back), 1.1f * densityPx)
                drawLine(strokeColor, Offset(x + arm, y), Offset(x + arm, y + h), 1.1f * densityPx)
                drawLine(strokeColor, Offset(x + w - arm, y), Offset(x + w - arm, y + h), 1.1f * densityPx)
            }
            FurnitureCategory.DINING_TABLE -> {
                // Inner tabletop inset
                val inset = min(w, h) * 0.12f
                drawRect(strokeColor, Offset(x + inset, y + inset), Size(w - inset * 2f, h - inset * 2f), style = stroke)
            }
            FurnitureCategory.CHAIR -> {
                // Backrest bar + seat cushion
                val backH = h * 0.22f
                drawLine(strokeColor, Offset(x, y + backH), Offset(x + w, y + backH), 1.4f * densityPx)
                val pad = min(w, h) * 0.12f
                drawRoundRect(strokeColor, Offset(x + pad, y + backH + pad * 0.5f), Size(w - pad * 2f, h - backH - pad * 1.5f), CornerRadius(2f * densityPx), style = stroke)
            }
            FurnitureCategory.KITCHEN_UNIT -> {
                // Countertop edge + 2 burner rings
                drawLine(strokeColor, Offset(x, y + h * 0.14f), Offset(x + w, y + h * 0.14f), 1.1f * densityPx)
                val r = min(w * 0.08f, h * 0.18f)
                drawCircle(strokeColor, radius = r, center = Offset(x + w * 0.25f, y + h * 0.55f), style = stroke)
                drawCircle(strokeColor, radius = r, center = Offset(x + w * 0.42f, y + h * 0.55f), style = stroke)
            }
            FurnitureCategory.WALL_CABINET -> {
                // Dashed upper wall-mounted cabinet cue + door divider
                val dash = PathEffect.dashPathEffect(floatArrayOf(5f * densityPx, 4f * densityPx), 0f)
                val pad = min(w, h) * 0.14f
                drawRect(strokeColor, Offset(x + pad, y + pad), Size(w - pad * 2f, h - pad * 2f), style = Stroke(width = 1.1f * densityPx, pathEffect = dash))
                drawLine(strokeColor, Offset(x + w * 0.5f, y), Offset(x + w * 0.5f, y + h), 1.1f * densityPx)
            }
            FurnitureCategory.TOILET -> {
                // Cistern tank + bowl oval
                drawLine(strokeColor, Offset(x, y + h * 0.28f), Offset(x + w, y + h * 0.28f), 1.2f * densityPx)
                drawOval(strokeColor, Offset(x + w * 0.12f, y + h * 0.34f), Size(w * 0.76f, h * 0.58f), style = stroke)
            }
            FurnitureCategory.SINK -> {
                // Basin oval + faucet dot
                drawOval(strokeColor, Offset(x + w * 0.14f, y + h * 0.18f), Size(w * 0.72f, h * 0.68f), style = stroke)
                drawCircle(strokeColor, radius = 2.5f * densityPx, center = Offset(x + w * 0.5f, y + h * 0.12f))
            }
            FurnitureCategory.BATH -> {
                // Inner rounded tub basin + drain circle
                val pad = min(w, h) * 0.12f
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(x + pad, y + pad),
                    size = Size(w - pad * 2f, h - pad * 2f),
                    cornerRadius = CornerRadius(h * 0.28f, h * 0.28f),
                    style = stroke
                )
                drawCircle(strokeColor, radius = 3f * densityPx, center = Offset(x + w * 0.18f, y + h * 0.5f), style = stroke)
            }
            FurnitureCategory.WARDROBE -> {
                // Double door divider + diagonal closet rail cue
                drawLine(strokeColor, Offset(x + w * 0.5f, y), Offset(x + w * 0.5f, y + h), 1.1f * densityPx)
                drawLine(strokeColor, Offset(x, y + h * 0.84f), Offset(x + w, y + h * 0.84f), 1.1f * densityPx)
            }
        }
    }

    fun DrawScope.drawAlignmentGuides(
        guides: List<AlignmentGuideLine>,
        camera: ViewportCamera,
        canvasColors: DraftingCanvasColors,
        densityPx: Float
    ) {
        if (guides.isEmpty()) return
        val w = size.width
        val h = size.height
        for (guide in guides) {
            val s = camera.worldToScreen(guide.startMm, w, h)
            val e = camera.worldToScreen(guide.endMm, w, h)
            val color = if (guide.isWallSnap) canvasColors.wallSnapGuide else canvasColors.objectSnapGuide
            drawLine(
                color = color,
                start = s,
                end = e,
                strokeWidth = 1.6f * densityPx,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
            )
        }
    }

    fun DrawScope.drawMarqueeSelection(
        marqueeRectMm: RectMm?,
        camera: ViewportCamera,
        accent: Color,
        densityPx: Float
    ) {
        if (marqueeRectMm == null) return
        val w = size.width
        val h = size.height
        val tl = camera.worldToScreen(com.example.model.PointMm(marqueeRectMm.minX, marqueeRectMm.minY), w, h)
        val br = camera.worldToScreen(com.example.model.PointMm(marqueeRectMm.maxX, marqueeRectMm.maxY), w, h)
        val rectSize = Size(br.x - tl.x, br.y - tl.y)
        drawRect(color = accent.copy(alpha = 0.12f), topLeft = tl, size = rectSize)
        drawRect(
            color = accent,
            topLeft = tl,
            size = rectSize,
            style = Stroke(
                width = 1.6f * densityPx,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
            )
        )
    }
}
