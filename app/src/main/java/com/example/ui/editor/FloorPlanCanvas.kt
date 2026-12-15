package com.example.ui.editor

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.geometry.CanvasViewportCuller
import com.example.geometry.FloorPlanRenderCache
import com.example.geometry.GeometryEngine
import com.example.geometry.ObjectSnapEngine
import com.example.geometry.RectMm
import com.example.geometry.SnappedWallPreview
import com.example.model.AlignmentGuideLine
import com.example.model.ArchitecturalPalette
import com.example.model.EditorTool
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.SPenBarrelAction
import com.example.model.SelectionTarget
import com.example.model.SnapPreviewKind
import com.example.model.StrokePointMm
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.ui.editor.CanvasObjectRenderer.drawAlignmentGuides
import com.example.ui.editor.CanvasObjectRenderer.drawFurnitureItems
import com.example.ui.editor.CanvasObjectRenderer.drawMarqueeSelection
import com.example.ui.editor.CanvasObjectRenderer.drawOpenings
import com.example.ui.theme.DraftingCanvasColors
import com.example.ui.theme.LocalDraftingCanvasColors
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val PALM_REJECTION_COOLDOWN_MS = 350L
private const val SPEN_DOUBLE_TAP_WINDOW_MS = 380L
// Android 14+ KeyEvent.KEYCODE_STYLUS_BUTTON_* constants
private const val KEYCODE_STYLUS_PRIMARY = 311
private const val KEYCODE_STYLUS_SECONDARY = 312
private const val KEYCODE_STYLUS_TERTIARY = 313
private const val KEYCODE_STYLUS_TAIL = 314

private val DASH_SELECTION_EFFECT = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
private val DASH_WALL_PREVIEW_EFFECT = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)
private val DASH_HOVER_TETHER_EFFECT = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)

private enum class SelectDragMode {
    NONE,
    WALL_START,
    WALL_END,
    WALL_BODY,
    OPENING_SLIDE,
    FURNITURE_MOVE,
    FURNITURE_RESIZE,
    FURNITURE_ROTATE,
    DIMENSION_START,
    DIMENSION_END,
    LABEL,
    GROUP_MOVE,
    MARQUEE
}

@Composable
fun FloorPlanCanvas(
    project: Project,
    camera: ViewportCamera,
    activeTool: EditorTool,
    selectedTargets: Set<SelectionTarget>,
    isMultiSelectMode: Boolean,
    activeGuides: List<AlignmentGuideLine>,
    sPenOnlyMode: Boolean,
    isStylusPanMode: Boolean,
    sPenBarrelAction: SPenBarrelAction,
    dimensionAnchorMm: PointMm?,
    calibrationPoint1Mm: PointMm?,
    pendingCalibrationPrompt: PendingCalibrationPrompt?,
    wallMorphAnimation: WallMorphAnimation?,
    scaleBarBottomOffsetDp: Float = 112f,
    onCameraChange: (ViewportCamera) -> Unit,
    onCanvasSizeMeasured: (IntSize) -> Unit,
    onStylusActivity: (Boolean) -> Unit,
    onSPenBarrelClick: () -> Unit,
    onSPenDoubleTap: () -> Unit,
    onHoverSnapMagnet: () -> Unit,
    onWallStrokeFinished: (List<StrokePointMm>, Double) -> Unit,
    onFreehandStrokeFinished: (List<StrokePointMm>) -> Unit,
    onDoorTap: (PointMm, Double) -> Unit,
    onWindowTap: (PointMm, Double) -> Unit,
    onRoomTap: (PointMm) -> Unit,
    onDimensionTap: (PointMm, Double) -> Unit,
    onCalibrationTap: (PointMm, Double) -> Unit,
    onLabelTap: (PointMm) -> Unit,
    onEraseAt: (PointMm, Double) -> Unit,
    onEraseGestureEnd: () -> Unit,
    onSelectAt: (PointMm, Double) -> SelectionTarget?,
    onSelectMarquee: (RectMm) -> Unit,
    onBeginDrag: () -> Unit,
    onDragWallEndpoint: (String, Boolean, PointMm, Double) -> Unit,
    onDragDimensionEndpoint: (String, Boolean, PointMm, Double) -> Unit,
    onDragWallBody: (String, PointMm, Double) -> Unit,
    onSlideOpening: (String, PointMm) -> Unit,
    onDragFurnitureTo: (String, PointMm, Double) -> Unit,
    onResizeFurniture: (String, PointMm) -> Unit,
    onRotateFurniture: (String, PointMm) -> Unit,
    onDragLabel: (String, PointMm) -> Unit,
    onDragSelectedGroup: (PointMm) -> Unit,
    onEndDrag: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canvasColors = LocalDraftingCanvasColors.current
    val density = LocalDensity.current
    val densityPx = density.density

    val renderCache = remember(project) { CanvasViewportCuller.buildCache(project) }
    val scratchPath = remember { Path() }
    val scratchRectF = remember { RectF() }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeStroke by remember { mutableStateOf<List<StrokePointMm>>(emptyList()) }
    var activeStrokeTool by remember { mutableStateOf<EditorTool?>(null) }
    var liveWallPreview by remember { mutableStateOf<SnappedWallPreview?>(null) }
    var hoverState by remember { mutableStateOf<HoverCursorState?>(null) }
    var marqueeRectMm by remember { mutableStateOf<RectMm?>(null) }
    var morphProgress by remember { mutableFloatStateOf(1f) }
    var lastStylusEventTimeMs by remember { mutableLongStateOf(0L) }
    var isStylusDownOrHovering by remember { mutableStateOf(false) }

    val latestProject by rememberUpdatedState(project)
    val latestCamera by rememberUpdatedState(camera)
    val latestTool by rememberUpdatedState(activeTool)
    val latestSelected by rememberUpdatedState(selectedTargets)
    val latestMultiSelect by rememberUpdatedState(isMultiSelectMode)
    val latestSPenOnly by rememberUpdatedState(sPenOnlyMode)
    val latestStylusPanMode by rememberUpdatedState(isStylusPanMode)
    val latestBarrelAction by rememberUpdatedState(sPenBarrelAction)
    val latestOnBarrelClick by rememberUpdatedState(onSPenBarrelClick)
    val latestOnDoubleTap by rememberUpdatedState(onSPenDoubleTap)
    val latestOnHoverSnapMagnet by rememberUpdatedState(onHoverSnapMagnet)

    LaunchedEffect(wallMorphAnimation?.wallId) {
        val anim = wallMorphAnimation
        if (anim == null) {
            morphProgress = 1f
        } else {
            morphProgress = 0f
            while (true) {
                val now = SystemClock.uptimeMillis()
                val elapsed = (now - anim.startedAtMs).coerceAtLeast(0L)
                val linear = (elapsed.toFloat() / EditorViewModel.MORPH_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                val inv = 1f - linear
                morphProgress = 1f - (inv * inv * inv)
                if (linear >= 1f) break
                withFrameMillis { }
            }
        }
    }

    val dimensionTextPaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11.5f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val badgeBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    }
    val roomNamePaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val roomAreaPaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
    }
    val furnitureNamePaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val furnitureDimPaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.5f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
    }
    val labelTextPaint = remember(densityPx) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f * densityPx
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    val snapTolerancePx = with(density) { 20.dp.toPx() }
    val hitTolerancePx = with(density) { 18.dp.toPx() }
    val handleHitRadiusPx = with(density) { 26.dp.toPx() }
    val tapSlopPx = with(density) { 10.dp.toPx() }
    val rotateStemPx = with(density) { 28.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColors.canvasBackground)
            .testTag("floor_plan_canvas")
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    val code = keyEvent.nativeKeyEvent.keyCode
                    when (code) {
                        KEYCODE_STYLUS_PRIMARY -> {
                            latestOnBarrelClick()
                            true
                        }
                        KEYCODE_STYLUS_SECONDARY,
                        KEYCODE_STYLUS_TERTIARY,
                        KEYCODE_STYLUS_TAIL -> {
                            latestOnDoubleTap()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
            .onSizeChanged { newSize ->
                canvasSize = newSize
                onCanvasSizeMeasured(newSize)
            }
            .pointerInput(Unit) {
                var isDrawingActive = false
                var drawingPointerId: Long? = null
                var effectiveToolForStroke = EditorTool.WALL
                var selectDragMode = SelectDragMode.NONE
                var dragTargetId: String? = null
                var dragStartScreenPx = Offset.Zero
                var dragStartWorldMm: PointMm? = null
                var lastDragWorldMm: PointMm? = null
                var furnitureGrabOffsetMm = PointMm(0.0, 0.0)
                var dragMovedBeyondSlop = false

                var prevCentroid: Offset? = null
                var prevSpan: Float? = null

                // S Pen Barrel Button & Double-Tap tracking
                var prevBarrelPressed = false
                var prevStylusSecondaryPressed = false
                var barrelUsedForPan = false
                var lastBarrelReleaseMs = 0L
                var stylusPanActive = false
                var stylusPanLastPx: Offset? = null
                var lastMagnetSnapPoint: PointMm? = null

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val w = canvasSize.width.toFloat()
                        val h = canvasSize.height.toFloat()
                        if (w <= 1f || h <= 1f) continue

                        val cam = latestCamera
                        val proj = latestProject
                        val nowMs = SystemClock.uptimeMillis()

                        val anyStylusInEvent = event.changes.any {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }
                        val barrelPressed = anyStylusInEvent && event.buttons.isSecondaryPressed
                        val stylusSecondaryPressed = anyStylusInEvent && event.buttons.isTertiaryPressed

                        // Hardware pen double-tap / secondary stylus button
                        if (stylusSecondaryPressed && !prevStylusSecondaryPressed) {
                            latestOnDoubleTap()
                        }
                        prevStylusSecondaryPressed = stylusSecondaryPressed

                        // S Pen Barrel button rising/falling edge detection (Pan/Draw toggle, Undo, or double-press tool switch)
                        if (barrelPressed && !prevBarrelPressed) {
                            barrelUsedForPan = false
                        } else if (!barrelPressed && prevBarrelPressed) {
                            if (!barrelUsedForPan) {
                                if (nowMs - lastBarrelReleaseMs <= SPEN_DOUBLE_TAP_WINDOW_MS) {
                                    lastBarrelReleaseMs = 0L
                                    latestOnDoubleTap()
                                } else {
                                    lastBarrelReleaseMs = nowMs
                                    latestOnBarrelClick()
                                }
                            }
                            barrelUsedForPan = false
                            stylusPanActive = false
                            stylusPanLastPx = null
                        }
                        prevBarrelPressed = barrelPressed

                        // 1. Stylus / Mouse Hover Tracking with rich Snap Point Preview
                        val hoverChange = event.changes.firstOrNull { ch ->
                            !ch.pressed && (ch.type == PointerType.Stylus || ch.type == PointerType.Eraser || ch.type == PointerType.Mouse)
                        }
                        if (event.type == PointerEventType.Exit) {
                            if (hoverState != null) hoverState = null
                            lastMagnetSnapPoint = null
                            if (isStylusDownOrHovering && !isDrawingActive) {
                                isStylusDownOrHovering = false
                                onStylusActivity(false)
                            }
                        } else if (hoverChange != null && (event.type == PointerEventType.Enter || event.type == PointerEventType.Move)) {
                            if (hoverChange.type == PointerType.Stylus || hoverChange.type == PointerType.Eraser) {
                                lastStylusEventTimeMs = nowMs
                                if (!isStylusDownOrHovering) {
                                    isStylusDownOrHovering = true
                                    onStylusActivity(true)
                                }
                                // Palm rejection while S Pen is hovering: consume simultaneous Touch contacts
                                event.changes.forEach { ch ->
                                    if (ch.type == PointerType.Touch) ch.consume()
                                }
                            }
                            val world = cam.screenToWorld(hoverChange.position, w, h)
                            val snapTolMm = cam.pxToMm(snapTolerancePx)
                            val preview = CanvasViewportCuller.computeHoverSnapPreview(
                                rawWorldMm = world,
                                tool = latestTool,
                                project = proj,
                                snapToleranceMm = snapTolMm
                            )
                            val isMagnet = preview.kind == SnapPreviewKind.ENDPOINT ||
                                preview.kind == SnapPreviewKind.WALL ||
                                preview.kind == SnapPreviewKind.FURNITURE
                            if (isMagnet && lastMagnetSnapPoint != preview.snappedMm) {
                                lastMagnetSnapPoint = preview.snappedMm
                                latestOnHoverSnapMagnet()
                            } else if (!isMagnet) {
                                lastMagnetSnapPoint = null
                            }
                            hoverState = HoverCursorState(
                                worldMm = world,
                                snappedMm = preview.snappedMm,
                                screenPx = hoverChange.position,
                                snapKind = preview.kind,
                                isEndpointMagnet = preview.kind == SnapPreviewKind.ENDPOINT,
                                isEraserHover = hoverChange.type == PointerType.Eraser || latestTool == EditorTool.ERASER
                            )
                            continue
                        }

                        // 2. Pointer Classification & Palm Rejection
                        val stylusChanges = event.changes.filter {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }
                        val mouseChanges = event.changes.filter { it.type == PointerType.Mouse }
                        val touchChanges = event.changes.filter { it.type == PointerType.Touch }

                        if (stylusChanges.any { it.pressed || it.previousPressed }) {
                            lastStylusEventTimeMs = nowMs
                            if (!isStylusDownOrHovering) {
                                isStylusDownOrHovering = true
                                onStylusActivity(true)
                            }
                        }

                        // 2b. S Pen Pan mode (either toggled via barrel button OR while holding barrel button down)
                        val activeStylus = stylusChanges.firstOrNull()
                        val holdBarrelToPan = barrelPressed && latestBarrelAction == SPenBarrelAction.TOGGLE_PAN_DRAW
                        if (activeStylus != null && (latestStylusPanMode || holdBarrelToPan) && !isDrawingActive) {
                            if (activeStylus.pressed) {
                                if (!stylusPanActive) {
                                    stylusPanActive = true
                                    stylusPanLastPx = activeStylus.position
                                } else {
                                    val prevPx = stylusPanLastPx
                                    if (prevPx != null) {
                                        val delta = activeStylus.position - prevPx
                                        if (delta != Offset.Zero) {
                                            if (holdBarrelToPan) barrelUsedForPan = true
                                            onCameraChange(
                                                cam.panAndZoom(
                                                    panDeltaPx = delta,
                                                    zoomFactor = 1f,
                                                    focalScreenPx = activeStylus.position,
                                                    canvasWidthPx = w,
                                                    canvasHeightPx = h
                                                )
                                            )
                                        }
                                    }
                                    stylusPanLastPx = activeStylus.position
                                }
                                activeStylus.consume()
                                continue
                            } else if (stylusPanActive) {
                                stylusPanActive = false
                                stylusPanLastPx = null
                                activeStylus.consume()
                                continue
                            }
                        }

                        val palmRejected = isStylusDownOrHovering ||
                            (isDrawingActive && stylusChanges.isNotEmpty()) ||
                            (nowMs - lastStylusEventTimeMs) < PALM_REJECTION_COOLDOWN_MS

                        val activeTouchCount = touchChanges.count { it.pressed }
                        val allowSingleTouchTap = !latestSPenOnly || latestTool == EditorTool.CALIBRATE
                        val primaryDrawChange = when {
                            stylusChanges.isNotEmpty() -> stylusChanges.first()
                            mouseChanges.isNotEmpty() -> mouseChanges.first()
                            allowSingleTouchTap && !palmRejected && touchChanges.size == 1 &&
                                (activeTouchCount <= 1) && prevSpan == null -> touchChanges.first()
                            else -> null
                        }

                        // 3. Finger Pan & Pinch-Zoom
                        val shouldPanZoomWithTouch = touchChanges.isNotEmpty() && !palmRejected && !isDrawingActive &&
                            ((latestSPenOnly && latestTool != EditorTool.CALIBRATE) || activeTouchCount >= 2 || prevSpan != null)

                        if (shouldPanZoomWithTouch) {
                            val pressedTouches = touchChanges.filter { it.pressed }
                            if (pressedTouches.isNotEmpty()) {
                                val centroid = Offset(
                                    x = pressedTouches.sumOf { it.position.x.toDouble() }.toFloat() / pressedTouches.size,
                                    y = pressedTouches.sumOf { it.position.y.toDouble() }.toFloat() / pressedTouches.size
                                )
                                val span = if (pressedTouches.size >= 2) {
                                    val p0 = pressedTouches[0].position
                                    val p1 = pressedTouches[1].position
                                    hypot(p1.x - p0.x, p1.y - p0.y).coerceAtLeast(10f)
                                } else null

                                val prevC = prevCentroid
                                val prevS = prevSpan
                                if (prevC != null) {
                                    val panDelta = centroid - prevC
                                    val zoomFactor = if (span != null && prevS != null && prevS > 10f) {
                                        (span / prevS).coerceIn(0.75f, 1.35f)
                                    } else 1f
                                    if (panDelta != Offset.Zero || zoomFactor != 1f) {
                                        onCameraChange(
                                            cam.panAndZoom(
                                                panDeltaPx = panDelta,
                                                zoomFactor = zoomFactor,
                                                focalScreenPx = centroid,
                                                canvasWidthPx = w,
                                                canvasHeightPx = h
                                            )
                                        )
                                    }
                                }
                                prevCentroid = centroid
                                prevSpan = span
                                pressedTouches.forEach { it.consume() }
                            } else {
                                prevCentroid = null
                                prevSpan = null
                            }
                            continue
                        } else if (touchChanges.none { it.pressed }) {
                            prevCentroid = null
                            prevSpan = null
                        }

                        if (palmRejected && touchChanges.isNotEmpty()) {
                            touchChanges.forEach { it.consume() }
                        }

                        // 4. Active Tool Pointer Handling
                        val drawCh = primaryDrawChange ?: continue
                        val worldMm = cam.screenToWorld(drawCh.position, w, h)
                        val pressure = drawCh.pressure.takeIf { it > 0f }?.coerceIn(0.1f, 1f) ?: 0.5f
                        val snapTolMm = cam.pxToMm(snapTolerancePx)
                        val hitTolMm = cam.pxToMm(hitTolerancePx)

                        if (drawCh.pressed && !drawCh.previousPressed && !isDrawingActive) {
                            isDrawingActive = true
                            drawingPointerId = drawCh.id.value
                            effectiveToolForStroke = if (drawCh.type == PointerType.Eraser) {
                                EditorTool.ERASER
                            } else {
                                latestTool
                            }
                            dragStartScreenPx = drawCh.position
                            dragStartWorldMm = worldMm
                            dragMovedBeyondSlop = false
                            lastDragWorldMm = worldMm
                            hoverState = null

                            when (effectiveToolForStroke) {
                                EditorTool.WALL, EditorTool.FREEHAND -> {
                                    activeStrokeTool = effectiveToolForStroke
                                    activeStroke = listOf(StrokePointMm(worldMm.x, worldMm.y, pressure))
                                    liveWallPreview = null
                                }
                                EditorTool.ERASER -> onEraseAt(worldMm, hitTolMm)
                                EditorTool.SELECT -> {
                                    selectDragMode = SelectDragMode.NONE
                                    val singleSel = latestSelected.singleOrNull()
                                    // Check interactive handles on single selected Wall, Furniture, or Dimension first
                                    when (singleSel) {
                                        is SelectionTarget.FurnitureTarget -> {
                                            val item = proj.furniture.firstOrNull { it.id == singleSel.furnitureId && !it.isLocked }
                                            if (item != null) {
                                                val resizePx = cam.worldToScreen(ObjectSnapEngine.furnitureResizeHandleMm(item), w, h)
                                                val rotPx = cam.worldToScreen(
                                                    ObjectSnapEngine.furnitureRotateHandleMm(item, cam.pxToMm(rotateStemPx)),
                                                    w,
                                                    h
                                                )
                                                when {
                                                    hypot(drawCh.position.x - resizePx.x, drawCh.position.y - resizePx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = item.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.FURNITURE_RESIZE
                                                    }
                                                    hypot(drawCh.position.x - rotPx.x, drawCh.position.y - rotPx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = item.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.FURNITURE_ROTATE
                                                    }
                                                }
                                            }
                                        }
                                        is SelectionTarget.WallTarget -> {
                                            val selWall = proj.walls.firstOrNull { it.id == singleSel.wallId && !it.isLocked }
                                            if (selWall != null) {
                                                val sPx = cam.worldToScreen(selWall.startMm, w, h)
                                                val ePx = cam.worldToScreen(selWall.endMm, w, h)
                                                when {
                                                    hypot(drawCh.position.x - sPx.x, drawCh.position.y - sPx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = selWall.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.WALL_START
                                                    }
                                                    hypot(drawCh.position.x - ePx.x, drawCh.position.y - ePx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = selWall.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.WALL_END
                                                    }
                                                }
                                            }
                                        }
                                        is SelectionTarget.DimensionTarget -> {
                                            val selDim = proj.dimensions.firstOrNull { it.id == singleSel.dimensionId && !it.isLocked }
                                            if (selDim != null) {
                                                val sPx = cam.worldToScreen(selDim.startMm, w, h)
                                                val ePx = cam.worldToScreen(selDim.endMm, w, h)
                                                when {
                                                    hypot(drawCh.position.x - sPx.x, drawCh.position.y - sPx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = selDim.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.DIMENSION_START
                                                    }
                                                    hypot(drawCh.position.x - ePx.x, drawCh.position.y - ePx.y) <= handleHitRadiusPx -> {
                                                        dragTargetId = selDim.id
                                                        onBeginDrag()
                                                        selectDragMode = SelectDragMode.DIMENSION_END
                                                    }
                                                }
                                            }
                                        }
                                        else -> Unit
                                    }

                                    if (selectDragMode == SelectDragMode.NONE) {
                                        val hit = onSelectAt(worldMm, hitTolMm)
                                        if (hit == null && latestMultiSelect) {
                                            selectDragMode = SelectDragMode.MARQUEE
                                            marqueeRectMm = RectMm(worldMm.x, worldMm.y, worldMm.x, worldMm.y)
                                        } else if (hit != null && latestSelected.size > 1 && hit in latestSelected && !latestMultiSelect) {
                                            selectDragMode = SelectDragMode.GROUP_MOVE
                                            onBeginDrag()
                                        } else if (!latestMultiSelect) {
                                            when (hit) {
                                                is SelectionTarget.OpeningTarget -> {
                                                    selectDragMode = SelectDragMode.OPENING_SLIDE
                                                    dragTargetId = hit.openingId
                                                    onBeginDrag()
                                                }
                                                is SelectionTarget.FurnitureTarget -> {
                                                    val f = proj.furniture.firstOrNull { it.id == hit.furnitureId }
                                                    if (f != null) {
                                                        furnitureGrabOffsetMm = f.centerMm - worldMm
                                                        selectDragMode = SelectDragMode.FURNITURE_MOVE
                                                        dragTargetId = hit.furnitureId
                                                        onBeginDrag()
                                                    }
                                                }
                                                is SelectionTarget.WallTarget -> {
                                                    selectDragMode = SelectDragMode.WALL_BODY
                                                    dragTargetId = hit.wallId
                                                    onBeginDrag()
                                                }
                                                is SelectionTarget.LabelTarget -> {
                                                    selectDragMode = SelectDragMode.LABEL
                                                    dragTargetId = hit.labelId
                                                    onBeginDrag()
                                                }
                                                else -> {
                                                    selectDragMode = SelectDragMode.NONE
                                                    dragTargetId = null
                                                }
                                            }
                                        }
                                    }
                                }
                                EditorTool.DOOR, EditorTool.WINDOW, EditorTool.ROOM,
                                EditorTool.DIMENSION, EditorTool.LABEL, EditorTool.CALIBRATE -> Unit
                            }
                            drawCh.consume()
                        } else if (isDrawingActive && drawCh.id.value == drawingPointerId && drawCh.pressed) {
                            if (hypot(drawCh.position.x - dragStartScreenPx.x, drawCh.position.y - dragStartScreenPx.y) > tapSlopPx) {
                                dragMovedBeyondSlop = true
                            }
                            when (effectiveToolForStroke) {
                                EditorTool.WALL -> {
                                    val last = activeStroke.lastOrNull()
                                    if (last == null || hypot(worldMm.x - last.x, worldMm.y - last.y) >= cam.pxToMm(3f)) {
                                        val nextList = activeStroke + StrokePointMm(worldMm.x, worldMm.y, pressure)
                                        activeStroke = nextList
                                        liveWallPreview = GeometryEngine.computeSnappedWall(
                                            rawPoints = nextList,
                                            existingWalls = proj.walls,
                                            settings = proj.settings,
                                            endpointSnapToleranceMm = snapTolMm
                                        )
                                    }
                                }
                                EditorTool.FREEHAND -> {
                                    val last = activeStroke.lastOrNull()
                                    if (last == null || hypot(worldMm.x - last.x, worldMm.y - last.y) >= cam.pxToMm(2.5f)) {
                                        activeStroke = activeStroke + StrokePointMm(worldMm.x, worldMm.y, pressure)
                                    }
                                }
                                EditorTool.ERASER -> onEraseAt(worldMm, hitTolMm)
                                EditorTool.SELECT -> {
                                    val prevWorld = lastDragWorldMm
                                    val marqueeStart = dragStartWorldMm
                                    if (selectDragMode == SelectDragMode.MARQUEE && marqueeStart != null) {
                                        marqueeRectMm = RectMm(
                                            min(marqueeStart.x, worldMm.x),
                                            min(marqueeStart.y, worldMm.y),
                                            max(marqueeStart.x, worldMm.x),
                                            max(marqueeStart.y, worldMm.y)
                                        )
                                    } else if (prevWorld != null && dragMovedBeyondSlop) {
                                        val targetId = dragTargetId
                                        when (selectDragMode) {
                                            SelectDragMode.WALL_START -> if (targetId != null) onDragWallEndpoint(targetId, true, worldMm, snapTolMm)
                                            SelectDragMode.WALL_END -> if (targetId != null) onDragWallEndpoint(targetId, false, worldMm, snapTolMm)
                                            SelectDragMode.DIMENSION_START -> if (targetId != null) onDragDimensionEndpoint(targetId, true, worldMm, snapTolMm)
                                            SelectDragMode.DIMENSION_END -> if (targetId != null) onDragDimensionEndpoint(targetId, false, worldMm, snapTolMm)
                                            SelectDragMode.WALL_BODY -> if (targetId != null) onDragWallBody(targetId, worldMm - prevWorld, snapTolMm)
                                            SelectDragMode.OPENING_SLIDE -> if (targetId != null) onSlideOpening(targetId, worldMm)
                                            SelectDragMode.FURNITURE_MOVE -> if (targetId != null) onDragFurnitureTo(targetId, worldMm + furnitureGrabOffsetMm, snapTolMm)
                                            SelectDragMode.FURNITURE_RESIZE -> if (targetId != null) onResizeFurniture(targetId, worldMm)
                                            SelectDragMode.FURNITURE_ROTATE -> if (targetId != null) onRotateFurniture(targetId, worldMm)
                                            SelectDragMode.LABEL -> if (targetId != null) onDragLabel(targetId, worldMm)
                                            SelectDragMode.GROUP_MOVE -> onDragSelectedGroup(worldMm - prevWorld)
                                            SelectDragMode.MARQUEE, SelectDragMode.NONE -> Unit
                                        }
                                    }
                                    lastDragWorldMm = worldMm
                                }
                                EditorTool.DOOR, EditorTool.WINDOW, EditorTool.ROOM,
                                EditorTool.DIMENSION, EditorTool.LABEL, EditorTool.CALIBRATE -> Unit
                            }
                            drawCh.consume()
                        } else if (isDrawingActive && drawCh.id.value == drawingPointerId && !drawCh.pressed) {
                            when (effectiveToolForStroke) {
                                EditorTool.WALL -> {
                                    val strokeToCommit = activeStroke
                                    activeStroke = emptyList()
                                    activeStrokeTool = null
                                    liveWallPreview = null
                                    onWallStrokeFinished(strokeToCommit, snapTolMm)
                                }
                                EditorTool.FREEHAND -> {
                                    val strokeToCommit = activeStroke
                                    activeStroke = emptyList()
                                    activeStrokeTool = null
                                    onFreehandStrokeFinished(strokeToCommit)
                                }
                                EditorTool.DOOR -> if (!dragMovedBeyondSlop) onDoorTap(worldMm, hitTolMm)
                                EditorTool.WINDOW -> if (!dragMovedBeyondSlop) onWindowTap(worldMm, hitTolMm)
                                EditorTool.ROOM -> if (!dragMovedBeyondSlop) onRoomTap(worldMm)
                                EditorTool.DIMENSION -> if (!dragMovedBeyondSlop) onDimensionTap(worldMm, snapTolMm)
                                EditorTool.CALIBRATE -> if (!dragMovedBeyondSlop) onCalibrationTap(worldMm, snapTolMm)
                                EditorTool.LABEL -> if (!dragMovedBeyondSlop) onLabelTap(worldMm)
                                EditorTool.ERASER -> onEraseGestureEnd()
                                EditorTool.SELECT -> {
                                    if (selectDragMode == SelectDragMode.MARQUEE) {
                                        marqueeRectMm?.let { rect ->
                                            if (rect.width > 10.0 || rect.height > 10.0) {
                                                onSelectMarquee(rect)
                                            }
                                        }
                                        marqueeRectMm = null
                                    } else {
                                        onEndDrag()
                                    }
                                    selectDragMode = SelectDragMode.NONE
                                    dragTargetId = null
                                }
                            }
                            isDrawingActive = false
                            drawingPointerId = null
                            if (drawCh.type == PointerType.Stylus || drawCh.type == PointerType.Eraser) {
                                lastStylusEventTimeMs = SystemClock.uptimeMillis()
                                isStylusDownOrHovering = false
                                onStylusActivity(false)
                            }
                            drawCh.consume()
                        }
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        // Compute visible world bounds once per frame for O(visible) viewport culling (60fps at 500+ objects)
        val visibleWorldRect = CanvasViewportCuller.visibleWorldRect(
            camera = camera,
            canvasWidthPx = w,
            canvasHeightPx = h,
            marginPx = 72f * densityPx
        )
        val highDensityLod = renderCache.totalObjectCount > 80 &&
            CanvasViewportCuller.countVisibleObjects(renderCache, visibleWorldRect) > 70

        // 1. Configurable Drafting Grid
        if (project.settings.showGrid) {
            drawConfigurableGrid(camera, project.settings, canvasColors)
        }

        // 2. Rooms (viewport-culled, precomputed center & area, reused Path)
        drawRooms(
            project = project,
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            scratchPath = scratchPath,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors,
            roomNamePaint = roomNamePaint,
            roomAreaPaint = roomAreaPaint,
            densityPx = densityPx
        )

        // 3. Furniture & Fixtures (viewport-culled architectural blocks)
        drawFurnitureItems(
            project = project,
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            highDensityLod = highDensityLod,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors,
            namePaint = furnitureNamePaint,
            dimPaint = furnitureDimPaint,
            densityPx = densityPx
        )

        // 4. Freehand Notes (viewport-culled)
        drawFreehandNotes(
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors
        )

        // 5. Walls (viewport-culled + LOD label skipping)
        val morphWallId = if (wallMorphAnimation != null && morphProgress < 1f) wallMorphAnimation.wallId else null
        drawWalls(
            project = project,
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            highDensityLod = highDensityLod,
            camera = camera,
            selectedTargets = selectedTargets,
            morphingWallId = morphWallId,
            canvasColors = canvasColors,
            dimensionTextPaint = dimensionTextPaint,
            badgeBgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )

        // 6. Doors & Windows hosted on walls (viewport-culled)
        drawOpenings(
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors,
            densityPx = densityPx
        )

        // 7. 150ms Wall Straighten Morph Animation
        if (wallMorphAnimation != null && morphProgress < 1f) {
            drawWallMorph(wallMorphAnimation, morphProgress, camera, canvasColors, scratchPath)
        }

        // 8. Alignment Snapping Guide Lines
        drawAlignmentGuides(activeGuides, camera, densityPx)

        // 9. Dimension Measurement Lines (viewport-culled)
        drawDimensions(
            project = project,
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors,
            dimensionTextPaint = dimensionTextPaint,
            badgeBgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )

        // 10. In-progress Dimension & Calibration Previews
        dimensionAnchorMm?.let { anchor ->
            drawTwoPointPreview(anchor, hoverState?.snappedMm, camera, project.settings, canvasColors.snapPreview, dimensionTextPaint, badgeBgPaint, scratchRectF, densityPx)
        }
        val calP1 = pendingCalibrationPrompt?.point1Mm ?: calibrationPoint1Mm
        val calP2 = pendingCalibrationPrompt?.point2Mm ?: hoverState?.snappedMm
        if (calP1 != null) {
            drawTwoPointPreview(calP1, calP2, camera, project.settings, canvasColors.rawStroke, dimensionTextPaint, badgeBgPaint, scratchRectF, densityPx)
        }

        // 11. Text Labels (viewport-culled)
        drawLabels(
            cache = renderCache,
            visibleWorldRect = visibleWorldRect,
            camera = camera,
            selectedTargets = selectedTargets,
            canvasColors = canvasColors,
            labelTextPaint = labelTextPaint,
            badgeBgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )

        // 12. Active Drawing Stroke & Live Length Badge
        if (activeStroke.isNotEmpty()) {
            drawActiveStroke(activeStroke, activeStrokeTool ?: activeTool, liveWallPreview, camera, project.settings, canvasColors, dimensionTextPaint, badgeBgPaint, scratchRectF, densityPx)
        }

        // 13. Marquee Multi-Select Rectangle
        drawMarqueeSelection(marqueeRectMm, camera, canvasColors.selectionAccent, densityPx)

        // 14. S Pen / Mouse Hover Cursor & Snap Point Preview
        hoverState?.let { hover ->
            drawHoverCursor(
                hover = hover,
                tool = activeTool,
                isStylusPanMode = isStylusPanMode,
                camera = camera,
                canvasColors = canvasColors,
                dimensionTextPaint = dimensionTextPaint,
                badgeBgPaint = badgeBgPaint,
                scratchRectF = scratchRectF,
                densityPx = densityPx
            )
        }

        // 15. Dynamic Scale Bar
        drawDynamicScaleBar(
            camera = camera,
            settings = project.settings,
            canvasColors = canvasColors,
            dimensionTextPaint = dimensionTextPaint,
            bottomOffsetDp = scaleBarBottomOffsetDp,
            densityPx = densityPx
        )
    }
}

private fun DrawScope.drawConfigurableGrid(camera: ViewportCamera, settings: ProjectSettings, colors: DraftingCanvasColors) {
    val w = size.width
    val h = size.height
    val baseGridMm = settings.gridSizeMm.coerceAtLeast(10.0)
    val majorN = settings.majorGridEveryN.coerceIn(2, 20)

    var stepMm = baseGridMm
    while (camera.mmToPx(stepMm) < 10f) {
        stepMm *= majorN
    }

    val topLeftMm = camera.screenToWorld(Offset(0f, 0f), w, h)
    val bottomRightMm = camera.screenToWorld(Offset(w, h), w, h)

    val startIdxX = floor(topLeftMm.x / stepMm).toLong()
    val endIdxX = floor(bottomRightMm.x / stepMm).toLong() + 1L
    if (endIdxX - startIdxX <= 280L) {
        for (idx in startIdxX..endIdxX) {
            val sx = camera.worldToScreen(PointMm(idx * stepMm, 0.0), w, h).x
            val isOrigin = idx == 0L
            val isMajor = (idx % majorN == 0L)
            drawLine(
                color = when {
                    isOrigin -> colors.originAxis
                    isMajor -> colors.gridMajor
                    else -> colors.gridMinor
                },
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = if (isOrigin) 1.8f else if (isMajor) 1.35f else 0.75f
            )
        }
    }

    val startIdxY = floor(topLeftMm.y / stepMm).toLong()
    val endIdxY = floor(bottomRightMm.y / stepMm).toLong() + 1L
    if (endIdxY - startIdxY <= 280L) {
        for (idx in startIdxY..endIdxY) {
            val sy = camera.worldToScreen(PointMm(0.0, idx * stepMm), w, h).y
            val isOrigin = idx == 0L
            val isMajor = (idx % majorN == 0L)
            drawLine(
                color = when {
                    isOrigin -> colors.originAxis
                    isMajor -> colors.gridMajor
                    else -> colors.gridMinor
                },
                start = Offset(0f, sy),
                end = Offset(w, sy),
                strokeWidth = if (isOrigin) 1.8f else if (isMajor) 1.35f else 0.75f
            )
        }
    }
}

private fun DrawScope.drawRooms(
    project: Project,
    cache: FloorPlanRenderCache,
    visibleWorldRect: RectMm,
    scratchPath: Path,
    camera: ViewportCamera,
    selectedTargets: Set<SelectionTarget>,
    canvasColors: DraftingCanvasColors,
    roomNamePaint: Paint,
    roomAreaPaint: Paint,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    for (entry in cache.rooms) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val room = entry.room
        scratchPath.reset()
        room.polygonMm.forEachIndexed { idx, pt ->
            val scr = camera.worldToScreen(pt, w, h)
            if (idx == 0) scratchPath.moveTo(scr.x, scr.y) else scratchPath.lineTo(scr.x, scr.y)
        }
        scratchPath.close()

        val isSelected = SelectionTarget.RoomTarget(room.id) in selectedTargets
        drawPath(path = scratchPath, color = Color(room.colorArgb))

        if (isSelected) {
            drawPath(
                path = scratchPath,
                color = canvasColors.selectionAccent,
                style = Stroke(width = 2.5f * densityPx, pathEffect = DASH_SELECTION_EFFECT)
            )
        }

        val centerPx = camera.worldToScreen(entry.visualCenterMm, w, h)
        roomNamePaint.color = canvasColors.roomLabelText.toArgb()
        roomAreaPaint.color = canvasColors.roomAreaText.toArgb()

        drawContext.canvas.nativeCanvas.drawText(room.name, centerPx.x, centerPx.y - (2f * densityPx), roomNamePaint)
        if (project.settings.showRoomAreas) {
            drawContext.canvas.nativeCanvas.drawText(
                GeometryEngine.formatArea(entry.areaSqM, project.settings.unitSystem, project.settings.dimensionDecimals),
                centerPx.x,
                centerPx.y + (15f * densityPx),
                roomAreaPaint
            )
        }
    }
}

private fun DrawScope.drawFreehandNotes(
    cache: FloorPlanRenderCache,
    visibleWorldRect: RectMm,
    camera: ViewportCamera,
    selectedTargets: Set<SelectionTarget>,
    canvasColors: DraftingCanvasColors
) {
    val w = size.width
    val h = size.height
    for (entry in cache.notes) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val note = entry.note
        val pts = note.pointsMm
        if (pts.size < 2) continue
        val isSelected = SelectionTarget.NoteTarget(note.id) in selectedTargets
        val color = if (isSelected) canvasColors.selectionAccent else Color(note.colorArgb)
        val basePx = max(2f, camera.mmToPx(note.baseWidthMm))

        for (i in 1 until pts.size) {
            val a = camera.worldToScreen(pts[i - 1].toPointMm(), w, h)
            val b = camera.worldToScreen(pts[i].toPointMm(), w, h)
            val avgPressure = ((pts[i - 1].pressure + pts[i].pressure) * 0.5f).coerceIn(0.2f, 1f)
            val strokeWidth = (basePx * (0.45f + avgPressure * 1.1f)).coerceIn(1.8f, 18f)
            drawLine(color = color, start = a, end = b, strokeWidth = strokeWidth, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawWalls(
    project: Project,
    cache: FloorPlanRenderCache,
    visibleWorldRect: RectMm,
    highDensityLod: Boolean,
    camera: ViewportCamera,
    selectedTargets: Set<SelectionTarget>,
    morphingWallId: String?,
    canvasColors: DraftingCanvasColors,
    dimensionTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    val singleWallId = (selectedTargets.singleOrNull() as? SelectionTarget.WallTarget)?.wallId
    val minLabelLenPx = if (highDensityLod) 84f * densityPx else 42f * densityPx

    for (entry in cache.walls) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val wall = entry.wall
        if (wall.id == morphingWallId) continue
        val s = camera.worldToScreen(wall.startMm, w, h)
        val e = camera.worldToScreen(wall.endMm, w, h)
        val isSelected = SelectionTarget.WallTarget(wall.id) in selectedTargets
        val strokePx = max(3.5f * densityPx, camera.mmToPx(wall.thicknessMm))
        val wallColor = if (wall.colorArgb == ArchitecturalPalette.WALL_SLATE) {
            canvasColors.defaultWallOnCanvas
        } else {
            Color(wall.colorArgb)
        }

        if (isSelected) {
            drawLine(
                color = canvasColors.selectionAccent.copy(alpha = 0.28f),
                start = s,
                end = e,
                strokeWidth = strokePx + 10f * densityPx,
                cap = StrokeCap.Round
            )
        }

        drawLine(
            color = if (isSelected) canvasColors.selectionAccent else wallColor,
            start = s,
            end = e,
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        val screenLen = hypot(e.x - s.x, e.y - s.y)
        if (project.settings.showDimensionLabels && (isSelected || screenLen > minLabelLenPx)) {
            val midX = (s.x + e.x) * 0.5f
            val midY = (s.y + e.y) * 0.5f
            val dx = e.x - s.x
            val dy = e.y - s.y
            val len = max(1f, screenLen)
            var nx = -dy / len
            var ny = dx / len
            if (ny > 0f) {
                nx = -nx
                ny = -ny
            }
            val offsetDist = strokePx * 0.5f + 16f * densityPx
            val formatted = GeometryEngine.formatLength(
                wall.lengthMm,
                project.settings.unitSystem,
                project.settings.dimensionDecimals
            )
            val labelText = buildString {
                if (wall.isLocked) append("🔒 ")
                if (wall.name.isNotBlank()) append(wall.name).append(" · ")
                append(formatted)
            }
            drawDimensionPill(
                text = labelText,
                centerX = midX + nx * offsetDist,
                centerY = midY + ny * offsetDist,
                bgColor = if (isSelected) canvasColors.selectionAccent else canvasColors.dimensionBadgeBg,
                textColor = canvasColors.dimensionBadgeText,
                textPaint = dimensionTextPaint,
                bgPaint = badgeBgPaint,
                scratchRectF = scratchRectF,
                densityPx = densityPx
            )
        }

        if (wall.id == singleWallId && !wall.isLocked) {
            val handleRadius = 8.5f * densityPx
            drawCircle(canvasColors.endpointHandleFill, radius = handleRadius, center = s)
            drawCircle(canvasColors.selectionAccent, radius = handleRadius, center = s, style = Stroke(width = 2.5f * densityPx))
            drawCircle(canvasColors.endpointHandleFill, radius = handleRadius, center = e)
            drawCircle(canvasColors.selectionAccent, radius = handleRadius, center = e, style = Stroke(width = 2.5f * densityPx))
        }
    }
}

private fun DrawScope.drawDimensions(
    project: Project,
    cache: FloorPlanRenderCache,
    visibleWorldRect: RectMm,
    camera: ViewportCamera,
    selectedTargets: Set<SelectionTarget>,
    canvasColors: DraftingCanvasColors,
    dimensionTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    val singleDimId = (selectedTargets.singleOrNull() as? SelectionTarget.DimensionTarget)?.dimensionId

    for (entry in cache.dimensions) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val dim = entry.dimension
        val s = camera.worldToScreen(dim.startMm, w, h)
        val e = camera.worldToScreen(dim.endMm, w, h)
        val isSelected = SelectionTarget.DimensionTarget(dim.id) in selectedTargets
        val lineColor = if (isSelected) canvasColors.selectionAccent else Color(dim.colorArgb)
        val dx = e.x - s.x
        val dy = e.y - s.y
        val screenLen = max(1f, hypot(dx, dy))
        val nx = -dy / screenLen
        val ny = dx / screenLen
        val tickHalf = 8f * densityPx

        if (isSelected) {
            drawLine(canvasColors.selectionAccent.copy(alpha = 0.25f), s, e, 9f * densityPx, cap = StrokeCap.Round)
        }
        drawLine(lineColor, s, e, 2f * densityPx, cap = StrokeCap.Round)

        drawLine(lineColor, Offset(s.x - nx * tickHalf, s.y - ny * tickHalf), Offset(s.x + nx * tickHalf, s.y + ny * tickHalf), 2f * densityPx, cap = StrokeCap.Round)
        drawCircle(color = lineColor, radius = 3.5f * densityPx, center = s)
        drawLine(lineColor, Offset(e.x - nx * tickHalf, e.y - ny * tickHalf), Offset(e.x + nx * tickHalf, e.y + ny * tickHalf), 2f * densityPx, cap = StrokeCap.Round)
        drawCircle(color = lineColor, radius = 3.5f * densityPx, center = e)

        if (project.settings.showDimensionLabels) {
            drawDimensionPill(
                text = GeometryEngine.formatLength(dim.lengthMm, project.settings.unitSystem, project.settings.dimensionDecimals),
                centerX = (s.x + e.x) * 0.5f,
                centerY = (s.y + e.y) * 0.5f,
                bgColor = lineColor,
                textColor = Color.White,
                textPaint = dimensionTextPaint,
                bgPaint = badgeBgPaint,
                scratchRectF = scratchRectF,
                densityPx = densityPx
            )
        }

        if (dim.id == singleDimId && !dim.isLocked) {
            val handleRadius = 8f * densityPx
            drawCircle(canvasColors.endpointHandleFill, radius = handleRadius, center = s)
            drawCircle(canvasColors.selectionAccent, radius = handleRadius, center = s, style = Stroke(width = 2.5f * densityPx))
            drawCircle(canvasColors.endpointHandleFill, radius = handleRadius, center = e)
            drawCircle(canvasColors.selectionAccent, radius = handleRadius, center = e, style = Stroke(width = 2.5f * densityPx))
        }
    }
}

private fun DrawScope.drawTwoPointPreview(
    point1Mm: PointMm,
    point2Mm: PointMm?,
    camera: ViewportCamera,
    settings: ProjectSettings,
    accentColor: Color,
    dimensionTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    val p1 = camera.worldToScreen(point1Mm, w, h)
    drawCircle(accentColor.copy(alpha = 0.22f), radius = 14f * densityPx, center = p1)
    drawCircle(accentColor, radius = 5.5f * densityPx, center = p1)

    if (point2Mm != null && point1Mm.distanceTo(point2Mm) > 1.0) {
        val p2 = camera.worldToScreen(point2Mm, w, h)
        drawLine(accentColor, p1, p2, 2.2f * densityPx, pathEffect = DASH_SELECTION_EFFECT)
        drawCircle(accentColor.copy(alpha = 0.22f), radius = 14f * densityPx, center = p2)
        drawCircle(accentColor, radius = 5.5f * densityPx, center = p2)
        drawDimensionPill(
            text = GeometryEngine.formatLength(point1Mm.distanceTo(point2Mm), settings.unitSystem, settings.dimensionDecimals),
            centerX = (p1.x + p2.x) * 0.5f,
            centerY = (p1.y + p2.y) * 0.5f - 18f * densityPx,
            bgColor = accentColor,
            textColor = Color.White,
            textPaint = dimensionTextPaint,
            bgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )
    }
}

private fun DrawScope.drawWallMorph(
    anim: WallMorphAnimation,
    t: Float,
    camera: ViewportCamera,
    canvasColors: DraftingCanvasColors,
    scratchPath: Path
) {
    val w = size.width
    val h = size.height
    val count = min(anim.resampledRawMm.size, anim.resampledTargetMm.size)
    if (count < 2) return
    scratchPath.reset()
    for (i in 0 until count) {
        val raw = anim.resampledRawMm[i]
        val tgt = anim.resampledTargetMm[i]
        val scr = camera.worldToScreen(
            PointMm(GeometryEngine.lerp(raw.x, tgt.x, t), GeometryEngine.lerp(raw.y, tgt.y, t)),
            w,
            h
        )
        if (i == 0) scratchPath.moveTo(scr.x, scr.y) else scratchPath.lineTo(scr.x, scr.y)
    }
    val strokePx = 4f + (max(6f, camera.mmToPx(anim.thicknessMm)) - 4f) * t
    drawPath(
        path = scratchPath,
        color = androidx.compose.ui.graphics.lerp(canvasColors.rawStroke, canvasColors.snapPreview, t),
        style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.drawLabels(
    cache: FloorPlanRenderCache,
    visibleWorldRect: RectMm,
    camera: ViewportCamera,
    selectedTargets: Set<SelectionTarget>,
    canvasColors: DraftingCanvasColors,
    labelTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    for (entry in cache.labels) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val label = entry.label
        val pos = camera.worldToScreen(label.positionMm, w, h)
        val isSelected = SelectionTarget.LabelTarget(label.id) in selectedTargets
        val textColor = if (label.colorArgb == ArchitecturalPalette.WALL_SLATE) canvasColors.defaultWallOnCanvas else Color(label.colorArgb)
        val textWidth = labelTextPaint.measureText(label.text)
        val padH = 10f * densityPx
        val padV = 6f * densityPx
        scratchRectF.set(
            pos.x - textWidth * 0.5f - padH,
            pos.y - 10f * densityPx - padV,
            pos.x + textWidth * 0.5f + padH,
            pos.y + 4f * densityPx + padV
        )

        badgeBgPaint.color = if (isSelected) canvasColors.selectionAccent.copy(alpha = 0.2f).toArgb() else canvasColors.canvasBackground.copy(alpha = 0.85f).toArgb()
        drawContext.canvas.nativeCanvas.drawRoundRect(scratchRectF, 8f * densityPx, 8f * densityPx, badgeBgPaint)
        if (isSelected) {
            drawRoundRect(
                color = canvasColors.selectionAccent,
                topLeft = Offset(scratchRectF.left, scratchRectF.top),
                size = androidx.compose.ui.geometry.Size(scratchRectF.width(), scratchRectF.height()),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f * densityPx),
                style = Stroke(width = 2f * densityPx)
            )
        }
        labelTextPaint.color = textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText(label.text, pos.x, pos.y + 1f * densityPx, labelTextPaint)
    }
}

private fun DrawScope.drawActiveStroke(
    stroke: List<StrokePointMm>,
    tool: EditorTool,
    liveWallPreview: SnappedWallPreview?,
    camera: ViewportCamera,
    settings: ProjectSettings,
    canvasColors: DraftingCanvasColors,
    dimensionTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height

    if (tool == EditorTool.WALL && liveWallPreview != null) {
        val s = camera.worldToScreen(liveWallPreview.startMm, w, h)
        val e = camera.worldToScreen(liveWallPreview.endMm, w, h)
        drawLine(
            color = canvasColors.snapPreview.copy(alpha = 0.4f),
            start = s,
            end = e,
            strokeWidth = max(4f * densityPx, camera.mmToPx(settings.defaultWallThicknessMm)),
            cap = StrokeCap.Round,
            pathEffect = DASH_WALL_PREVIEW_EFFECT
        )
        drawCircle(canvasColors.snapPreview, radius = 5f * densityPx, center = s)
        drawCircle(canvasColors.snapPreview, radius = 5f * densityPx, center = e)
    }

    val rawColor = if (tool == EditorTool.WALL) canvasColors.rawStroke else Color(ArchitecturalPalette.NOTE_TERRACOTTA)
    for (i in 1 until stroke.size) {
        val a = camera.worldToScreen(stroke[i - 1].toPointMm(), w, h)
        val b = camera.worldToScreen(stroke[i].toPointMm(), w, h)
        val p = ((stroke[i - 1].pressure + stroke[i].pressure) * 0.5f).coerceIn(0.2f, 1f)
        drawLine(color = rawColor, start = a, end = b, strokeWidth = (2.2f + p * 4.5f) * densityPx, cap = StrokeCap.Round)
    }

    if (tool == EditorTool.WALL && stroke.size >= 2) {
        val sPt = liveWallPreview?.startMm ?: stroke.first().toPointMm()
        val ePt = liveWallPreview?.endMm ?: stroke.last().toPointMm()
        val liveLenMm = liveWallPreview?.lengthMm ?: sPt.distanceTo(ePt)
        val sPx = camera.worldToScreen(sPt, w, h)
        val ePx = camera.worldToScreen(ePt, w, h)
        val formattedLen = GeometryEngine.formatLength(liveLenMm, settings.unitSystem, settings.dimensionDecimals)
        val badgeText = if (liveWallPreview != null) "$formattedLen · ${liveWallPreview.snappedAngleDeg}°" else "$formattedLen (< 5 cm)"
        drawDimensionPill(
            text = badgeText,
            centerX = ((sPx.x + ePx.x) * 0.5f).coerceIn(70f * densityPx, w - 70f * densityPx),
            centerY = (min(sPx.y, ePx.y) - 28f * densityPx).coerceIn(64f * densityPx, h - 120f * densityPx),
            bgColor = if (liveWallPreview != null) canvasColors.snapPreview else canvasColors.rawStroke,
            textColor = Color.White,
            textPaint = dimensionTextPaint,
            bgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )
    }
}

private fun DrawScope.drawHoverCursor(
    hover: HoverCursorState,
    tool: EditorTool,
    isStylusPanMode: Boolean,
    camera: ViewportCamera,
    canvasColors: DraftingCanvasColors,
    dimensionTextPaint: Paint,
    badgeBgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    val pos = hover.screenPx
    val snappedPx = camera.worldToScreen(hover.snappedMm, w, h)

    if (isStylusPanMode) {
        val arm = 11f * densityPx
        val panColor = canvasColors.snapPreview
        drawCircle(panColor.copy(alpha = 0.14f), radius = 16f * densityPx, center = pos)
        drawCircle(panColor, radius = 16f * densityPx, center = pos, style = Stroke(width = 1.6f * densityPx))
        drawLine(panColor, Offset(pos.x - arm, pos.y), Offset(pos.x + arm, pos.y), 1.6f * densityPx)
        drawLine(panColor, Offset(pos.x, pos.y - arm), Offset(pos.x, pos.y + arm), 1.6f * densityPx)
        drawDimensionPill(
            text = "Pan",
            centerX = pos.x,
            centerY = (pos.y - 24f * densityPx).coerceAtLeast(24f * densityPx),
            bgColor = panColor,
            textColor = Color.White,
            textPaint = dimensionTextPaint,
            bgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )
        return
    }

    if (hover.isEraserHover || tool == EditorTool.ERASER) {
        drawCircle(Color(0xFFEF4444).copy(alpha = 0.16f), radius = 16f * densityPx, center = pos)
        drawCircle(Color(0xFFEF4444), radius = 16f * densityPx, center = pos, style = Stroke(width = 1.6f * densityPx))
        return
    }

    val arm = 10f * densityPx
    val cursorColor = if (tool == EditorTool.CALIBRATE) canvasColors.rawStroke else canvasColors.hoverCursor
    drawLine(cursorColor.copy(alpha = 0.65f), Offset(pos.x - arm, pos.y), Offset(pos.x + arm, pos.y), 1.3f * densityPx)
    drawLine(cursorColor.copy(alpha = 0.65f), Offset(pos.x, pos.y - arm), Offset(pos.x, pos.y + arm), 1.3f * densityPx)

    val supportsSnap = tool in setOf(
        EditorTool.WALL,
        EditorTool.SELECT,
        EditorTool.DIMENSION,
        EditorTool.CALIBRATE,
        EditorTool.DOOR,
        EditorTool.WINDOW
    )
    if (!supportsSnap || hover.snapKind == SnapPreviewKind.NONE) return

    val snapAccent = when (hover.snapKind) {
        SnapPreviewKind.ENDPOINT -> canvasColors.rawStroke
        SnapPreviewKind.WALL -> Color(0xFF06B6D4)
        SnapPreviewKind.FURNITURE -> Color(0xFFEC4899)
        SnapPreviewKind.GRID -> cursorColor
        SnapPreviewKind.NONE -> cursorColor
    }

    // Magnetic tether line from pen hover position to snapped point
    val tetherDist = hypot(snappedPx.x - pos.x, snappedPx.y - pos.y)
    if (tetherDist > 3f * densityPx && tetherDist < 90f * densityPx) {
        drawLine(
            color = snapAccent.copy(alpha = 0.72f),
            start = pos,
            end = snappedPx,
            strokeWidth = 1.3f * densityPx,
            pathEffect = DASH_HOVER_TETHER_EFFECT
        )
    }

    // Distinct architectural snap glyph
    when (hover.snapKind) {
        SnapPreviewKind.ENDPOINT -> {
            val r = 8f * densityPx
            drawCircle(snapAccent.copy(alpha = 0.22f), radius = r * 1.45f, center = snappedPx)
            drawLine(snapAccent, Offset(snappedPx.x, snappedPx.y - r), Offset(snappedPx.x + r, snappedPx.y), 2.2f * densityPx)
            drawLine(snapAccent, Offset(snappedPx.x + r, snappedPx.y), Offset(snappedPx.x, snappedPx.y + r), 2.2f * densityPx)
            drawLine(snapAccent, Offset(snappedPx.x, snappedPx.y + r), Offset(snappedPx.x - r, snappedPx.y), 2.2f * densityPx)
            drawLine(snapAccent, Offset(snappedPx.x - r, snappedPx.y), Offset(snappedPx.x, snappedPx.y - r), 2.2f * densityPx)
        }
        SnapPreviewKind.WALL -> {
            val r = 7.5f * densityPx
            drawCircle(snapAccent.copy(alpha = 0.2f), radius = r * 1.4f, center = snappedPx)
            drawCircle(snapAccent, radius = r, center = snappedPx, style = Stroke(width = 2.2f * densityPx))
            drawCircle(snapAccent, radius = 2.5f * densityPx, center = snappedPx)
        }
        SnapPreviewKind.FURNITURE -> {
            val half = 6.5f * densityPx
            drawRect(
                color = snapAccent,
                topLeft = Offset(snappedPx.x - half, snappedPx.y - half),
                size = androidx.compose.ui.geometry.Size(half * 2f, half * 2f),
                style = Stroke(width = 2f * densityPx)
            )
        }
        SnapPreviewKind.GRID -> {
            drawCircle(snapAccent.copy(alpha = 0.16f), radius = 7f * densityPx, center = snappedPx)
            drawCircle(snapAccent, radius = 4f * densityPx, center = snappedPx, style = Stroke(width = 1.8f * densityPx))
        }
        SnapPreviewKind.NONE -> Unit
    }

    // Crisp snap-type badge for magnetic snaps (Corner / Wall / Align)
    if (hover.snapKind != SnapPreviewKind.GRID && hover.snapKind.badge.isNotEmpty()) {
        drawDimensionPill(
            text = hover.snapKind.badge,
            centerX = snappedPx.x.coerceIn(48f * densityPx, w - 48f * densityPx),
            centerY = (snappedPx.y - 20f * densityPx).coerceIn(28f * densityPx, h - 28f * densityPx),
            bgColor = snapAccent,
            textColor = Color.White,
            textPaint = dimensionTextPaint,
            bgPaint = badgeBgPaint,
            scratchRectF = scratchRectF,
            densityPx = densityPx
        )
    }
}

private fun DrawScope.drawDynamicScaleBar(
    camera: ViewportCamera,
    settings: ProjectSettings,
    canvasColors: DraftingCanvasColors,
    dimensionTextPaint: Paint,
    bottomOffsetDp: Float,
    densityPx: Float
) {
    val candidatesMm = if (settings.unitSystem == UnitSystem.FT_IN) {
        listOf(6.0, 12.0, 24.0, 60.0, 120.0, 240.0).map { it * GeometryEngine.MM_PER_INCH }
    } else {
        listOf(100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0)
    }
    val chosenMm = candidatesMm.firstOrNull { camera.mmToPx(it) in (55f * densityPx)..(140f * densityPx) }
        ?: candidatesMm.minBy { abs(camera.mmToPx(it) - 90f * densityPx) }
    val barPx = camera.mmToPx(chosenMm)
    val startX = 20f * densityPx
    val y = (size.height - bottomOffsetDp * densityPx).coerceIn(72f * densityPx, size.height - 24f * densityPx)
    val tickH = 5f * densityPx

    drawLine(canvasColors.scaleBarColor, Offset(startX, y), Offset(startX + barPx, y), 2f * densityPx)
    drawLine(canvasColors.scaleBarColor, Offset(startX, y - tickH), Offset(startX, y + tickH), 2f * densityPx)
    drawLine(canvasColors.scaleBarColor, Offset(startX + barPx, y - tickH), Offset(startX + barPx, y + tickH), 2f * densityPx)

    dimensionTextPaint.color = canvasColors.scaleBarColor.toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        GeometryEngine.formatLength(chosenMm, settings.unitSystem, settings.dimensionDecimals),
        startX + barPx * 0.5f,
        y - 8f * densityPx,
        dimensionTextPaint
    )
}

private fun DrawScope.drawDimensionPill(
    text: String,
    centerX: Float,
    centerY: Float,
    bgColor: Color,
    textColor: Color,
    textPaint: Paint,
    bgPaint: Paint,
    scratchRectF: RectF,
    densityPx: Float
) {
    val tw = textPaint.measureText(text)
    val padH = 7f * densityPx
    val padV = 4f * densityPx
    scratchRectF.set(
        centerX - tw * 0.5f - padH,
        centerY - 9f * densityPx - padV,
        centerX + tw * 0.5f + padH,
        centerY + 3f * densityPx + padV
    )
    bgPaint.color = bgColor.toArgb()
    drawContext.canvas.nativeCanvas.drawRoundRect(scratchRectF, 6f * densityPx, 6f * densityPx, bgPaint)
    textPaint.color = textColor.toArgb()
    drawContext.canvas.nativeCanvas.drawText(text, centerX, centerY + 1f * densityPx, textPaint)
}
