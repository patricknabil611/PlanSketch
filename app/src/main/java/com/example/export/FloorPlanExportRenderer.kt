package com.example.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import com.example.geometry.GeometryEngine
import com.example.geometry.ObjectSnapEngine
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.UnitSystem
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.theme.BoardBackgroundEngine
import java.io.OutputStream
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class ScaleBarSpec(
    val totalLengthMm: Double,
    val segmentCount: Int,
    val label: String,
    val halfLabel: String
)

private data class ExportThemeColors(
    val background: Int,
    val backgroundArgbLong: Long,
    val sheetBorder: Int,
    val minorGrid: Int,
    val majorGrid: Int,
    val wallOverride: Int?,
    val defaultWallFallback: Int?,
    val roomFillOverride: Int?,
    val roomStroke: Int,
    val roomText: Int,
    val dimensionColor: Int,
    val dimensionPillBg: Int,
    val dimensionPillBorder: Int,
    val openingColor: Int,
    val furnitureStrokeOverride: Int?,
    val furnitureFillAlpha: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val titleBlockBg: Int,
    val titleBlockBorder: Int,
    val scaleBarDark: Int,
    val scaleBarLight: Int,
    val isTransparent: Boolean,
    val isBlueprint: Boolean,
    val isDarkBoard: Boolean
)

/**
 * High-resolution offscreen architectural drawing renderer.
 * Renders directly from real-world millimetre geometry to:
 * - Arbitrary-resolution offscreen Bitmaps (PNG: Standard, HD 3x, Ultra 4x, Custom px)
 * - Vector Android PdfDocument pages (A4/A3 Portrait/Landscape)
 * - Live Export preview bitmaps
 */
object FloorPlanExportRenderer {

    private const val POINTS_PER_MM = 72.0 / 25.4

    fun computePlanBoundsMm(project: Project, includeFurniture: Boolean): DoubleArray {
        val xs = ArrayList<Double>(64)
        val ys = ArrayList<Double>(64)

        project.walls.forEach { w ->
            val halfT = w.thicknessMm * 0.5
            xs.add(w.startMm.x - halfT); xs.add(w.startMm.x + halfT)
            xs.add(w.endMm.x - halfT); xs.add(w.endMm.x + halfT)
            ys.add(w.startMm.y - halfT); ys.add(w.startMm.y + halfT)
            ys.add(w.endMm.y - halfT); ys.add(w.endMm.y + halfT)
        }
        project.rooms.forEach { r ->
            r.polygonMm.forEach { p -> xs.add(p.x); ys.add(p.y) }
        }
        if (includeFurniture) {
            project.furniture.forEach { f ->
                val aabb = ObjectSnapEngine.furnitureAabbMm(f)
                xs.add(aabb.minX); xs.add(aabb.maxX)
                ys.add(aabb.minY); ys.add(aabb.maxY)
            }
        }
        project.dimensions.forEach { d ->
            xs.add(d.startMm.x); xs.add(d.endMm.x)
            ys.add(d.startMm.y); ys.add(d.endMm.y)
        }
        project.labels.forEach { l ->
            xs.add(l.positionMm.x); ys.add(l.positionMm.y)
        }
        project.freehandNotes.forEach { n ->
            n.pointsMm.forEach { p -> xs.add(p.x); ys.add(p.y) }
        }

        if (xs.isEmpty() || ys.isEmpty()) {
            return doubleArrayOf(0.0, 0.0, 6000.0, 4500.0)
        }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val pad = max(450.0, max(maxX - minX, maxY - minY) * 0.06)
        return doubleArrayOf(minX - pad, minY - pad, maxX + pad, maxY + pad)
    }

    fun computePngDimensions(project: Project, options: ExportOptions): Pair<Int, Int> {
        val targetWidth = options.resolvedPngWidthPx()
        val bounds = computePlanBoundsMm(project, options.showFurniture)
        val planW = max(1000.0, bounds[2] - bounds[0])
        val planH = max(1000.0, bounds[3] - bounds[1])
        val rawAspect = planW / planH
        // Keep a balanced architectural sheet proportion even for very tall/wide plans
        val clampedAspect = rawAspect.coerceIn(0.68, 1.85)
        val extraBottomFactor = if (options.showTitleBlock) 1.12 else 1.04
        val height = ((targetWidth / clampedAspect) * extraBottomFactor).roundToInt()
            .coerceIn(480, ExportOptions.MAX_CUSTOM_WIDTH_PX)
        return targetWidth to height
    }

    fun computeLayoutMetrics(
        project: Project,
        options: ExportOptions,
        canvasWidth: Float,
        canvasHeight: Float,
        physicalPageWidthMm: Double? = null
    ): ExportLayoutMetrics {
        val bounds = computePlanBoundsMm(project, options.showFurniture)
        val minX = bounds[0]
        val minY = bounds[1]
        val maxX = bounds[2]
        val maxY = bounds[3]
        val spanX = max(500.0, maxX - minX)
        val spanY = max(500.0, maxY - minY)

        val shortEdge = min(canvasWidth, canvasHeight)
        val margin = (shortEdge * 0.042f).coerceAtLeast(16f)
        val maxTitleBlockH = max(44f, shortEdge * 0.14f)
        val titleBlockH = if (options.showTitleBlock) (shortEdge * 0.095f).coerceIn(min(44f, maxTitleBlockH), maxTitleBlockH) else 0f
        val topReserve = if (options.showNorthArrow) (shortEdge * 0.02f) else 0f
        val bottomReserve = if (options.showTitleBlock) titleBlockH + margin * 0.45f
        else if (options.showScaleBar) (shortEdge * 0.075f) else 0f

        val drawLeft = margin
        val drawTop = margin + topReserve
        val drawRight = (canvasWidth - margin).coerceAtLeast(drawLeft + 60f)
        val drawBottom = (canvasHeight - margin - bottomReserve).coerceAtLeast(drawTop + 60f)

        val availW = (drawRight - drawLeft).toDouble()
        val availH = (drawBottom - drawTop).toDouble()
        val innerPad = 0.92
        val scale = min((availW * innerPad) / spanX, (availH * innerPad) / spanY)

        val fittedW = spanX * scale
        val fittedH = spanY * scale
        val originX = (drawLeft + (availW - fittedW) * 0.5 - minX * scale).toFloat()
        val originY = (drawTop + (availH - fittedH) * 0.5 - minY * scale).toFloat()

        // Compute architectural scale label (e.g. 1 : 50)
        val autoScaleLabel = if (physicalPageWidthMm != null && physicalPageWidthMm > 1.0) {
            val canvasUnitsPerPaperMm = canvasWidth.toDouble() / physicalPageWidthMm
            val denom = (canvasUnitsPerPaperMm / scale).coerceAtLeast(1.0)
            formatArchitecturalScaleRatio(denom)
        } else {
            // For PNG, assume 300 DPI print reference (11.811 px per paper mm)
            val assumedPaperMm = canvasWidth.toDouble() / (300.0 / 25.4)
            val canvasUnitsPerPaperMm = canvasWidth.toDouble() / assumedPaperMm
            val denom = (canvasUnitsPerPaperMm / scale).coerceAtLeast(1.0)
            formatArchitecturalScaleRatio(denom)
        }

        return ExportLayoutMetrics(
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            planMinXMm = minX,
            planMinYMm = minY,
            planMaxXMm = maxX,
            planMaxYMm = maxY,
            scaleUnitsPerMm = scale,
            planOriginX = originX,
            planOriginY = originY,
            drawRectLeft = drawLeft,
            drawRectTop = drawTop,
            drawRectRight = drawRight,
            drawRectBottom = drawBottom,
            marginPx = margin,
            titleBlockHeightPx = titleBlockH,
            autoScaleLabel = autoScaleLabel
        )
    }

    fun formatArchitecturalScaleRatio(rawDenominator: Double): String {
        val rounded = when {
            rawDenominator < 10.0 -> max(1, rawDenominator.roundToInt())
            rawDenominator < 100.0 -> ((rawDenominator / 5.0).roundToInt() * 5).coerceAtLeast(10)
            rawDenominator < 500.0 -> ((rawDenominator / 10.0).roundToInt() * 10)
            else -> ((rawDenominator / 50.0).roundToInt() * 50)
        }
        return "1 : $rounded"
    }

    fun computeScaleBarSpec(
        scaleUnitsPerMm: Double,
        targetBarPx: Float,
        unitSystem: UnitSystem
    ): ScaleBarSpec {
        val targetMm = (targetBarPx / scaleUnitsPerMm).coerceAtLeast(100.0)
        return if (unitSystem == UnitSystem.FT_IN) {
            val mmPerFoot = 304.8
            val candidatesFt = listOf(1.0, 2.0, 4.0, 5.0, 10.0, 20.0, 25.0, 50.0, 100.0)
            val targetFt = targetMm / mmPerFoot
            val bestFt = candidatesFt.minByOrNull { kotlin.math.abs(it - targetFt) } ?: 10.0
            val halfText = if (bestFt % 2.0 == 0.0) "${(bestFt / 2.0).toInt()} ft" else String.format(Locale.US, "%.1f ft", bestFt / 2.0)
            ScaleBarSpec(
                totalLengthMm = bestFt * mmPerFoot,
                segmentCount = 4,
                label = "${bestFt.toInt()} ft",
                halfLabel = halfText
            )
        } else {
            val candidatesMm = listOf(200.0, 500.0, 1000.0, 2000.0, 4000.0, 5000.0, 10000.0, 20000.0, 50000.0)
            val bestMm = candidatesMm.minByOrNull { kotlin.math.abs(it - targetMm) } ?: 2000.0
            val fullLabel = formatScaleBarMetric(bestMm, unitSystem)
            val halfLabel = formatScaleBarMetric(bestMm * 0.5, unitSystem)
            ScaleBarSpec(
                totalLengthMm = bestMm,
                segmentCount = 4,
                label = fullLabel,
                halfLabel = halfLabel
            )
        }
    }

    private fun formatScaleBarMetric(mm: Double, unitSystem: UnitSystem): String {
        return when (unitSystem) {
            UnitSystem.MM -> "${mm.roundToInt()} mm"
            UnitSystem.CM -> "${(mm / 10.0).roundToInt()} cm"
            UnitSystem.M, UnitSystem.FT_IN -> {
                val m = mm / 1000.0
                if (kotlin.math.abs(m - m.roundToInt()) < 0.01) "${m.roundToInt()} m"
                else String.format(Locale.US, "%.1f m", m)
            }
        }
    }

    fun renderPreviewBitmap(project: Project, options: ExportOptions, maxSidePx: Int = 1100): Bitmap {
        val (fullW, fullH, physW) = if (options.format == ExportOutputFormat.PDF) {
            val (ptW, ptH) = options.resolvedPdfSizePt()
            val (mmW, _) = options.resolvedPdfSizeMm()
            Triple(ptW.toFloat(), ptH.toFloat(), mmW)
        } else {
            val (pxW, pxH) = computePngDimensions(project, options)
            Triple(pxW.toFloat(), pxH.toFloat(), null)
        }
        val ratio = maxSidePx.toFloat() / max(fullW, fullH)
        val previewW = max(120, (fullW * ratio).roundToInt())
        val previewH = max(120, (fullH * ratio).roundToInt())

        val bitmap = Bitmap.createBitmap(previewW, previewH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawProjectToCanvas(
            canvas = canvas,
            project = project,
            options = options,
            canvasWidth = previewW.toFloat(),
            canvasHeight = previewH.toFloat(),
            physicalPageWidthMm = physW
        )
        return bitmap
    }

    fun renderPngBitmap(project: Project, options: ExportOptions): Bitmap {
        val (widthPx, heightPx) = computePngDimensions(project, options)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawProjectToCanvas(
            canvas = canvas,
            project = project,
            options = options,
            canvasWidth = widthPx.toFloat(),
            canvasHeight = heightPx.toFloat(),
            physicalPageWidthMm = null
        )
        return bitmap
    }

    fun writePng(project: Project, options: ExportOptions, output: OutputStream) {
        val bitmap = renderPngBitmap(project, options)
        try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            output.flush()
        } finally {
            bitmap.recycle()
        }
    }

    fun writePdf(project: Project, options: ExportOptions, output: OutputStream) {
        val (ptW, ptH) = options.resolvedPdfSizePt()
        val (mmW, _) = options.resolvedPdfSizeMm()
        val doc = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(ptW, ptH, 1).create()
            val page = doc.startPage(pageInfo)
            drawProjectToCanvas(
                canvas = page.canvas,
                project = project,
                options = options,
                canvasWidth = ptW.toFloat(),
                canvasHeight = ptH.toFloat(),
                physicalPageWidthMm = mmW
            )
            doc.finishPage(page)
            doc.writeTo(output)
            output.flush()
        } finally {
            doc.close()
        }
    }

    fun drawProjectToCanvas(
        canvas: Canvas,
        project: Project,
        options: ExportOptions,
        canvasWidth: Float,
        canvasHeight: Float,
        physicalPageWidthMm: Double?
    ) {
        val metrics = computeLayoutMetrics(project, options, canvasWidth, canvasHeight, physicalPageWidthMm)
        val theme = resolveThemeColors(options.backgroundStyle, project.settings)
        val unit = min(canvasWidth, canvasHeight) / 1000f // normalized typographic & stroke scale factor

        // 1. Background
        if (!theme.isTransparent) {
            canvas.drawColor(theme.background)
        } else {
            canvas.drawColor(Color.TRANSPARENT)
        }

        // 2. Outer architectural sheet frame (subtle on transparent, crisp on white/blueprint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.sheetBorder
            strokeWidth = max(1.2f, 2.0f * unit)
        }
        val frameRect = RectF(
            metrics.marginPx * 0.55f,
            metrics.marginPx * 0.55f,
            canvasWidth - metrics.marginPx * 0.55f,
            canvasHeight - metrics.marginPx * 0.55f
        )
        if (!theme.isTransparent) {
            canvas.drawRect(frameRect, borderPaint)
        }

        // Clip plan content inside drawing viewport area
        canvas.save()
        canvas.clipRect(
            metrics.drawRectLeft,
            metrics.drawRectTop,
            metrics.drawRectRight,
            metrics.drawRectBottom
        )

        // 3. Grid
        if (options.showGrid) {
            drawGrid(canvas, project, metrics, theme, unit)
        }

        // 4. Rooms (floor fills + optional room names & areas)
        drawRooms(canvas, project, options, metrics, theme, unit)

        // 5. Furniture & fixtures
        if (options.showFurniture) {
            drawFurniture(canvas, project, metrics, theme, unit)
        }

        // 6. Walls (with true opening gaps so transparent backgrounds stay clean!)
        drawWallsAndOpenings(canvas, project, options, metrics, theme, unit)

        // 7. Freehand notes
        drawFreehandNotes(canvas, project, metrics, theme, unit)

        // 8. Dimension lines
        if (options.showDimensions) {
            drawDimensionLines(canvas, project, metrics, theme, unit)
        }

        // 9. Text labels
        drawLabels(canvas, project, metrics, theme, unit)

        canvas.restore()

        // 10. North Arrow (top-right inside sheet)
        if (options.showNorthArrow) {
            drawNorthArrow(canvas, metrics, theme, unit)
        }

        // 11. Scale Bar (bottom-left)
        if (options.showScaleBar) {
            drawScaleBar(canvas, project, metrics, theme, unit, options.showTitleBlock)
        }

        // 12. Title Block (bottom-right / bottom strip)
        if (options.showTitleBlock) {
            drawTitleBlock(canvas, project, options, metrics, theme, unit)
        }
    }

    private fun resolveThemeColors(style: ExportBackgroundStyle, settings: ProjectSettings): ExportThemeColors {
        return when (style) {
            ExportBackgroundStyle.BOARD -> {
                val board = BoardBackgroundEngine.resolveCanvasColors(settings)
                val bgArgb = settings.resolvedBoardBackgroundArgb()
                val isDark = BoardBackgroundEngine.isDarkBackground(bgArgb)
                val isBp = settings.boardBackgroundPreset == BoardBackgroundPreset.BLUEPRINT
                val titleBg = if (isDark) {
                    BoardBackgroundEngine.blendArgb(bgArgb, 0xFF000000L, 0.22).toInt()
                } else {
                    BoardBackgroundEngine.blendArgb(bgArgb, 0xFFFFFFFFL, 0.45).toInt()
                }
                val dimPillBg = if (isDark) {
                    BoardBackgroundEngine.blendArgb(bgArgb, 0xFF000000L, 0.28).toInt()
                } else {
                    BoardBackgroundEngine.blendArgb(bgArgb, 0xFFFFFFFFL, 0.78).toInt()
                }
                ExportThemeColors(
                    background = bgArgb.toInt(),
                    backgroundArgbLong = bgArgb,
                    sheetBorder = board.roomLabelText.toArgb(),
                    minorGrid = board.gridMinor.toArgb(),
                    majorGrid = board.gridMajor.toArgb(),
                    wallOverride = null,
                    defaultWallFallback = if (isDark) board.defaultWallOnCanvas.toArgb() else null,
                    roomFillOverride = null,
                    roomStroke = board.roomAreaText.toArgb(),
                    roomText = board.roomLabelText.toArgb(),
                    dimensionColor = board.selectionAccent.toArgb(),
                    dimensionPillBg = dimPillBg,
                    dimensionPillBorder = board.gridMajor.toArgb(),
                    openingColor = board.windowAccent.toArgb(),
                    furnitureStrokeOverride = null,
                    furnitureFillAlpha = (ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY * 255f).roundToInt(),
                    textPrimary = board.roomLabelText.toArgb(),
                    textSecondary = board.roomAreaText.toArgb(),
                    titleBlockBg = titleBg,
                    titleBlockBorder = board.roomLabelText.toArgb(),
                    scaleBarDark = board.scaleBarColor.toArgb(),
                    scaleBarLight = bgArgb.toInt(),
                    isTransparent = false,
                    isBlueprint = isBp,
                    isDarkBoard = isDark
                )
            }
            ExportBackgroundStyle.WHITE -> ExportThemeColors(
                background = Color.WHITE,
                backgroundArgbLong = 0xFFFFFFFFL,
                sheetBorder = Color.rgb(15, 46, 43),
                minorGrid = Color.rgb(216, 232, 229),
                majorGrid = Color.rgb(197, 221, 217),
                wallOverride = null,
                defaultWallFallback = null,
                roomFillOverride = null,
                roomStroke = Color.argb(120, 15, 46, 43),
                roomText = Color.rgb(15, 46, 43),
                dimensionColor = Color.rgb(11, 110, 102),
                dimensionPillBg = Color.argb(242, 255, 255, 255),
                dimensionPillBorder = Color.rgb(197, 221, 217),
                openingColor = Color.rgb(11, 110, 102),
                furnitureStrokeOverride = null,
                furnitureFillAlpha = 46,
                textPrimary = Color.rgb(15, 46, 43),
                textSecondary = Color.rgb(76, 104, 100),
                titleBlockBg = Color.rgb(244, 250, 249),
                titleBlockBorder = Color.rgb(15, 46, 43),
                scaleBarDark = Color.rgb(15, 46, 43),
                scaleBarLight = Color.WHITE,
                isTransparent = false,
                isBlueprint = false,
                isDarkBoard = false
            )
            ExportBackgroundStyle.TRANSPARENT -> ExportThemeColors(
                background = Color.TRANSPARENT,
                backgroundArgbLong = 0xFFFFFFFFL,
                sheetBorder = Color.argb(180, 15, 46, 43),
                minorGrid = Color.argb(56, 76, 104, 100),
                majorGrid = Color.argb(104, 15, 46, 43),
                wallOverride = null,
                defaultWallFallback = null,
                roomFillOverride = null,
                roomStroke = Color.argb(130, 15, 46, 43),
                roomText = Color.rgb(15, 46, 43),
                dimensionColor = Color.rgb(11, 110, 102),
                dimensionPillBg = Color.argb(235, 255, 255, 255),
                dimensionPillBorder = Color.rgb(197, 221, 217),
                openingColor = Color.rgb(11, 110, 102),
                furnitureStrokeOverride = null,
                furnitureFillAlpha = 50,
                textPrimary = Color.rgb(15, 46, 43),
                textSecondary = Color.rgb(76, 104, 100),
                titleBlockBg = Color.argb(228, 244, 250, 249),
                titleBlockBorder = Color.rgb(15, 46, 43),
                scaleBarDark = Color.rgb(15, 46, 43),
                scaleBarLight = Color.argb(228, 255, 255, 255),
                isTransparent = true,
                isBlueprint = false,
                isDarkBoard = false
            )
            ExportBackgroundStyle.BLUEPRINT -> ExportThemeColors(
                background = Color.rgb(10, 42, 84),
                backgroundArgbLong = 0xFF0A2A54L,
                sheetBorder = Color.argb(220, 219, 238, 255),
                minorGrid = Color.argb(38, 125, 190, 255),
                majorGrid = Color.argb(82, 168, 216, 255),
                wallOverride = Color.rgb(245, 250, 255),
                defaultWallFallback = Color.rgb(245, 250, 255),
                roomFillOverride = Color.argb(34, 125, 211, 252),
                roomStroke = Color.argb(120, 186, 230, 253),
                roomText = Color.rgb(240, 249, 255),
                dimensionColor = Color.rgb(125, 211, 252),
                dimensionPillBg = Color.rgb(11, 48, 96),
                dimensionPillBorder = Color.rgb(125, 211, 252),
                openingColor = Color.rgb(186, 230, 253),
                furnitureStrokeOverride = Color.rgb(224, 242, 254),
                furnitureFillAlpha = 32,
                textPrimary = Color.rgb(244, 249, 255),
                textSecondary = Color.rgb(186, 222, 252),
                titleBlockBg = Color.rgb(8, 34, 70),
                titleBlockBorder = Color.rgb(219, 238, 255),
                scaleBarDark = Color.rgb(240, 249, 255),
                scaleBarLight = Color.rgb(10, 42, 84),
                isTransparent = false,
                isBlueprint = true,
                isDarkBoard = true
            )
        }
    }

    private fun toCanvasX(mmX: Double, m: ExportLayoutMetrics): Float =
        (m.planOriginX + mmX * m.scaleUnitsPerMm).toFloat()

    private fun toCanvasY(mmY: Double, m: ExportLayoutMetrics): Float =
        (m.planOriginY + mmY * m.scaleUnitsPerMm).toFloat()

    private fun drawGrid(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val baseStepMm = project.settings.gridSizeMm.coerceAtLeast(10.0)
        val majorEvery = project.settings.majorGridEveryN.coerceIn(2, 20)
        var stepMm = baseStepMm
        while (stepMm * m.scaleUnitsPerMm < max(8f, 10f * unit)) {
            stepMm *= 2.0
        }

        val leftMm = (m.drawRectLeft - m.planOriginX) / m.scaleUnitsPerMm
        val rightMm = (m.drawRectRight - m.planOriginX) / m.scaleUnitsPerMm
        val topMm = (m.drawRectTop - m.planOriginY) / m.scaleUnitsPerMm
        val bottomMm = (m.drawRectBottom - m.planOriginY) / m.scaleUnitsPerMm

        val minorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.minorGrid
            strokeWidth = max(0.6f, 0.9f * unit)
        }
        val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.majorGrid
            strokeWidth = max(1.0f, 1.5f * unit)
        }

        val startIdxX = floor(leftMm / stepMm).toInt()
        val endIdxX = floor(rightMm / stepMm).toInt() + 1
        for (i in startIdxX..endIdxX) {
            val x = toCanvasX(i * stepMm, m)
            if (x < m.drawRectLeft || x > m.drawRectRight) continue
            val isMajor = i % majorEvery == 0
            canvas.drawLine(x, m.drawRectTop, x, m.drawRectBottom, if (isMajor) majorPaint else minorPaint)
        }

        val startIdxY = floor(topMm / stepMm).toInt()
        val endIdxY = floor(bottomMm / stepMm).toInt() + 1
        for (j in startIdxY..endIdxY) {
            val y = toCanvasY(j * stepMm, m)
            if (y < m.drawRectTop || y > m.drawRectBottom) continue
            val isMajor = j % majorEvery == 0
            canvas.drawLine(m.drawRectLeft, y, m.drawRectRight, y, if (isMajor) majorPaint else minorPaint)
        }
    }

    private fun drawRooms(
        canvas: Canvas,
        project: Project,
        options: ExportOptions,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.roomStroke
            strokeWidth = max(0.8f, 1.2f * unit)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.roomText
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = max(10f, 20f * unit)
        }
        val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textSecondary
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = max(8.5f, 16f * unit)
        }

        project.rooms.forEach { room ->
            if (room.polygonMm.size < 3) return@forEach
            val path = Path()
            room.polygonMm.forEachIndexed { idx, pt ->
                val x = toCanvasX(pt.x, m)
                val y = toCanvasY(pt.y, m)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()

            val effectiveRoomFill = theme.roomFillOverride ?: room.colorArgb.toInt()
            fillPaint.color = effectiveRoomFill
            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)

            if (options.showRoomNamesAndAreas) {
                val effectiveFillLong = effectiveRoomFill.toLong() and 0xFFFFFFFFL
                val fillOpacity = ArchitecturalPalette.opacityOf(effectiveFillLong)
                val adaptiveRoomText = BoardBackgroundEngine.readableTextOverFill(
                    fillColorArgb = effectiveFillLong,
                    fillAlpha = fillOpacity,
                    boardBgColor = ComposeColor(theme.backgroundArgbLong),
                    defaultTextColor = ComposeColor(theme.roomText)
                ).toArgb()
                titlePaint.color = adaptiveRoomText
                val compositedRoomBg = BoardBackgroundEngine.blendArgb(
                    theme.backgroundArgbLong,
                    ArchitecturalPalette.opaqueOf(effectiveFillLong),
                    fillOpacity.toDouble()
                )
                areaPaint.color = if (BoardBackgroundEngine.isDarkBackground(compositedRoomBg)) {
                    Color.argb(214, 226, 242, 240)
                } else {
                    Color.argb(214, 48, 72, 68)
                }

                val center = GeometryEngine.polygonVisualCenterMm(room.polygonMm)
                val cx = toCanvasX(center.x, m)
                val cy = toCanvasY(center.y, m)
                val areaSqM = GeometryEngine.polygonAreaSqM(room.polygonMm)
                val areaText = GeometryEngine.formatArea(
                    areaSqM,
                    project.settings.unitSystem,
                    project.settings.dimensionDecimals
                )
                canvas.drawText(room.name, cx, cy - 3f * unit, titlePaint)
                canvas.drawText(areaText, cx, cy + areaPaint.textSize + 2f * unit, areaPaint)
            }
        }
    }

    private fun drawFurniture(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textSecondary
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        project.furniture.forEach { item ->
            val cx = toCanvasX(item.centerMm.x, m)
            val cy = toCanvasY(item.centerMm.y, m)
            val w = (item.widthMm * m.scaleUnitsPerMm).toFloat()
            val d = (item.depthMm * m.scaleUnitsPerMm).toFloat()
            if (w < 2f || d < 2f) return@forEach

            val baseColor = when {
                theme.furnitureStrokeOverride != null -> theme.furnitureStrokeOverride
                theme.isDarkBoard && item.colorArgb == ArchitecturalPalette.WALL_SLATE ->
                    theme.defaultWallFallback ?: item.colorArgb.toInt()
                else -> item.colorArgb.toInt()
            }
            val r = Color.red(baseColor)
            val g = Color.green(baseColor)
            val b = Color.blue(baseColor)
            val effectiveFillOpacity = item.fillOpacity.coerceIn(0.05f, 1f)
            val effectiveFillAlpha = if (theme.furnitureStrokeOverride != null) {
                theme.furnitureFillAlpha
            } else {
                (effectiveFillOpacity * 255f).roundToInt().coerceIn(13, 255)
            }

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate(item.rotationDeg)

            val rect = RectF(-w / 2f, -d / 2f, w / 2f, d / 2f)
            val corner = min(w, d) * 0.08f

            fillPaint.color = Color.argb(effectiveFillAlpha, r, g, b)
            canvas.drawRoundRect(rect, corner, corner, fillPaint)

            strokePaint.color = baseColor
            strokePaint.strokeWidth = max(1.1f, 1.8f * unit)
            canvas.drawRoundRect(rect, corner, corner, strokePaint)

            detailPaint.color = Color.argb(180, r, g, b)
            detailPaint.strokeWidth = max(0.8f, 1.2f * unit)
            drawFurnitureInterior(canvas, item, w, d, detailPaint)

            val minDim = min(w, d)
            if (minDim >= max(16f, 24f * unit)) {
                val labelColorInt = BoardBackgroundEngine.readableTextOverFill(
                    fillColorArgb = baseColor.toLong() and 0xFFFFFFFFL,
                    fillAlpha = effectiveFillAlpha / 255f,
                    boardBgColor = ComposeColor(theme.backgroundArgbLong),
                    defaultTextColor = ComposeColor(theme.textPrimary)
                ).toArgb()
                namePaint.color = labelColorInt
                dimPaint.color = Color.argb(
                    210,
                    Color.red(labelColorInt),
                    Color.green(labelColorInt),
                    Color.blue(labelColorInt)
                )
                namePaint.textSize = (minDim * 0.22f).coerceIn(max(7f, 10f * unit), max(11f, 16f * unit))
                canvas.drawText(item.name, 0f, -1f * unit, namePaint)
                if (minDim >= max(24f, 38f * unit)) {
                    val dimLabel = "${GeometryEngine.formatLength(item.widthMm, project.settings.unitSystem, 1)} × ${GeometryEngine.formatLength(item.depthMm, project.settings.unitSystem, 1)}"
                    dimPaint.textSize = (namePaint.textSize * 0.78f).coerceAtLeast(6.5f)
                    canvas.drawText(dimLabel, 0f, dimPaint.textSize + 2f * unit, dimPaint)
                }
            }

            canvas.restore()
        }
    }

    private fun drawFurnitureInterior(
        canvas: Canvas,
        item: FurnitureItem,
        w: Float,
        d: Float,
        paint: Paint
    ) {
        val hw = w / 2f
        val hd = d / 2f
        when (item.category) {
            FurnitureCategory.BED -> {
                canvas.drawLine(-hw, -hd + d * 0.28f, hw, -hd + d * 0.28f, paint)
                val padX = w * 0.08f
                val pW = w * 0.36f
                val pH = d * 0.18f
                val pY = -hd + d * 0.05f
                canvas.drawRoundRect(RectF(-hw + padX, pY, -hw + padX + pW, pY + pH), 3f, 3f, paint)
                canvas.drawRoundRect(RectF(hw - padX - pW, pY, hw - padX, pY + pH), 3f, 3f, paint)
            }
            FurnitureCategory.SOFA -> {
                val backY = -hd + d * 0.26f
                canvas.drawLine(-hw, backY, hw, backY, paint)
                canvas.drawLine(-hw + w * 0.12f, backY, -hw + w * 0.12f, hd, paint)
                canvas.drawLine(hw - w * 0.12f, backY, hw - w * 0.12f, hd, paint)
                canvas.drawLine(0f, backY, 0f, hd, paint)
            }
            FurnitureCategory.DINING_TABLE -> {
                val r = min(w, d) * 0.12f
                canvas.drawCircle(-w * 0.25f, -hd - r * 0.55f, r, paint)
                canvas.drawCircle(w * 0.25f, -hd - r * 0.55f, r, paint)
                canvas.drawCircle(-w * 0.25f, hd + r * 0.55f, r, paint)
                canvas.drawCircle(w * 0.25f, hd + r * 0.55f, r, paint)
            }
            FurnitureCategory.CHAIR -> {
                val backY = -hd + d * 0.24f
                canvas.drawLine(-hw, backY, hw, backY, paint)
                canvas.drawRect(-hw * 0.78f, backY + d * 0.08f, hw * 0.78f, hd * 0.82f, paint)
            }
            FurnitureCategory.KITCHEN_UNIT -> {
                val bR = min(w, d) * 0.13f
                canvas.drawCircle(-w * 0.25f, -d * 0.15f, bR, paint)
                canvas.drawCircle(-w * 0.25f, d * 0.15f, bR, paint)
                canvas.drawRect(w * 0.06f, -d * 0.34f, w * 0.42f, d * 0.34f, paint)
            }
            FurnitureCategory.WALL_CABINET -> {
                canvas.drawLine(0f, -hd, 0f, hd, paint)
                canvas.drawRect(-hw * 0.82f, -hd * 0.72f, hw * 0.82f, hd * 0.72f, paint)
            }
            FurnitureCategory.TOILET -> {
                val tankBottom = -hd + d * 0.3f
                canvas.drawLine(-hw, tankBottom, hw, tankBottom, paint)
                canvas.drawOval(RectF(-hw * 0.72f, tankBottom + d * 0.05f, hw * 0.72f, hd * 0.9f), paint)
            }
            FurnitureCategory.SINK -> {
                canvas.drawOval(RectF(-hw * 0.72f, -hd * 0.65f, hw * 0.72f, hd * 0.75f), paint)
                canvas.drawCircle(0f, 0f, min(w, d) * 0.08f, paint)
            }
            FurnitureCategory.BATH -> {
                val inset = min(w, d) * 0.12f
                canvas.drawRoundRect(
                    RectF(-hw + inset, -hd + inset, hw - inset, hd - inset),
                    inset * 1.4f,
                    inset * 1.4f,
                    paint
                )
                canvas.drawCircle(-hw + inset * 2.2f, 0f, min(w, d) * 0.06f, paint)
            }
            FurnitureCategory.WARDROBE -> {
                canvas.drawLine(-hw, 0f, hw, 0f, paint)
                canvas.drawLine(-hw, -hd, hw, hd, paint)
                canvas.drawLine(-hw, hd, hw, -hd, paint)
            }
        }
    }

    private fun drawWallsAndOpenings(
        canvas: Canvas,
        project: Project,
        options: ExportOptions,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val openingsByWall = project.openings.groupBy { it.wallId }
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        // Draw walls split around openings so transparent PNG cutouts remain truly transparent!
        project.walls.forEach { wall ->
            val len = wall.lengthMm
            if (len < 1.0) return@forEach
            val tx = (wall.endMm.x - wall.startMm.x) / len
            val ty = (wall.endMm.y - wall.startMm.y) / len
            val strokePx = max(2.2f, (wall.thicknessMm * m.scaleUnitsPerMm).toFloat())

            wallPaint.color = when {
                theme.wallOverride != null -> theme.wallOverride
                theme.defaultWallFallback != null && wall.colorArgb == ArchitecturalPalette.WALL_SLATE ->
                    theme.defaultWallFallback
                else -> wall.colorArgb.toInt()
            }
            wallPaint.strokeWidth = strokePx

            val hosted = openingsByWall[wall.id].orEmpty()
                .mapNotNull { op ->
                    val half = min(op.widthMm * 0.5, len * 0.48)
                    val c = ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm, op.widthMm, len)
                    (c - half).coerceAtLeast(0.0) to (c + half).coerceAtMost(len)
                }
                .sortedBy { it.first }

            if (hosted.isEmpty()) {
                canvas.drawLine(
                    toCanvasX(wall.startMm.x, m),
                    toCanvasY(wall.startMm.y, m),
                    toCanvasX(wall.endMm.x, m),
                    toCanvasY(wall.endMm.y, m),
                    wallPaint
                )
            } else {
                // Draw solid wall segments outside opening intervals
                var cursor = 0.0
                val segPaint = Paint(wallPaint).apply { strokeCap = Paint.Cap.BUTT }
                hosted.forEach { (opStart, opEnd) ->
                    if (opStart > cursor + 1.0) {
                        canvas.drawLine(
                            toCanvasX(wall.startMm.x + tx * cursor, m),
                            toCanvasY(wall.startMm.y + ty * cursor, m),
                            toCanvasX(wall.startMm.x + tx * opStart, m),
                            toCanvasY(wall.startMm.y + ty * opStart, m),
                            segPaint
                        )
                    }
                    cursor = max(cursor, opEnd)
                }
                if (len > cursor + 1.0) {
                    canvas.drawLine(
                        toCanvasX(wall.startMm.x + tx * cursor, m),
                        toCanvasY(wall.startMm.y + ty * cursor, m),
                        toCanvasX(wall.endMm.x, m),
                        toCanvasY(wall.endMm.y, m),
                        segPaint
                    )
                }
                // Round caps at actual wall endpoints
                val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = wallPaint.color
                }
                canvas.drawCircle(toCanvasX(wall.startMm.x, m), toCanvasY(wall.startMm.y, m), strokePx * 0.5f, capPaint)
                canvas.drawCircle(toCanvasX(wall.endMm.x, m), toCanvasY(wall.endMm.y, m), strokePx * 0.5f, capPaint)
            }

            if (options.showDimensions) {
                drawWallDimensionPill(canvas, wall, project, m, theme, unit)
            }
        }

        // Draw Doors and Windows cleanly inside wall gaps
        val wallsById = project.walls.associateBy { it.id }
        val jambPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        val leafPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.openingColor
            strokeCap = Paint.Cap.ROUND
            strokeWidth = max(1.6f, 2.8f * unit)
        }
        val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.openingColor
            strokeWidth = max(1.0f, 1.5f * unit)
            pathEffect = DashPathEffect(floatArrayOf(max(3f, 6f * unit), max(2.5f, 4.5f * unit)), 0f)
        }
        val glazingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.openingColor
            strokeWidth = max(1.1f, 1.8f * unit)
        }

        project.openings.forEach { opening ->
            val wall = wallsById[opening.wallId] ?: return@forEach
            val geom = ObjectSnapEngine.openingWorldGeometry(opening, wall) ?: return@forEach

            val sx = toCanvasX(geom.startMm.x, m)
            val sy = toCanvasY(geom.startMm.y, m)
            val ex = toCanvasX(geom.endMm.x, m)
            val ey = toCanvasY(geom.endMm.y, m)
            val halfThickPx = max(1.5f, (wall.thicknessMm * 0.5 * m.scaleUnitsPerMm).toFloat())
            val nx = geom.normalX.toFloat()
            val ny = geom.normalY.toFloat()

            // Jamb end-caps
            val resolvedWallColor = when {
                theme.wallOverride != null -> theme.wallOverride
                theme.defaultWallFallback != null && wall.colorArgb == ArchitecturalPalette.WALL_SLATE ->
                    theme.defaultWallFallback
                else -> wall.colorArgb.toInt()
            }
            val resolvedOpeningColor = when {
                theme.wallOverride != null && opening.colorArgb == null -> theme.openingColor
                opening.colorArgb != null -> opening.colorArgb.toInt()
                else -> theme.openingColor
            }
            jambPaint.color = resolvedWallColor
            jambPaint.strokeWidth = max(1.4f, 2.2f * unit)
            canvas.drawLine(sx - nx * halfThickPx, sy - ny * halfThickPx, sx + nx * halfThickPx, sy + ny * halfThickPx, jambPaint)
            canvas.drawLine(ex - nx * halfThickPx, ey - ny * halfThickPx, ex + nx * halfThickPx, ey + ny * halfThickPx, jambPaint)

            if (opening.kind == OpeningKind.DOOR) {
                leafPaint.color = resolvedOpeningColor
                arcPaint.color = resolvedOpeningColor
                val hx = toCanvasX(geom.hingeMm.x, m)
                val hy = toCanvasY(geom.hingeMm.y, m)
                val lx = toCanvasX(geom.latchMm.x, m)
                val ly = toCanvasY(geom.latchMm.y, m)
                val tx = toCanvasX(geom.openLeafTipMm.x, m)
                val ty = toCanvasY(geom.openLeafTipMm.y, m)

                canvas.drawLine(hx, hy, tx, ty, leafPaint)

                val radiusPx = hypot((lx - hx).toDouble(), (ly - hy).toDouble()).toFloat()
                if (radiusPx > 2f) {
                    val startAngleDeg = Math.toDegrees(atan2((ly - hy).toDouble(), (lx - hx).toDouble())).toFloat()
                    val endAngleDeg = Math.toDegrees(atan2((ty - hy).toDouble(), (tx - hx).toDouble())).toFloat()
                    var sweep = endAngleDeg - startAngleDeg
                    while (sweep > 180f) sweep -= 360f
                    while (sweep < -180f) sweep += 360f
                    val arcRect = RectF(hx - radiusPx, hy - radiusPx, hx + radiusPx, hy + radiusPx)
                    canvas.drawArc(arcRect, startAngleDeg, sweep, false, arcPaint)
                }
            } else {
                // Window: crisp thin double glazing lines
                glazingPaint.color = resolvedOpeningColor
                val gapOff = max(1.6f, halfThickPx * 0.38f)
                canvas.drawLine(sx + nx * gapOff, sy + ny * gapOff, ex + nx * gapOff, ey + ny * gapOff, glazingPaint)
                canvas.drawLine(sx - nx * gapOff, sy - ny * gapOff, ex - nx * gapOff, ey - ny * gapOff, glazingPaint)
            }
        }
    }

    private fun drawWallDimensionPill(
        canvas: Canvas,
        wall: Wall,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val sx = toCanvasX(wall.startMm.x, m)
        val sy = toCanvasY(wall.startMm.y, m)
        val ex = toCanvasX(wall.endMm.x, m)
        val ey = toCanvasY(wall.endMm.y, m)
        val segPx = hypot((ex - sx).toDouble(), (ey - sy).toDouble()).toFloat()
        if (segPx < max(26f, 40f * unit)) return

        val midX = (sx + ex) * 0.5f
        val midY = (sy + ey) * 0.5f
        val dx = ex - sx
        val dy = ey - sy
        val nx = -dy / segPx
        val ny = dx / segPx
        val wallThickPx = max(2.2f, (wall.thicknessMm * m.scaleUnitsPerMm).toFloat())
        val offsetPx = wallThickPx * 0.5f + max(8f, 15f * unit)

        val labelText = GeometryEngine.formatLength(
            wall.lengthMm,
            project.settings.unitSystem,
            project.settings.dimensionDecimals
        )
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textSize = max(7.5f, 13.5f * unit)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val tw = textPaint.measureText(labelText)
        val padH = max(3.5f, 6f * unit)
        val padV = max(2f, 3.5f * unit)
        val cx = midX + nx * offsetPx
        val cy = midY + ny * offsetPx
        val rect = RectF(
            cx - tw * 0.5f - padH,
            cy - textPaint.textSize * 0.72f - padV,
            cx + tw * 0.5f + padH,
            cy + textPaint.textSize * 0.28f + padV
        )
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.dimensionPillBg
        }
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.dimensionPillBorder
            strokeWidth = max(0.7f, 1.0f * unit)
        }
        val cr = max(3f, 5f * unit)
        canvas.drawRoundRect(rect, cr, cr, pillBg)
        canvas.drawRoundRect(rect, cr, cr, pillBorder)
        canvas.drawText(labelText, cx, cy, textPaint)
    }

    private fun drawDimensionLines(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(1.0f, 1.6f * unit)
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = max(8f, 14f * unit)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.dimensionPillBg
        }

        project.dimensions.forEach { dim ->
            val sx = toCanvasX(dim.startMm.x, m)
            val sy = toCanvasY(dim.startMm.y, m)
            val ex = toCanvasX(dim.endMm.x, m)
            val ey = toCanvasY(dim.endMm.y, m)
            val lenPx = hypot((ex - sx).toDouble(), (ey - sy).toDouble()).toFloat()
            if (lenPx < 2f) return@forEach

            val col = when {
                theme.wallOverride != null -> theme.dimensionColor
                theme.isDarkBoard && dim.colorArgb == ArchitecturalPalette.WALL_SLATE -> theme.dimensionColor
                else -> dim.colorArgb.toInt()
            }
            linePaint.color = col
            textPaint.color = col

            canvas.drawLine(sx, sy, ex, ey, linePaint)
            val nx = -(ey - sy) / lenPx
            val ny = (ex - sx) / lenPx
            val tick = max(4f, 7f * unit)
            canvas.drawLine(sx - nx * tick, sy - ny * tick, sx + nx * tick, sy + ny * tick, linePaint)
            canvas.drawLine(ex - nx * tick, ey - ny * tick, ex + nx * tick, ey + ny * tick, linePaint)

            val label = GeometryEngine.formatLength(
                dim.lengthMm,
                project.settings.unitSystem,
                project.settings.dimensionDecimals
            )
            val midX = (sx + ex) * 0.5f
            val midY = (sy + ey) * 0.5f
            val tw = textPaint.measureText(label)
            val pad = max(3f, 5f * unit)
            val rect = RectF(
                midX - tw * 0.5f - pad,
                midY - textPaint.textSize * 0.72f - pad * 0.5f,
                midX + tw * 0.5f + pad,
                midY + textPaint.textSize * 0.28f + pad * 0.5f
            )
            canvas.drawRoundRect(rect, pad, pad, bgPaint)
            canvas.drawRoundRect(rect, pad, pad, linePaint)
            canvas.drawText(label, midX, midY, textPaint)
        }
    }

    private fun drawFreehandNotes(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        project.freehandNotes.forEach { note ->
            if (note.pointsMm.size < 2) return@forEach
            val path = Path()
            note.pointsMm.forEachIndexed { idx, pt ->
                val x = toCanvasX(pt.x, m)
                val y = toCanvasY(pt.y, m)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.color = when {
                theme.wallOverride != null -> Color.rgb(253, 224, 71)
                theme.isDarkBoard && note.colorArgb == ArchitecturalPalette.WALL_SLATE ->
                    theme.defaultWallFallback ?: Color.WHITE
                else -> note.colorArgb.toInt()
            }
            paint.strokeWidth = max(1.2f, (note.baseWidthMm * m.scaleUnitsPerMm).toFloat().coerceAtMost(6f * unit))
            canvas.drawPath(path, paint)
        }
    }

    private fun drawLabels(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = max(9f, 17f * unit)
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.dimensionPillBg
        }
        project.labels.forEach { label ->
            val x = toCanvasX(label.positionMm.x, m)
            val y = toCanvasY(label.positionMm.y, m)
            paint.color = when {
                theme.wallOverride != null -> theme.textPrimary
                theme.isDarkBoard && label.colorArgb == ArchitecturalPalette.WALL_SLATE -> theme.textPrimary
                else -> label.colorArgb.toInt()
            }
            val tw = paint.measureText(label.text)
            val padH = max(4f, 7f * unit)
            val padV = max(2f, 4f * unit)
            canvas.drawRoundRect(
                RectF(x - tw * 0.5f - padH, y - paint.textSize * 0.78f - padV, x + tw * 0.5f + padH, y + paint.textSize * 0.25f + padV),
                padH * 0.6f,
                padH * 0.6f,
                bgPaint
            )
            canvas.drawText(label.text, x, y, paint)
        }
    }

    private fun drawNorthArrow(
        canvas: Canvas,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val radius = max(16f, 30f * unit)
        val cx = m.canvasWidth - m.marginPx - radius * 1.15f
        val cy = m.marginPx + radius * 1.35f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.titleBlockBg
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.textPrimary
            strokeWidth = max(1.1f, 1.8f * unit)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.textPrimary
        }

        canvas.drawCircle(cx, cy, radius, bgPaint)
        canvas.drawCircle(cx, cy, radius, strokePaint)

        // Split architectural north pointer (left dark, right outlined)
        val tipY = cy - radius * 0.68f
        val baseY = cy + radius * 0.52f
        val midY = cy + radius * 0.22f
        val halfW = radius * 0.34f

        val leftHalf = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx - halfW, baseY)
            lineTo(cx, midY)
            close()
        }
        val rightHalf = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx + halfW, baseY)
            lineTo(cx, midY)
            close()
        }
        canvas.drawPath(leftHalf, fillPaint)
        canvas.drawPath(rightHalf, strokePaint)

        val nPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = max(9f, 16f * unit)
        }
        canvas.drawText("N", cx, cy - radius - max(3f, 5f * unit), nPaint)
    }

    private fun drawScaleBar(
        canvas: Canvas,
        project: Project,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float,
        hasTitleBlock: Boolean
    ) {
        val maxTargetW = max(60f, m.canvasWidth * 0.26f)
        val targetWidthPx = (m.canvasWidth * 0.18f).coerceIn(min(60f, maxTargetW), maxTargetW)
        val spec = computeScaleBarSpec(m.scaleUnitsPerMm, targetWidthPx, project.settings.unitSystem)
        val maxBarW = max(48f, m.canvasWidth * 0.34f)
        val barWidthPx = (spec.totalLengthMm * m.scaleUnitsPerMm).toFloat()
            .coerceIn(min(48f, maxBarW), maxBarW)
        val barHeightPx = max(5f, 9f * unit)

        val left = m.marginPx
        val bottom = if (hasTitleBlock) {
            m.canvasHeight - m.marginPx - m.titleBlockHeightPx - max(10f, 16f * unit)
        } else {
            m.canvasHeight - m.marginPx - max(6f, 10f * unit)
        }
        val top = bottom - barHeightPx

        // Backing plate for legibility over grid / transparent
        val platePad = max(5f, 8f * unit)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textSize = max(7.5f, 13f * unit)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.titleBlockBg
        }
        val plateRect = RectF(
            left - platePad,
            top - labelPaint.textSize - platePad * 1.1f,
            left + barWidthPx + platePad * 1.4f,
            bottom + platePad * 0.8f
        )
        canvas.drawRoundRect(plateRect, max(3f, 5f * unit), max(3f, 5f * unit), platePaint)

        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.scaleBarDark
        }
        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.scaleBarLight
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.scaleBarDark
            strokeWidth = max(0.9f, 1.4f * unit)
        }

        val segW = barWidthPx / spec.segmentCount
        for (i in 0 until spec.segmentCount) {
            val segRect = RectF(left + i * segW, top, left + (i + 1) * segW, bottom)
            canvas.drawRect(segRect, if (i % 2 == 0) darkPaint else lightPaint)
        }
        canvas.drawRect(RectF(left, top, left + barWidthPx, bottom), borderPaint)

        labelPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("0", left, top - max(3f, 4.5f * unit), labelPaint)
        labelPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(spec.halfLabel, left + barWidthPx * 0.5f, top - max(3f, 4.5f * unit), labelPaint)
        labelPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(spec.label, left + barWidthPx, top - max(3f, 4.5f * unit), labelPaint)
    }

    private fun drawTitleBlock(
        canvas: Canvas,
        project: Project,
        options: ExportOptions,
        m: ExportLayoutMetrics,
        theme: ExportThemeColors,
        unit: Float
    ) {
        val left = m.marginPx
        val right = m.canvasWidth - m.marginPx
        val bottom = m.canvasHeight - m.marginPx * 0.85f
        val top = bottom - m.titleBlockHeightPx
        val blockRect = RectF(left, top, right, bottom)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = theme.titleBlockBg
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.titleBlockBorder
            strokeWidth = max(1.2f, 2.0f * unit)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = theme.titleBlockBorder
            strokeWidth = max(0.8f, 1.2f * unit)
        }

        canvas.drawRect(blockRect, bgPaint)
        canvas.drawRect(blockRect, borderPaint)

        val totalW = right - left
        val col1End = left + totalW * 0.42f // Project Name + Total Area
        val col2End = left + totalW * 0.62f // Author
        val col3End = left + totalW * 0.80f // Date
        // col4 = Scale

        canvas.drawLine(col1End, top, col1End, bottom, dividerPaint)
        canvas.drawLine(col2End, top, col2End, bottom, dividerPaint)
        canvas.drawLine(col3End, top, col3End, bottom, dividerPaint)

        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textSecondary
            textSize = max(6.5f, 10.5f * unit)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textSize = max(9f, 16.5f * unit)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val monoValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textPrimary
            textSize = max(8.5f, 15f * unit)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }

        val padX = max(6f, 12f * unit)
        val captionY = top + m.titleBlockHeightPx * 0.32f
        val valueY = top + m.titleBlockHeightPx * 0.74f

        val projectTitle = options.titleBlockProjectName.trim().ifEmpty { project.name }
        val totalSqM = project.rooms.sumOf { GeometryEngine.polygonAreaSqM(it.polygonMm) }
        val areaBadge = if (project.rooms.isNotEmpty()) {
            "  ·  " + GeometryEngine.formatArea(totalSqM, project.settings.unitSystem, project.settings.dimensionDecimals)
        } else ""

        // Cell 1: Project Name
        canvas.drawText("PROJECT$areaBadge", left + padX, captionY, captionPaint)
        drawClippedText(canvas, projectTitle, left + padX, valueY, col1End - left - padX * 2f, valuePaint)

        // Cell 2: Author
        val authorText = options.titleBlockAuthor.trim().ifEmpty { "—" }
        canvas.drawText("AUTHOR", col1End + padX, captionY, captionPaint)
        drawClippedText(canvas, authorText, col1End + padX, valueY, col2End - col1End - padX * 2f, valuePaint)

        // Cell 3: Date
        val dateText = options.titleBlockDate.trim().ifEmpty { ExportOptions.defaultExportDateString() }
        canvas.drawText("DATE", col2End + padX, captionY, captionPaint)
        drawClippedText(canvas, dateText, col2End + padX, valueY, col3End - col2End - padX * 2f, monoValuePaint)

        // Cell 4: Scale
        val scaleText = options.titleBlockScaleOverride.trim().ifEmpty { m.autoScaleLabel }
        canvas.drawText("SCALE", col3End + padX, captionY, captionPaint)
        drawClippedText(canvas, scaleText, col3End + padX, valueY, right - col3End - padX * 2f, monoValuePaint)
    }

    private fun drawClippedText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        paint: Paint
    ) {
        if (maxWidth <= 4f) return
        var display = text
        if (paint.measureText(display) > maxWidth) {
            while (display.length > 1 && paint.measureText("$display…") > maxWidth) {
                display = display.dropLast(1)
            }
            display = "$display…"
        }
        canvas.drawText(display, x, y, paint)
    }
}
