package com.example.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.ObjectSnapEngine
import com.example.model.ArchitecturalPalette
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.Project
import com.example.ui.theme.BoardBackgroundEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.graphics.Color as ComposeColor

/**
 * Generates real architectural preview bitmaps from a Project's drawn geometry
 * (rooms, furniture, walls, doors, windows, freehand lines, dimensions, labels)
 * rendered on the plan's actual board background colour, auto-fitted and centred
 * while strictly preserving proportions.
 */
object PlanThumbnailRenderer {

    fun isProjectEmpty(project: Project): Boolean =
        project.walls.isEmpty() &&
            project.rooms.isEmpty() &&
            project.furniture.isEmpty() &&
            project.openings.isEmpty() &&
            project.freehandNotes.isEmpty() &&
            project.labels.isEmpty() &&
            project.dimensions.isEmpty()

    /**
     * Content-addressed visual fingerprint so thumbnails automatically refresh after
     * every local save or remote shared-user sync without redundant re-renders.
     */
    fun computeFingerprint(project: Project): String {
        var h = 17L
        fun mix(v: Long) {
            h = h * 31L + v
        }
        mix(project.settings.boardBackgroundPreset.ordinal.toLong())
        mix(project.settings.resolvedBoardBackgroundArgb())
        mix(project.walls.size.toLong())
        for (w in project.walls) {
            mix(w.startMm.x.toBits())
            mix(w.startMm.y.toBits())
            mix(w.endMm.x.toBits())
            mix(w.endMm.y.toBits())
            mix(w.thicknessMm.toBits())
            mix(w.colorArgb)
        }
        mix(project.rooms.size.toLong())
        for (r in project.rooms) {
            mix(r.colorArgb)
            mix(r.polygonMm.size.toLong())
            for (pt in r.polygonMm) {
                mix(pt.x.toBits())
                mix(pt.y.toBits())
            }
        }
        mix(project.openings.size.toLong())
        for (op in project.openings) {
            mix(op.wallId.hashCode().toLong())
            mix(op.kind.ordinal.toLong())
            mix(op.offsetAlongWallMm.toBits())
            mix(op.widthMm.toBits())
            mix(op.swingSide.toLong())
            mix(if (op.hingeAtStart) 1L else 0L)
            mix(op.colorArgb ?: -1L)
        }
        mix(project.furniture.size.toLong())
        for (f in project.furniture) {
            mix(f.category.ordinal.toLong())
            mix(f.centerMm.x.toBits())
            mix(f.centerMm.y.toBits())
            mix(f.widthMm.toBits())
            mix(f.depthMm.toBits())
            mix(f.rotationDeg.toBits().toLong())
            mix(f.colorArgb)
            mix(f.fillOpacity.toBits().toLong())
        }
        mix(project.freehandNotes.size.toLong())
        for (n in project.freehandNotes) {
            mix(n.colorArgb)
            mix(n.baseWidthMm.toBits())
            mix(n.pointsMm.size.toLong())
            for (pt in n.pointsMm) {
                mix(pt.x.toBits())
                mix(pt.y.toBits())
            }
        }
        mix(project.dimensions.size.toLong())
        for (d in project.dimensions) {
            mix(d.startMm.x.toBits())
            mix(d.startMm.y.toBits())
            mix(d.endMm.x.toBits())
            mix(d.endMm.y.toBits())
            mix(d.colorArgb)
        }
        mix(project.labels.size.toLong())
        for (l in project.labels) {
            mix(l.positionMm.x.toBits())
            mix(l.positionMm.y.toBits())
            mix(l.colorArgb)
        }
        return java.lang.Long.toHexString(h)
    }

    fun renderBitmap(
        project: Project,
        widthPx: Int,
        heightPx: Int
    ): Bitmap {
        val safeW = widthPx.coerceIn(64, 720)
        val safeH = heightPx.coerceIn(64, 720)
        val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawPlanToCanvas(canvas, project, safeW.toFloat(), safeH.toFloat())
        return bitmap
    }

    internal fun drawPlanToCanvas(
        canvas: Canvas,
        project: Project,
        w: Float,
        h: Float
    ) {
        val boardColors = BoardBackgroundEngine.resolveCanvasColors(project.settings)
        val bgArgbLong = project.settings.resolvedBoardBackgroundArgb()
        val bgInt = bgArgbLong.toInt()
        val isDarkBoard = BoardBackgroundEngine.isDarkBackground(bgArgbLong)

        // 1. Project's actual board background
        val bgPaint = Paint().apply {
            style = Paint.Style.FILL
            color = bgInt
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Subtle adaptive grid lines
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = boardColors.gridMinor.toArgb()
            strokeWidth = max(0.75f, min(w, h) * 0.0045f)
        }
        val gridStep = max(14f, min(w, h) / 8f)
        var gx = gridStep
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += gridStep
        }
        var gy = gridStep
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += gridStep
        }

        if (isProjectEmpty(project)) return

        // 3. Tight bounding box across every drawn element (auto-fit & centred, keeping proportions)
        val bounds = computeTightBoundsMm(project) ?: return
        val minX = bounds[0]
        val minY = bounds[1]
        val maxX = bounds[2]
        val maxY = bounds[3]
        val planW = max(100.0, maxX - minX)
        val planH = max(100.0, maxY - minY)

        val padX = w * 0.11f
        val padY = h * 0.11f
        val availW = max(8f, w - padX * 2f)
        val availH = max(8f, h - padY * 2f)
        val scale = min(availW / planW.toFloat(), availH / planH.toFloat())

        val centerXMm = (minX + maxX) * 0.5
        val centerYMm = (minY + maxY) * 0.5
        val cxCanvas = w * 0.5f
        val cyCanvas = h * 0.5f

        fun toX(xMm: Double): Float = cxCanvas + ((xMm - centerXMm) * scale).toFloat()
        fun toY(yMm: Double): Float = cyCanvas + ((yMm - centerYMm) * scale).toFloat()

        // 4. Rooms (floor fills + subtle outlines)
        val roomFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val roomStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = boardColors.roomAreaText.copy(alpha = 0.35f).toArgb()
            strokeWidth = max(0.8f, min(w, h) * 0.005f)
        }
        for (room in project.rooms) {
            if (room.polygonMm.size < 3) continue
            val path = Path()
            room.polygonMm.forEachIndexed { idx, pt ->
                val sx = toX(pt.x)
                val sy = toY(pt.y)
                if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            path.close()
            roomFillPaint.color = room.colorArgb.toInt()
            canvas.drawPath(path, roomFillPaint)
            canvas.drawPath(path, roomStrokePaint)
        }

        // 5. Furniture & fixtures (with exact colour, fill opacity, rotation & simple details)
        val furnFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val furnStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val furnDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        for (item in project.furniture) {
            val fx = toX(item.centerMm.x)
            val fy = toY(item.centerMm.y)
            val fw = max(3f, (item.widthMm * scale).toFloat())
            val fd = max(3f, (item.depthMm * scale).toFloat())

            val baseInt = if (isDarkBoard && item.colorArgb == ArchitecturalPalette.WALL_SLATE) {
                boardColors.defaultWallOnCanvas.toArgb()
            } else {
                item.colorArgb.toInt()
            }
            val r = Color.red(baseInt)
            val g = Color.green(baseInt)
            val b = Color.blue(baseInt)
            val fillAlpha = (item.fillOpacity.coerceIn(0.12f, 1f) * 255f).roundToInt().coerceIn(30, 255)

            canvas.save()
            canvas.translate(fx, fy)
            canvas.rotate(item.rotationDeg)
            val rect = RectF(-fw * 0.5f, -fd * 0.5f, fw * 0.5f, fd * 0.5f)
            val corner = min(fw, fd) * 0.12f

            furnFillPaint.color = Color.argb(fillAlpha, r, g, b)
            canvas.drawRoundRect(rect, corner, corner, furnFillPaint)

            furnStrokePaint.color = baseInt
            furnStrokePaint.strokeWidth = max(1f, min(w, h) * 0.006f)
            canvas.drawRoundRect(rect, corner, corner, furnStrokePaint)

            if (min(fw, fd) >= 9f) {
                furnDetailPaint.color = Color.argb(175, r, g, b)
                furnDetailPaint.strokeWidth = max(0.75f, furnStrokePaint.strokeWidth * 0.72f)
                drawFurnitureThumbnailDetail(canvas, item, fw, fd, furnDetailPaint)
            }
            canvas.restore()
        }

        // 6. Freehand notes
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (note in project.freehandNotes) {
            if (note.pointsMm.size < 2) continue
            val path = Path()
            note.pointsMm.forEachIndexed { idx, pt ->
                val sx = toX(pt.x)
                val sy = toY(pt.y)
                if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            }
            notePaint.color = note.colorArgb.toInt()
            notePaint.strokeWidth = max(1.3f, (note.baseWidthMm * scale).toFloat().coerceAtMost(4f))
            canvas.drawPath(path, notePaint)
        }

        // 7. Walls (with adaptive dark/blueprint default colour)
        val wallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val wallsById = project.walls.associateBy { it.id }
        for (wall in project.walls) {
            val sx = toX(wall.startMm.x)
            val sy = toY(wall.startMm.y)
            val ex = toX(wall.endMm.x)
            val ey = toY(wall.endMm.y)
            wallPaint.color = if (wall.colorArgb == ArchitecturalPalette.WALL_SLATE) {
                boardColors.defaultWallOnCanvas.toArgb()
            } else {
                wall.colorArgb.toInt()
            }
            val minWallPx = if (min(w, h) < 120f) 1.8f else 2.4f
            wallPaint.strokeWidth = max(minWallPx, (wall.thicknessMm * scale).toFloat())
            canvas.drawLine(sx, sy, ex, ey, wallPaint)
        }

        // 8. Doors & Windows (cut into walls + coloured leaf/swing or glazing bars)
        val gapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            color = bgInt
        }
        val openingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        for (op in project.openings) {
            val wall = wallsById[op.wallId] ?: continue
            val geom = ObjectSnapEngine.openingWorldGeometry(op, wall) ?: continue
            val ax = toX(geom.startMm.x)
            val ay = toY(geom.startMm.y)
            val bx = toX(geom.endMm.x)
            val by = toY(geom.endMm.y)
            val wallStrokePx = max(2.2f, (wall.thicknessMm * scale).toFloat())

            // Punch clean opening gap in wall
            gapPaint.strokeWidth = wallStrokePx + 1.4f
            canvas.drawLine(ax, ay, bx, by, gapPaint)

            val defaultColor = when (op.kind) {
                OpeningKind.DOOR -> if (isDarkBoard) boardColors.defaultWallOnCanvas.toArgb() else ArchitecturalPalette.DEFAULT_DOOR_COLOR.toInt()
                OpeningKind.WINDOW -> boardColors.windowAccent.toArgb()
            }
            val opColor = op.colorArgb?.toInt() ?: defaultColor
            openingPaint.color = opColor

            if (op.kind == OpeningKind.WINDOW) {
                openingPaint.strokeWidth = max(1.2f, wallStrokePx * 0.45f)
                canvas.drawLine(ax, ay, bx, by, openingPaint)
            } else {
                val hingeX = if (op.hingeAtStart) ax else bx
                val hingeY = if (op.hingeAtStart) ay else by
                val latchX = if (op.hingeAtStart) bx else ax
                val latchY = if (op.hingeAtStart) by else ay
                val radius = hypotF(latchX - hingeX, latchY - hingeY)
                if (radius >= 2f) {
                    val baseAngle = atan2((latchY - hingeY).toDouble(), (latchX - hingeX).toDouble())
                    val sweepSign = if (op.hingeAtStart) op.swingSide.toDouble() else -op.swingSide.toDouble()
                    val openAngle = baseAngle + sweepSign * (PI / 2.0)
                    val leafEndX = hingeX + (cos(openAngle) * radius).toFloat()
                    val leafEndY = hingeY + (sin(openAngle) * radius).toFloat()

                    openingPaint.strokeWidth = max(1.2f, min(w, h) * 0.008f)
                    canvas.drawLine(hingeX, hingeY, leafEndX, leafEndY, openingPaint)

                    openingPaint.strokeWidth = max(0.8f, min(w, h) * 0.005f)
                    openingPaint.color = Color.argb(
                        170,
                        Color.red(opColor),
                        Color.green(opColor),
                        Color.blue(opColor)
                    )
                    val oval = RectF(hingeX - radius, hingeY - radius, hingeX + radius, hingeY + radius)
                    val startDeg = Math.toDegrees(baseAngle).toFloat()
                    val sweepDeg = (sweepSign * 90.0).toFloat()
                    canvas.drawArc(oval, startDeg, sweepDeg, false, openingPaint)
                }
            }
        }

        // 9. Dimension lines (subtle strokes in their colours)
        val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = max(0.9f, min(w, h) * 0.0045f)
        }
        for (dim in project.dimensions) {
            dimPaint.color = dim.colorArgb.toInt()
            canvas.drawLine(toX(dim.startMm.x), toY(dim.startMm.y), toX(dim.endMm.x), toY(dim.endMm.y), dimPaint)
        }

        // 10. Labels (small crisp colour indicators when labels exist)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val dotR = max(1.6f, min(w, h) * 0.011f)
        for (lbl in project.labels) {
            labelPaint.color = if (isDarkBoard && lbl.colorArgb == ArchitecturalPalette.WALL_SLATE) {
                boardColors.roomLabelText.toArgb()
            } else {
                lbl.colorArgb.toInt()
            }
            canvas.drawCircle(toX(lbl.positionMm.x), toY(lbl.positionMm.y), dotR, labelPaint)
        }
    }

    private fun drawFurnitureThumbnailDetail(
        canvas: Canvas,
        item: FurnitureItem,
        w: Float,
        d: Float,
        paint: Paint
    ) {
        when (item.category) {
            FurnitureCategory.BED -> {
                // Headboard bar + 2 pillows
                canvas.drawLine(-w * 0.45f, -d * 0.36f, w * 0.45f, -d * 0.36f, paint)
                val pw = w * 0.34f
                val ph = d * 0.16f
                canvas.drawRect(-w * 0.40f, -d * 0.31f, -w * 0.40f + pw, -d * 0.31f + ph, paint)
                canvas.drawRect(w * 0.40f - pw, -d * 0.31f, w * 0.40f, -d * 0.31f + ph, paint)
            }
            FurnitureCategory.SOFA -> {
                // Backrest + armrests
                canvas.drawLine(-w * 0.46f, -d * 0.22f, w * 0.46f, -d * 0.22f, paint)
                canvas.drawLine(-w * 0.36f, -d * 0.22f, -w * 0.36f, d * 0.46f, paint)
                canvas.drawLine(w * 0.36f, -d * 0.22f, w * 0.36f, d * 0.46f, paint)
            }
            FurnitureCategory.BATH -> {
                val inset = min(w, d) * 0.15f
                canvas.drawRoundRect(
                    RectF(-w * 0.5f + inset, -d * 0.5f + inset, w * 0.5f - inset, d * 0.5f - inset),
                    inset,
                    inset,
                    paint
                )
            }
            FurnitureCategory.TOILET -> {
                canvas.drawLine(-w * 0.42f, -d * 0.18f, w * 0.42f, -d * 0.18f, paint)
                canvas.drawOval(RectF(-w * 0.32f, -d * 0.10f, w * 0.32f, d * 0.40f), paint)
            }
            FurnitureCategory.SINK -> {
                canvas.drawOval(RectF(-w * 0.34f, -d * 0.30f, w * 0.34f, d * 0.30f), paint)
            }
            FurnitureCategory.WARDROBE -> {
                canvas.drawLine(-w * 0.45f, -d * 0.45f, w * 0.45f, d * 0.45f, paint)
                canvas.drawLine(w * 0.45f, -d * 0.45f, -w * 0.45f, d * 0.45f, paint)
            }
            FurnitureCategory.KITCHEN_UNIT, FurnitureCategory.WALL_CABINET -> {
                canvas.drawLine(-w * 0.46f, 0f, w * 0.46f, 0f, paint)
            }
            FurnitureCategory.DINING_TABLE, FurnitureCategory.CHAIR -> {
                val inset = min(w, d) * 0.18f
                canvas.drawRect(-w * 0.5f + inset, -d * 0.5f + inset, w * 0.5f - inset, d * 0.5f - inset, paint)
            }
        }
    }

    private fun computeTightBoundsMm(project: Project): DoubleArray? {
        var minX = Double.POSITIVE_INFINITY
        var minY = Double.POSITIVE_INFINITY
        var maxX = Double.NEGATIVE_INFINITY
        var maxY = Double.NEGATIVE_INFINITY

        fun expand(x: Double, y: Double) {
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }

        for (w in project.walls) {
            val halfT = w.thicknessMm * 0.5
            expand(w.startMm.x - halfT, w.startMm.y - halfT)
            expand(w.startMm.x + halfT, w.startMm.y + halfT)
            expand(w.endMm.x - halfT, w.endMm.y - halfT)
            expand(w.endMm.x + halfT, w.endMm.y + halfT)
        }
        for (r in project.rooms) {
            for (pt in r.polygonMm) expand(pt.x, pt.y)
        }
        for (f in project.furniture) {
            val aabb = ObjectSnapEngine.furnitureAabbMm(f)
            expand(aabb.minX, aabb.minY)
            expand(aabb.maxX, aabb.maxY)
        }
        for (n in project.freehandNotes) {
            for (pt in n.pointsMm) expand(pt.x, pt.y)
        }
        for (d in project.dimensions) {
            expand(d.startMm.x, d.startMm.y)
            expand(d.endMm.x, d.endMm.y)
        }
        for (l in project.labels) {
            expand(l.positionMm.x, l.positionMm.y)
        }

        if (!minX.isFinite() || !minY.isFinite()) return null
        return doubleArrayOf(minX, minY, maxX, maxY)
    }

    private fun hypotF(dx: Float, dy: Float): Float =
        kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
}

/**
 * Two-tier (RAM LruCache + disk PNG) thumbnail cache keyed by project ID + visual content
 * fingerprint + bucketed dimensions. Ensures smooth scrolling and instant updates after saves
 * or collaborator syncs.
 */
object PlanThumbnailCache {

    private const val DIR_NAME = "plan_thumbnails"

    // Heap-aware in-memory LRU cache (capped at 16 MB or 10% of max JVM heap)
    private val cacheCapacityBytes: Int = minOf(
        16 * 1024 * 1024,
        (Runtime.getRuntime().maxMemory() / 10L).toInt().coerceAtLeast(2 * 1024 * 1024)
    )

    private val memoryCache = object : LruCache<String, Bitmap>(cacheCapacityBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    fun buildCacheKey(projectId: String, fingerprint: String, widthPx: Int, heightPx: Int): String =
        "${sanitizeId(projectId)}_${fingerprint}_${widthPx}x${heightPx}"

    fun getFromMemory(cacheKey: String): Bitmap? =
        memoryCache.get(cacheKey)?.takeUnless { it.isRecycled }

    fun clearMemory() {
        memoryCache.evictAll()
    }

    suspend fun getOrRender(
        context: Context,
        project: Project,
        widthPx: Int,
        heightPx: Int
    ): Bitmap {
        val safeW = bucketSize(widthPx)
        val safeH = bucketSize(heightPx)
        val fingerprint = PlanThumbnailRenderer.computeFingerprint(project)
        val key = buildCacheKey(project.id, fingerprint, safeW, safeH)

        getFromMemory(key)?.let { return it }

        return withContext(Dispatchers.Default) {
            getFromMemory(key)?.let { return@withContext it }

            val diskFile = cacheFile(context, key)
            if (diskFile.exists() && diskFile.length() > 0L) {
                val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                if (decoded != null && !decoded.isRecycled) {
                    memoryCache.put(key, decoded)
                    return@withContext decoded
                }
            }

            val rendered = PlanThumbnailRenderer.renderBitmap(project, safeW, safeH)
            memoryCache.put(key, rendered)

            // Atomically write PNG via temp file and only purge stale fingerprints (keep sibling Grid/List sizes)
            runCatching {
                val dir = cacheDir(context)
                val projectPrefix = "${sanitizeId(project.id)}_"
                val currentFingerprintPrefix = "${sanitizeId(project.id)}_${fingerprint}_"
                val tempFile = File(dir, "${diskFile.name}.${java.util.UUID.randomUUID()}.tmp")
                FileOutputStream(tempFile).use { out ->
                    rendered.compress(Bitmap.CompressFormat.PNG, 100, out)
                    out.flush()
                }
                if (!tempFile.renameTo(diskFile)) {
                    tempFile.copyTo(diskFile, overwrite = true)
                    tempFile.delete()
                }
                dir.listFiles()?.forEach { existing ->
                    if (existing.name.startsWith(projectPrefix) &&
                        !existing.name.startsWith(currentFingerprintPrefix) &&
                        !existing.name.endsWith(".tmp")
                    ) {
                        existing.delete()
                    }
                }
            }
            rendered
        }
    }

    fun invalidateProject(context: Context, projectId: String) {
        val prefix = "${sanitizeId(projectId)}_"
        val snapshot = memoryCache.snapshot()
        snapshot.keys.forEach { key ->
            if (key.startsWith(prefix)) {
                memoryCache.remove(key)
            }
        }
        runCatching {
            val dir = File(context.cacheDir, DIR_NAME)
            dir.listFiles()?.forEach { file ->
                if (file.name.startsWith(prefix)) {
                    file.delete()
                }
            }
        }
    }

    fun clearAll(context: Context? = null) {
        memoryCache.evictAll()
        if (context != null) {
            runCatching {
                File(context.cacheDir, DIR_NAME).listFiles()?.forEach { it.delete() }
            }
        }
    }

    internal fun bucketSize(rawPx: Int): Int {
        // Snap to clean 64px buckets to maximize cache reuse across cards/rows
        val clamped = rawPx.coerceIn(128, 512)
        return ((clamped + 31) / 64) * 64
    }

    private fun cacheDir(context: Context): File =
        File(context.cacheDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun cacheFile(context: Context, cacheKey: String): File =
        File(cacheDir(context), "$cacheKey.png")

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^A-Za-z0-9_-]"), "_")
}

/**
 * Smooth cached real-plan thumbnail composable.
 * - Shows a simple "Empty plan" placeholder on the plan's actual board background when empty.
 * - Synchronously reads memory cache to eliminate flicker during scroll, and renders/loads
 *   off the UI thread when a plan is new, edited, or updated from a collaborator sync.
 */
@Composable
fun PlanThumbnailPreview(
    project: Project,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isEmpty = remember(
        project.walls.size,
        project.rooms.size,
        project.furniture.size,
        project.openings.size,
        project.freehandNotes.size,
        project.labels.size,
        project.dimensions.size
    ) {
        PlanThumbnailRenderer.isProjectEmpty(project)
    }

    val boardColors = remember(
        project.settings.boardBackgroundPreset,
        project.settings.boardBackgroundColorArgb
    ) {
        BoardBackgroundEngine.resolveCanvasColors(project.settings)
    }
    val bgColor = boardColors.canvasBackground

    if (isEmpty) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .background(bgColor)
                .testTag("empty_project_thumbnail_prompt_${project.id}")
        ) {
            if (compact) {
                Icon(
                    imageVector = Icons.Outlined.Architecture,
                    contentDescription = stringResource(R.string.home_empty_plan_placeholder),
                    tint = boardColors.roomAreaText.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp)
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Architecture,
                        contentDescription = null,
                        tint = boardColors.roomAreaText.copy(alpha = 0.72f),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_empty_plan_placeholder),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = boardColors.roomAreaText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }

    val fingerprint = remember(project) { PlanThumbnailRenderer.computeFingerprint(project) }

    BoxWithConstraints(
        modifier = modifier
            .background(bgColor)
            .testTag("plan_thumbnail_preview_${project.id}")
    ) {
        val targetW = with(density) {
            PlanThumbnailCache.bucketSize(maxWidth.toPx().roundToInt().coerceAtLeast(if (compact) 128 else 256))
        }
        val targetH = with(density) {
            PlanThumbnailCache.bucketSize(maxHeight.toPx().roundToInt().coerceAtLeast(if (compact) 128 else 192))
        }
        val cacheKey = remember(project.id, fingerprint, targetW, targetH) {
            PlanThumbnailCache.buildCacheKey(project.id, fingerprint, targetW, targetH)
        }

        var asyncBitmap by remember(project.id, targetW, targetH) {
            mutableStateOf<Bitmap?>(null)
        }
        val memoryHit = remember(cacheKey) { PlanThumbnailCache.getFromMemory(cacheKey) }

        LaunchedEffect(cacheKey) {
            if (memoryHit != null) {
                asyncBitmap = memoryHit
            } else {
                asyncBitmap = PlanThumbnailCache.getOrRender(context, project, targetW, targetH)
            }
        }

        val currentBmp = memoryHit ?: asyncBitmap
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "${project.name} preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ComposeColor(project.settings.resolvedBoardBackgroundArgb()))
            )
        }
    }
}
