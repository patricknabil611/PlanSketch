package com.example.ui.editor

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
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
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.ui.editor.CanvasObjectRenderer.drawAlignmentGuides
import com.example.ui.editor.CanvasObjectRenderer.drawFurnitureItems
import com.example.ui.editor.CanvasObjectRenderer.drawMarqueeSelection
import com.example.ui.editor.CanvasObjectRenderer.drawOpenings
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.DraftingCanvasColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal const val DOUBLE_TAP_TIMEOUT_MS = 300L

private data class PendingCanvasTap(
    val screenPx: Offset,
    val target: SelectionTarget,
    val singleTapAction: () -> Unit
)

private val DASH_SELECTION_EFFECT = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
private val DASH_WALL_PREVIEW_EFFECT = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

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
    DIMENSION_BODY,
    LABEL,
    NOTE_BODY,
    ROOM_MOVE,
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
    isReadOnly: Boolean,
    activeGuides: List<AlignmentGuideLine>,
    dimensionAnchorMm: PointMm?,
    calibrationPoint1Mm: PointMm?,
    pendingCalibrationPrompt: PendingCalibrationPrompt?,
    wallMorphAnimation: WallMorphAnimation?,
    scaleBarBottomOffsetDp: Float = 112f,
    onCameraChange: (ViewportCamera) -> Unit,
    onCanvasSizeMeasured: (IntSize) -> Unit,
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
    onCycleSelectionAt: (PointMm, Double) -> SelectionTarget?,
    onSelectMarquee: (RectMm) -> Unit,
    onBeginDrag: () -> Unit,
    onDragWallEndpoint: (String, Boolean, PointMm, Double) -> Unit,
    onDragDimensionEndpoint: (String, Boolean, PointMm, Double) -> Unit,
    onDragDimensionBody: (String, PointMm) -> Unit,
    onDragWallBody: (String, PointMm, Double) -> Unit,
    onSlideOpening: (String, PointMm, Double) -> Unit,
    onDragFurnitureTo: (String, PointMm, Double) -> Unit,
    onResizeFurniture: (String, PointMm) -> Unit,
    onRotateFurniture: (String, PointMm) -> Unit,
    onDragLabel: (String, PointMm) -> Unit,
    onDragFreehandNote: (String, PointMm) -> Unit,
    onDragRoom: (String, PointMm) -> Unit,
    onDragSelectedGroup: (PointMm) -> Unit,
    onEndDrag: () -> Unit,
    onCancelDrag: () -> Unit,
    onDoubleTapObject: (SelectionTarget, Offset) -> Unit,
    isOptionsPanelOpen: Boolean = false,
    activeDrawColorArgb: Long? = null,
    onDragDifferentElement: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val canvasColors = remember(
        project.settings.boardBackgroundPreset,
        project.settings.boardBackgroundColorArgb
    ) {
        BoardBackgroundEngine.resolveCanvasColors(project.settings)
    }
    val density = LocalDensity.current
    val densityPx = density.density
    val canvasScope = rememberCoroutineScope()

    val renderCache = remember(project) { CanvasViewportCuller.buildCache(project) }
    val scratchPath = remember { Path() }
    val scratchRectF = remember { RectF() }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeStroke by remember { mutableStateOf<List<StrokePointMm>>(emptyList()) }
    var activeStrokeTool by remember { mutableStateOf<EditorTool?>(null) }
    var liveWallPreview by remember { mutableStateOf<SnappedWallPreview?>(null) }
    var marqueeRectMm by remember { mutableStateOf<RectMm?>(null) }
    var morphProgress by remember { mutableFloatStateOf(1f) }

    val latestProject by rememberUpdatedState(project)
    val latestCamera by rememberUpdatedState(camera)
    val latestTool by rememberUpdatedState(activeTool)
    val latestSelected by rememberUpdatedState(selectedTargets)
    val latestMultiSelect by rememberUpdatedState(isMultiSelectMode)
    val latestReadOnly by rememberUpdatedState(isReadOnly)
    val latestShowOptionsPanel by rememberUpdatedState(isOptionsPanelOpen)
    val latestOnDragDifferentElement by rememberUpdatedState(onDragDifferentElement)

    val latestOnCameraChange by rememberUpdatedState(onCameraChange)
    val latestOnWallStrokeFinished by rememberUpdatedState(onWallStrokeFinished)
    val latestOnFreehandStrokeFinished by rememberUpdatedState(onFreehandStrokeFinished)
    val latestOnDoorTap by rememberUpdatedState(onDoorTap)
    val latestOnWindowTap by rememberUpdatedState(onWindowTap)
    val latestOnRoomTap by rememberUpdatedState(onRoomTap)
    val latestOnDimensionTap by rememberUpdatedState(onDimensionTap)
    val latestOnCalibrationTap by rememberUpdatedState(onCalibrationTap)
    val latestOnLabelTap by rememberUpdatedState(onLabelTap)
    val latestOnEraseAt by rememberUpdatedState(onEraseAt)
    val latestOnEraseGestureEnd by rememberUpdatedState(onEraseGestureEnd)
    val latestOnSelectAt by rememberUpdatedState(onSelectAt)
    val latestOnCycleSelectionAt by rememberUpdatedState(onCycleSelectionAt)
    val latestOnSelectMarquee by rememberUpdatedState(onSelectMarquee)
    val latestOnBeginDrag by rememberUpdatedState(onBeginDrag)
    val latestOnDragWallEndpoint by rememberUpdatedState(onDragWallEndpoint)
    val latestOnDragDimensionEndpoint by rememberUpdatedState(onDragDimensionEndpoint)
    val latestOnDragDimensionBody by rememberUpdatedState(onDragDimensionBody)
    val latestOnDragWallBody by rememberUpdatedState(onDragWallBody)
    val latestOnSlideOpening by rememberUpdatedState(onSlideOpening)
    val latestOnDragFurnitureTo by rememberUpdatedState(onDragFurnitureTo)
    val latestOnResizeFurniture by rememberUpdatedState(onResizeFurniture)
    val latestOnRotateFurniture by rememberUpdatedState(onRotateFurniture)
    val latestOnDragLabel by rememberUpdatedState(onDragLabel)
    val latestOnDragFreehandNote by rememberUpdatedState(onDragFreehandNote)
    val latestOnDragRoom by rememberUpdatedState(onDragRoom)
    val latestOnDragSelectedGroup by rememberUpdatedState(onDragSelectedGroup)
    val latestOnEndDrag by rememberUpdatedState(onEndDrag)
    val latestOnCancelDrag by rememberUpdatedState(onCancelDrag)
    val latestOnDoubleTapObject by rememberUpdatedState(onDoubleTapObject)

    LaunchedEffect(wallMorphAnimation?.wallId) {
        val anim = wallMorphAnimation
        if (anim == null) {
            morphProgress = 1f
        } else {
            morphProgress = 0f
            var startFrameMs = -1L
            while (true) {
                val linear = withFrameMillis { frameMs ->
                    if (startFrameMs < 0L) startFrameMs = frameMs
                    ((frameMs - startFrameMs).coerceAtLeast(0L).toFloat() /
                        EditorViewModel.MORPH_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                }
                val inv = 1f - linear
                morphProgress = 1f - (inv * inv * inv)
                if (linear >= 1f) break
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
    val hitTolerancePx = with(density) { 24.dp.toPx() }
    val handleHitRadiusPx = with(density) { 26.dp.toPx() }
    val dragSlopPx = with(density) { 8.dp.toPx() }
    val doubleTapSlopPx = with(density) { 40.dp.toPx() }
    val rotateStemPx = with(density) { 28.dp.toPx() }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColors.canvasBackground)
            .testTag("floor_plan_canvas")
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
                var labelGrabOffsetMm = PointMm(0.0, 0.0)
                var dragMovedBeyondSlop = false
                var canCycleOnTapUp = false
                var pendingClearSelectionOnTapUp = false
                var startedDragOnDifferentElement = false

                // Double-tap recognition state (identical for finger & pen; no long-press handler)
                var pendingSingleTap: PendingCanvasTap? = null
                var pendingSingleTapJob: Job? = null
                var isDoubleTapSecondPress = false
                var doubleTapTarget: SelectionTarget? = null
                var tapDownCandidate: SelectionTarget? = null
                var pendingDragTargetOnMove: SelectionTarget? = null
                var pendingDragSelectWorldMm: PointMm? = null
                var pendingDragSelectHitTolMm = 0.0

                var isTwoFingerGesture = false
                var prevCentroid: Offset? = null
                var prevSpan: Float? = null
                var activePanCamera: ViewportCamera? = null

                fun cancelPendingSingleTap() {
                    pendingSingleTapJob?.cancel()
                    pendingSingleTapJob = null
                    pendingSingleTap = null
                }

                fun flushPendingSingleTapImmediately() {
                    val pending = pendingSingleTap ?: return
                    cancelPendingSingleTap()
                    pending.singleTapAction()
                }

                fun scheduleDeferredSingleTap(
                    screenPx: Offset,
                    target: SelectionTarget,
                    singleTapAction: () -> Unit
                ) {
                    cancelPendingSingleTap()
                    val pending = PendingCanvasTap(
                        screenPx = screenPx,
                        target = target,
                        singleTapAction = singleTapAction
                    )
                    pendingSingleTap = pending
                    pendingSingleTapJob = canvasScope.launch {
                        delay(DOUBLE_TAP_TIMEOUT_MS)
                        if (pendingSingleTap === pending) {
                            pendingSingleTap = null
                            pendingSingleTapJob = null
                            pending.singleTapAction()
                        }
                    }
                }

                fun prepareDragForTarget(
                    target: SelectionTarget,
                    proj: Project,
                    worldMm: PointMm
                ) {
                    when (target) {
                        is SelectionTarget.OpeningTarget -> {
                            selectDragMode = SelectDragMode.OPENING_SLIDE
                            dragTargetId = target.openingId
                            latestOnBeginDrag()
                        }
                        is SelectionTarget.FurnitureTarget -> {
                            val f = proj.furniture.firstOrNull { it.id == target.furnitureId }
                            if (f != null) {
                                furnitureGrabOffsetMm = f.centerMm - worldMm
                                selectDragMode = SelectDragMode.FURNITURE_MOVE
                                dragTargetId = target.furnitureId
                                latestOnBeginDrag()
                            }
                        }
                        is SelectionTarget.WallTarget -> {
                            selectDragMode = SelectDragMode.WALL_BODY
                            dragTargetId = target.wallId
                            latestOnBeginDrag()
                        }
                        is SelectionTarget.LabelTarget -> {
                            val lbl = proj.labels.firstOrNull { it.id == target.labelId }
                            if (lbl != null) {
                                labelGrabOffsetMm = lbl.positionMm - worldMm
                                selectDragMode = SelectDragMode.LABEL
                                dragTargetId = target.labelId
                                latestOnBeginDrag()
                            }
                        }
                        is SelectionTarget.DimensionTarget -> {
                            selectDragMode = SelectDragMode.DIMENSION_BODY
                            dragTargetId = target.dimensionId
                            latestOnBeginDrag()
                        }
                        is SelectionTarget.NoteTarget -> {
                            selectDragMode = SelectDragMode.NOTE_BODY
                            dragTargetId = target.noteId
                            latestOnBeginDrag()
                        }
                        is SelectionTarget.RoomTarget -> {
                            selectDragMode = SelectDragMode.ROOM_MOVE
                            dragTargetId = target.roomId
                            latestOnBeginDrag()
                        }
                    }
                }

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val w = canvasSize.width.toFloat()
                        val h = canvasSize.height.toFloat()
                        if (w <= 1f || h <= 1f) continue

                        val cam = latestCamera
                        val proj = latestProject
                        // All pointer types (finger, S Pen, mouse) are treated identically
                        val pressedChanges = event.changes.filter { it.pressed }

                        // 1. Two-finger pan & pinch-zoom in EVERY tool.
                        // Adding a second finger cancels any stroke, drag, or pending tap cleanly.
                        if (pressedChanges.size >= 2) {
                            cancelPendingSingleTap()
                            isDoubleTapSecondPress = false
                            doubleTapTarget = null
                            tapDownCandidate = null
                            pendingDragTargetOnMove = null
                            startedDragOnDifferentElement = false
                            pendingClearSelectionOnTapUp = false

                            if (isDrawingActive) {
                                activeStroke = emptyList()
                                activeStrokeTool = null
                                liveWallPreview = null
                                marqueeRectMm = null
                                if (selectDragMode != SelectDragMode.NONE) {
                                    latestOnCancelDrag()
                                }
                                isDrawingActive = false
                                drawingPointerId = null
                                selectDragMode = SelectDragMode.NONE
                                dragTargetId = null
                                canCycleOnTapUp = false
                            }

                            isTwoFingerGesture = true
                            val centroid = Offset(
                                x = pressedChanges.sumOf { it.position.x.toDouble() }.toFloat() / pressedChanges.size,
                                y = pressedChanges.sumOf { it.position.y.toDouble() }.toFloat() / pressedChanges.size
                            )
                            val p0 = pressedChanges[0].position
                            val p1 = pressedChanges[1].position
                            val span = hypot(p1.x - p0.x, p1.y - p0.y).coerceAtLeast(10f)

                            val prevC = prevCentroid
                            val prevS = prevSpan
                            if (prevC != null) {
                                val panDelta = centroid - prevC
                                val zoomFactor = if (prevS != null && prevS > 10f) {
                                    (span / prevS).coerceIn(0.75f, 1.35f)
                                } else 1f
                                if (panDelta != Offset.Zero || zoomFactor != 1f) {
                                    val baseCam = activePanCamera ?: cam
                                    val nextCam = baseCam.panAndZoom(
                                        panDeltaPx = panDelta,
                                        zoomFactor = zoomFactor,
                                        focalScreenPx = centroid,
                                        canvasWidthPx = w,
                                        canvasHeightPx = h
                                    )
                                    activePanCamera = nextCam
                                    latestOnCameraChange(nextCam)
                                }
                            }
                            prevCentroid = centroid
                            prevSpan = span
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        // Finish two-finger gesture cleanly until all pointers lift so lifting 1 of 2 fingers never draws
                        if (isTwoFingerGesture) {
                            prevCentroid = null
                            prevSpan = null
                            activePanCamera = null
                            if (pressedChanges.isEmpty()) {
                                isTwoFingerGesture = false
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }

                        // 2. Unified single-pointer handling (Finger == S Pen == Mouse)
                        val drawCh = pressedChanges.firstOrNull()
                            ?: event.changes.firstOrNull { it.id.value == drawingPointerId }
                            ?: continue

                        val worldMm = cam.screenToWorld(drawCh.position, w, h)
                        val pressure = drawCh.pressure.takeIf { it > 0f }?.coerceIn(0.1f, 1f) ?: 0.5f
                        val snapTolMm = cam.pxToMm(snapTolerancePx)
                        val hitTolMm = cam.pxToMm(hitTolerancePx)

                        if (drawCh.pressed && !drawCh.previousPressed && !isDrawingActive) {
                            isDrawingActive = true
                            drawingPointerId = drawCh.id.value
                            // While the compact options panel is open, the canvas stays usable for selecting & dragging elements.
                            effectiveToolForStroke = if (latestShowOptionsPanel) EditorTool.SELECT else latestTool
                            dragStartScreenPx = drawCh.position
                            dragStartWorldMm = worldMm
                            lastDragWorldMm = worldMm
                            dragMovedBeyondSlop = false
                            canCycleOnTapUp = false
                            pendingClearSelectionOnTapUp = false
                            startedDragOnDifferentElement = false
                            selectDragMode = SelectDragMode.NONE
                            dragTargetId = null
                            pendingDragTargetOnMove = null
                            pendingDragSelectWorldMm = null
                            pendingDragSelectHitTolMm = hitTolMm

                            val selectedAtDown = latestSelected
                            val hitsAtDown = if (!latestReadOnly) {
                                ObjectSnapEngine.hitTestAllOrdered(proj, worldMm, hitTolMm)
                            } else emptyList()

                            val candidateAtDown = if (!latestReadOnly) {
                                if (effectiveToolForStroke == EditorTool.SELECT &&
                                    !latestMultiSelect &&
                                    selectedAtDown.size == 1 &&
                                    selectedAtDown.first() in hitsAtDown
                                ) {
                                    selectedAtDown.first()
                                } else {
                                    hitsAtDown.firstOrNull()
                                }
                            } else null

                            // Check whether this pointer-down is the 2nd tap of a double tap on the same element.
                            val prevPending = pendingSingleTap
                            if (prevPending != null &&
                                hypot(drawCh.position.x - prevPending.screenPx.x, drawCh.position.y - prevPending.screenPx.y) <= doubleTapSlopPx
                            ) {
                                // Cancel the 1st tap's deferred single-tap action so double tap NEVER runs it.
                                cancelPendingSingleTap()
                                isDoubleTapSecondPress = true
                                doubleTapTarget = prevPending.target
                                tapDownCandidate = prevPending.target
                            } else {
                                // Distant tap: flush any earlier pending single tap immediately so rapid multi-point tools stay responsive.
                                if (prevPending != null) {
                                    flushPendingSingleTapImmediately()
                                }
                                isDoubleTapSecondPress = false
                                doubleTapTarget = null
                                tapDownCandidate = candidateAtDown
                            }

                            if (!isDoubleTapSecondPress) {
                                when (effectiveToolForStroke) {
                                    // Defer visual stroke creation and erasure until movement beyond 8dp
                                    // so tapping or double-tapping never draws a line, leaves a dot, or erases.
                                    EditorTool.WALL, EditorTool.FREEHAND, EditorTool.ERASER -> Unit
                                    EditorTool.SELECT -> {
                                        val singleSel = selectedAtDown.singleOrNull()
                                        if (!latestReadOnly) {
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
                                                                latestOnBeginDrag()
                                                                selectDragMode = SelectDragMode.FURNITURE_RESIZE
                                                            }
                                                            hypot(drawCh.position.x - rotPx.x, drawCh.position.y - rotPx.y) <= handleHitRadiusPx -> {
                                                                dragTargetId = item.id
                                                                latestOnBeginDrag()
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
                                                                latestOnBeginDrag()
                                                                selectDragMode = SelectDragMode.WALL_START
                                                            }
                                                            hypot(drawCh.position.x - ePx.x, drawCh.position.y - ePx.y) <= handleHitRadiusPx -> {
                                                                dragTargetId = selWall.id
                                                                latestOnBeginDrag()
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
                                                                latestOnBeginDrag()
                                                                selectDragMode = SelectDragMode.DIMENSION_START
                                                            }
                                                            hypot(drawCh.position.x - ePx.x, drawCh.position.y - ePx.y) <= handleHitRadiusPx -> {
                                                                dragTargetId = selDim.id
                                                                latestOnBeginDrag()
                                                                selectDragMode = SelectDragMode.DIMENSION_END
                                                            }
                                                        }
                                                    }
                                                }
                                                else -> Unit
                                            }
                                            // If the pointer landed on a handle but the user taps without moving,
                                            // still allow cycling to the next overlapping object at this spot.
                                            if (selectDragMode != SelectDragMode.NONE &&
                                                !latestMultiSelect &&
                                                singleSel != null &&
                                                singleSel in hitsAtDown &&
                                                hitsAtDown.size > 1
                                            ) {
                                                canCycleOnTapUp = true
                                            }
                                        }

                                        if (selectDragMode == SelectDragMode.NONE) {
                                            if (latestReadOnly) {
                                                latestOnSelectAt(worldMm, hitTolMm)
                                            } else {
                                                if (hitsAtDown.isEmpty()) {
                                                    if (latestMultiSelect) {
                                                        selectDragMode = SelectDragMode.MARQUEE
                                                        marqueeRectMm = RectMm(worldMm.x, worldMm.y, worldMm.x, worldMm.y)
                                                    } else {
                                                        // Defer clearing selection / closing options panel to clean tap-up
                                                        // so starting a 2-finger pan/zoom on empty space never closes the panel.
                                                        pendingClearSelectionOnTapUp = true
                                                    }
                                                } else if (!latestMultiSelect && selectedAtDown.size == 1 && selectedAtDown.first() in hitsAtDown) {
                                                    // Keep current selected object immediately draggable; cycle on single tap-up
                                                    val current = selectedAtDown.first()
                                                    canCycleOnTapUp = hitsAtDown.size > 1
                                                    prepareDragForTarget(current, proj, worldMm)
                                                } else if (!latestMultiSelect && selectedAtDown.size > 1 && hitsAtDown.any { it in selectedAtDown }) {
                                                    selectDragMode = SelectDragMode.GROUP_MOVE
                                                    latestOnBeginDrag()
                                                } else if (!latestMultiSelect) {
                                                    // Defer selection until either drag (>8dp) or confirmed single-tap so
                                                    // double-tapping an element never runs the single-tap action first.
                                                    val topHit = hitsAtDown.first()
                                                    pendingDragTargetOnMove = topHit
                                                    pendingDragSelectWorldMm = worldMm
                                                    pendingDragSelectHitTolMm = hitTolMm
                                                    if (latestShowOptionsPanel && topHit !in selectedAtDown) {
                                                        startedDragOnDifferentElement = true
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    EditorTool.DOOR, EditorTool.WINDOW, EditorTool.ROOM,
                                    EditorTool.DIMENSION, EditorTool.LABEL, EditorTool.CALIBRATE -> Unit
                                }
                            }
                            drawCh.consume()
                        } else if (isDrawingActive && drawCh.id.value == drawingPointerId && drawCh.pressed) {
                            if (!dragMovedBeyondSlop &&
                                hypot(drawCh.position.x - dragStartScreenPx.x, drawCh.position.y - dragStartScreenPx.y) > dragSlopPx
                            ) {
                                dragMovedBeyondSlop = true
                                val startPt = dragStartWorldMm ?: worldMm

                                // Dragging beyond 8dp on the 2nd press turns it into a normal drag/stroke, not a double tap.
                                if (isDoubleTapSecondPress) {
                                    isDoubleTapSecondPress = false
                                    val fallbackTarget = doubleTapTarget
                                    doubleTapTarget = null
                                    if (effectiveToolForStroke == EditorTool.SELECT && fallbackTarget != null && !latestReadOnly) {
                                        pendingDragTargetOnMove = fallbackTarget
                                        pendingDragSelectWorldMm = startPt
                                        pendingDragSelectHitTolMm = hitTolMm
                                        if (latestShowOptionsPanel && fallbackTarget !in latestSelected) {
                                            startedDragOnDifferentElement = true
                                        }
                                    }
                                }

                                if (effectiveToolForStroke == EditorTool.SELECT && pendingDragTargetOnMove != null) {
                                    val targetToDrag = pendingDragTargetOnMove!!
                                    pendingDragTargetOnMove = null
                                    val selPt = pendingDragSelectWorldMm ?: startPt
                                    val selTol = if (pendingDragSelectHitTolMm > 0.0) pendingDragSelectHitTolMm else hitTolMm
                                    latestOnSelectAt(selPt, selTol)
                                    if (startedDragOnDifferentElement) {
                                        startedDragOnDifferentElement = false
                                        latestOnDragDifferentElement()
                                    }
                                    prepareDragForTarget(targetToDrag, latestProject, selPt)
                                } else if (startedDragOnDifferentElement) {
                                    startedDragOnDifferentElement = false
                                    latestOnDragDifferentElement()
                                }

                                when (effectiveToolForStroke) {
                                    EditorTool.WALL, EditorTool.FREEHAND -> {
                                        activeStrokeTool = effectiveToolForStroke
                                        activeStroke = listOf(
                                            StrokePointMm(startPt.x, startPt.y, pressure),
                                            StrokePointMm(worldMm.x, worldMm.y, pressure)
                                        )
                                        if (effectiveToolForStroke == EditorTool.WALL) {
                                            liveWallPreview = GeometryEngine.computeSnappedWall(
                                                rawPoints = activeStroke,
                                                existingWalls = proj.walls,
                                                settings = proj.settings,
                                                endpointSnapToleranceMm = snapTolMm
                                            )
                                        }
                                    }
                                    EditorTool.ERASER -> latestOnEraseAt(worldMm, hitTolMm)
                                    else -> Unit
                                }
                            }

                            when (effectiveToolForStroke) {
                                EditorTool.WALL -> {
                                    if (dragMovedBeyondSlop) {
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
                                }
                                EditorTool.FREEHAND -> {
                                    if (dragMovedBeyondSlop) {
                                        val last = activeStroke.lastOrNull()
                                        if (last == null || hypot(worldMm.x - last.x, worldMm.y - last.y) >= cam.pxToMm(2.5f)) {
                                            activeStroke = activeStroke + StrokePointMm(worldMm.x, worldMm.y, pressure)
                                        }
                                    }
                                }
                                EditorTool.ERASER -> {
                                    if (dragMovedBeyondSlop) {
                                        latestOnEraseAt(worldMm, hitTolMm)
                                    }
                                }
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
                                        lastDragWorldMm = worldMm
                                    } else if (prevWorld != null && dragMovedBeyondSlop) {
                                        val targetId = dragTargetId
                                        when (selectDragMode) {
                                            SelectDragMode.WALL_START -> if (targetId != null) latestOnDragWallEndpoint(targetId, true, worldMm, snapTolMm)
                                            SelectDragMode.WALL_END -> if (targetId != null) latestOnDragWallEndpoint(targetId, false, worldMm, snapTolMm)
                                            SelectDragMode.DIMENSION_START -> if (targetId != null) latestOnDragDimensionEndpoint(targetId, true, worldMm, snapTolMm)
                                            SelectDragMode.DIMENSION_END -> if (targetId != null) latestOnDragDimensionEndpoint(targetId, false, worldMm, snapTolMm)
                                            SelectDragMode.DIMENSION_BODY -> if (targetId != null) latestOnDragDimensionBody(targetId, worldMm - prevWorld)
                                            SelectDragMode.WALL_BODY -> if (targetId != null) latestOnDragWallBody(targetId, worldMm - prevWorld, snapTolMm)
                                            SelectDragMode.OPENING_SLIDE -> if (targetId != null) latestOnSlideOpening(targetId, worldMm, maxOf(240.0, hitTolMm))
                                            SelectDragMode.FURNITURE_MOVE -> if (targetId != null) latestOnDragFurnitureTo(targetId, worldMm + furnitureGrabOffsetMm, snapTolMm)
                                            SelectDragMode.FURNITURE_RESIZE -> if (targetId != null) latestOnResizeFurniture(targetId, worldMm)
                                            SelectDragMode.FURNITURE_ROTATE -> if (targetId != null) latestOnRotateFurniture(targetId, worldMm)
                                            SelectDragMode.LABEL -> if (targetId != null) latestOnDragLabel(targetId, worldMm + labelGrabOffsetMm)
                                            SelectDragMode.NOTE_BODY -> if (targetId != null) latestOnDragFreehandNote(targetId, worldMm - prevWorld)
                                            SelectDragMode.ROOM_MOVE -> if (targetId != null) latestOnDragRoom(targetId, worldMm - prevWorld)
                                            SelectDragMode.GROUP_MOVE -> latestOnDragSelectedGroup(worldMm - prevWorld)
                                            SelectDragMode.MARQUEE, SelectDragMode.NONE -> Unit
                                        }
                                        lastDragWorldMm = worldMm
                                    }
                                }
                                EditorTool.DOOR, EditorTool.WINDOW, EditorTool.ROOM,
                                EditorTool.DIMENSION, EditorTool.LABEL, EditorTool.CALIBRATE -> Unit
                            }
                            drawCh.consume()
                        } else if (isDrawingActive && drawCh.id.value == drawingPointerId && !drawCh.pressed) {
                            startedDragOnDifferentElement = false
                            val releasePos = drawCh.position

                            if (isDoubleTapSecondPress && !dragMovedBeyondSlop) {
                                // Confirmed double tap on an element: open its options panel without running any single-tap action or drawing anything.
                                val target = doubleTapTarget
                                isDoubleTapSecondPress = false
                                doubleTapTarget = null
                                activeStroke = emptyList()
                                activeStrokeTool = null
                                liveWallPreview = null
                                marqueeRectMm = null
                                if (selectDragMode != SelectDragMode.NONE && selectDragMode != SelectDragMode.MARQUEE) {
                                    latestOnCancelDrag()
                                }
                                selectDragMode = SelectDragMode.NONE
                                dragTargetId = null
                                pendingDragTargetOnMove = null
                                pendingClearSelectionOnTapUp = false
                                if (target != null && !latestReadOnly) {
                                    latestOnDoubleTapObject(target, releasePos)
                                }
                            } else if (!dragMovedBeyondSlop) {
                                // Clean single tap (no movement beyond 8dp)
                                if (selectDragMode != SelectDragMode.NONE && selectDragMode != SelectDragMode.MARQUEE) {
                                    latestOnCancelDrag()
                                }
                                val toolAtUp = effectiveToolForStroke
                                val clearOnEmpty = pendingClearSelectionOnTapUp
                                val cycleOnTap = canCycleOnTapUp
                                val selectOnTap = pendingDragTargetOnMove != null || latestMultiSelect
                                val candidate = tapDownCandidate

                                selectDragMode = SelectDragMode.NONE
                                dragTargetId = null
                                pendingDragTargetOnMove = null
                                pendingClearSelectionOnTapUp = false
                                marqueeRectMm = null
                                activeStroke = emptyList()
                                activeStrokeTool = null
                                liveWallPreview = null

                                val singleTapAction: () -> Unit = when (toolAtUp) {
                                    EditorTool.WALL, EditorTool.FREEHAND -> { {} }
                                    EditorTool.DOOR -> { { latestOnDoorTap(worldMm, hitTolMm) } }
                                    EditorTool.WINDOW -> { { latestOnWindowTap(worldMm, hitTolMm) } }
                                    EditorTool.ROOM -> { { latestOnRoomTap(worldMm) } }
                                    EditorTool.DIMENSION -> { { latestOnDimensionTap(worldMm, snapTolMm) } }
                                    EditorTool.CALIBRATE -> { { latestOnCalibrationTap(worldMm, snapTolMm) } }
                                    EditorTool.LABEL -> { { latestOnLabelTap(worldMm) } }
                                    EditorTool.ERASER -> {
                                        {
                                            latestOnEraseAt(worldMm, hitTolMm)
                                            latestOnEraseGestureEnd()
                                        }
                                    }
                                    EditorTool.SELECT -> {
                                        when {
                                            clearOnEmpty -> { { latestOnSelectAt(worldMm, hitTolMm) } }
                                            cycleOnTap -> {
                                                {
                                                    val next = latestOnCycleSelectionAt(worldMm, hitTolMm)
                                                    if (next != null && !latestReadOnly && !latestMultiSelect) {
                                                        latestOnDoubleTapObject(next, releasePos)
                                                    }
                                                }
                                            }
                                            selectOnTap -> {
                                                {
                                                    val hit = latestOnSelectAt(worldMm, hitTolMm)
                                                    if (hit != null && !latestReadOnly && !latestMultiSelect) {
                                                        latestOnDoubleTapObject(hit, releasePos)
                                                    }
                                                }
                                            }
                                            else -> {
                                                {
                                                    if (candidate != null && !latestReadOnly && !latestMultiSelect) {
                                                        latestOnDoubleTapObject(candidate, releasePos)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (candidate != null && !latestReadOnly) {
                                    // Element underneath: defer single-tap action briefly so a 2nd tap cancels it cleanly.
                                    scheduleDeferredSingleTap(
                                        screenPx = releasePos,
                                        target = candidate,
                                        singleTapAction = singleTapAction
                                    )
                                } else {
                                    // Empty space or read-only: no double-tap target here, run immediately.
                                    singleTapAction()
                                }
                            } else {
                                // Drag or drawing stroke finished
                                isDoubleTapSecondPress = false
                                doubleTapTarget = null
                                when (effectiveToolForStroke) {
                                    EditorTool.WALL -> {
                                        val strokeToCommit = activeStroke
                                        activeStroke = emptyList()
                                        activeStrokeTool = null
                                        liveWallPreview = null
                                        if (strokeToCommit.size >= 2) {
                                            latestOnWallStrokeFinished(strokeToCommit, snapTolMm)
                                        }
                                    }
                                    EditorTool.FREEHAND -> {
                                        val strokeToCommit = activeStroke
                                        activeStroke = emptyList()
                                        activeStrokeTool = null
                                        if (strokeToCommit.size >= 2) {
                                            latestOnFreehandStrokeFinished(strokeToCommit)
                                        }
                                    }
                                    EditorTool.ERASER -> latestOnEraseGestureEnd()
                                    EditorTool.SELECT -> {
                                        if (selectDragMode == SelectDragMode.MARQUEE) {
                                            marqueeRectMm?.let { rect ->
                                                if (rect.width > 10.0 || rect.height > 10.0) {
                                                    latestOnSelectMarquee(rect)
                                                }
                                            }
                                            marqueeRectMm = null
                                        } else {
                                            latestOnEndDrag()
                                        }
                                        selectDragMode = SelectDragMode.NONE
                                        dragTargetId = null
                                        pendingDragTargetOnMove = null
                                        pendingClearSelectionOnTapUp = false
                                    }
                                    EditorTool.DOOR, EditorTool.WINDOW, EditorTool.ROOM,
                                    EditorTool.DIMENSION, EditorTool.LABEL, EditorTool.CALIBRATE -> Unit
                                }
                            }
                            isDrawingActive = false
                            drawingPointerId = null
                            canCycleOnTapUp = false
                            tapDownCandidate = null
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
            canvasColors = canvasColors,
            densityPx = densityPx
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
        drawAlignmentGuides(activeGuides, camera, canvasColors, densityPx)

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
            drawTwoPointPreview(anchor, null, camera, project.settings, canvasColors.snapPreview, dimensionTextPaint, badgeBgPaint, scratchRectF, densityPx)
        }
        val calP1 = pendingCalibrationPrompt?.point1Mm ?: calibrationPoint1Mm
        val calP2 = pendingCalibrationPrompt?.point2Mm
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
            drawActiveStroke(
                stroke = activeStroke,
                tool = activeStrokeTool ?: activeTool,
                liveWallPreview = liveWallPreview,
                camera = camera,
                settings = project.settings,
                canvasColors = canvasColors,
                activeDrawColorArgb = activeDrawColorArgb,
                dimensionTextPaint = dimensionTextPaint,
                badgeBgPaint = badgeBgPaint,
                scratchRectF = scratchRectF,
                densityPx = densityPx
            )
        }

        // 13. Marquee Multi-Select Rectangle
        drawMarqueeSelection(marqueeRectMm, camera, canvasColors.selectionAccent, densityPx)

        // 14. Dynamic Scale Bar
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
            drawPath(path = scratchPath, color = canvasColors.selectedRoomFill.copy(alpha = 0.72f))
            drawPath(
                path = scratchPath,
                color = canvasColors.selectionAccent,
                style = Stroke(width = 2.5f * densityPx, pathEffect = DASH_SELECTION_EFFECT)
            )
            // Corner handles on selected room
            val handleRadius = 5.5f * densityPx
            room.polygonMm.forEach { pt ->
                val scr = camera.worldToScreen(pt, w, h)
                drawCircle(canvasColors.endpointHandleFill, radius = handleRadius, center = scr)
                drawCircle(
                    color = canvasColors.selectionAccent,
                    radius = handleRadius,
                    center = scr,
                    style = Stroke(width = 2f * densityPx)
                )
            }
        }

        val centerPx = camera.worldToScreen(entry.visualCenterMm, w, h)
        val roomFillAlpha = ArchitecturalPalette.opacityOf(room.colorArgb)
        val roomLabelColor = BoardBackgroundEngine.readableTextOverFill(
            fillColorArgb = room.colorArgb,
            fillAlpha = roomFillAlpha,
            boardBgColor = canvasColors.canvasBackground,
            defaultTextColor = canvasColors.roomLabelText
        )
        val roomAreaColor = BoardBackgroundEngine.readableTextOverFill(
            fillColorArgb = room.colorArgb,
            fillAlpha = roomFillAlpha,
            boardBgColor = canvasColors.canvasBackground,
            defaultTextColor = canvasColors.roomAreaText
        )
        roomNamePaint.color = roomLabelColor.toArgb()
        roomAreaPaint.color = roomAreaColor.toArgb()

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
    canvasColors: DraftingCanvasColors,
    densityPx: Float
) {
    val w = size.width
    val h = size.height
    for (entry in cache.notes) {
        if (!CanvasViewportCuller.rectsIntersect(entry.boundsMm, visibleWorldRect)) continue
        val note = entry.note
        val pts = note.pointsMm
        if (pts.size < 2) continue
        val isSelected = SelectionTarget.NoteTarget(note.id) in selectedTargets
        val baseColor = if (note.colorArgb == ArchitecturalPalette.WALL_SLATE) {
            canvasColors.defaultWallOnCanvas
        } else {
            Color(note.colorArgb)
        }
        val color = if (isSelected) canvasColors.selectionAccent else baseColor
        val basePx = max(2f, camera.mmToPx(note.baseWidthMm))

        for (i in 1 until pts.size) {
            val a = camera.worldToScreen(pts[i - 1].toPointMm(), w, h)
            val b = camera.worldToScreen(pts[i].toPointMm(), w, h)
            val avgPressure = ((pts[i - 1].pressure + pts[i].pressure) * 0.5f).coerceIn(0.2f, 1f)
            val strokeWidth = (basePx * (0.45f + avgPressure * 1.1f)).coerceIn(1.8f, 18f)
            if (isSelected) {
                drawLine(
                    color = canvasColors.selectionAccent.copy(alpha = 0.25f),
                    start = a,
                    end = b,
                    strokeWidth = strokeWidth + 8f * densityPx,
                    cap = StrokeCap.Round
                )
            }
            drawLine(color = color, start = a, end = b, strokeWidth = strokeWidth, cap = StrokeCap.Round)
        }

        if (isSelected) {
            val tl = camera.worldToScreen(PointMm(entry.boundsMm.minX, entry.boundsMm.minY), w, h)
            val br = camera.worldToScreen(PointMm(entry.boundsMm.maxX, entry.boundsMm.maxY), w, h)
            val pad = 8f * densityPx
            val left = min(tl.x, br.x) - pad
            val top = min(tl.y, br.y) - pad
            val right = max(tl.x, br.x) + pad
            val bottom = max(tl.y, br.y) + pad
            drawRoundRect(
                color = canvasColors.selectionAccent,
                topLeft = Offset(left, top),
                size = Size(right - left, bottom - top),
                cornerRadius = CornerRadius(6f * densityPx),
                style = Stroke(width = 1.6f * densityPx, pathEffect = DASH_SELECTION_EFFECT)
            )
            drawSelectionCornerHandles(left, top, right, bottom, canvasColors, densityPx)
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
        val baseColor = if (dim.colorArgb == ArchitecturalPalette.WALL_SLATE) {
            canvasColors.defaultWallOnCanvas
        } else {
            Color(dim.colorArgb)
        }
        val lineColor = if (isSelected) canvasColors.selectionAccent else baseColor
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
                size = Size(scratchRectF.width(), scratchRectF.height()),
                cornerRadius = CornerRadius(8f * densityPx),
                style = Stroke(width = 2f * densityPx)
            )
            drawSelectionCornerHandles(
                scratchRectF.left,
                scratchRectF.top,
                scratchRectF.right,
                scratchRectF.bottom,
                canvasColors,
                densityPx
            )
        }
        labelTextPaint.color = textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText(label.text, pos.x, pos.y + 1f * densityPx, labelTextPaint)
    }
}

private fun DrawScope.drawSelectionCornerHandles(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    canvasColors: DraftingCanvasColors,
    densityPx: Float
) {
    val r = 4.5f * densityPx
    val corners = arrayOf(
        Offset(left, top),
        Offset(right, top),
        Offset(left, bottom),
        Offset(right, bottom)
    )
    for (pt in corners) {
        drawCircle(canvasColors.endpointHandleFill, radius = r, center = pt)
        drawCircle(
            color = canvasColors.selectionAccent,
            radius = r,
            center = pt,
            style = Stroke(width = 1.8f * densityPx)
        )
    }
}

private fun DrawScope.drawActiveStroke(
    stroke: List<StrokePointMm>,
    tool: EditorTool,
    liveWallPreview: SnappedWallPreview?,
    camera: ViewportCamera,
    settings: ProjectSettings,
    canvasColors: DraftingCanvasColors,
    activeDrawColorArgb: Long?,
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
        val previewColor = activeDrawColorArgb?.let { Color(ArchitecturalPalette.opaqueOf(it)) } ?: canvasColors.snapPreview
        drawLine(
            color = previewColor.copy(alpha = 0.45f),
            start = s,
            end = e,
            strokeWidth = max(4f * densityPx, camera.mmToPx(settings.defaultWallThicknessMm)),
            cap = StrokeCap.Round,
            pathEffect = DASH_WALL_PREVIEW_EFFECT
        )
        drawCircle(previewColor, radius = 5f * densityPx, center = s)
        drawCircle(previewColor, radius = 5f * densityPx, center = e)
    }

    val rawColor = activeDrawColorArgb?.let { Color(ArchitecturalPalette.opaqueOf(it)) }
        ?: if (tool == EditorTool.WALL) canvasColors.rawStroke else Color(ArchitecturalPalette.NOTE_TERRACOTTA)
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
            centerX = ((sPx.x + ePx.x) * 0.5f).safeCoerceIn(70f * densityPx, w - 70f * densityPx),
            centerY = (min(sPx.y, ePx.y) - 28f * densityPx).safeCoerceIn(64f * densityPx, h - 120f * densityPx),
            bgColor = if (liveWallPreview != null) canvasColors.snapPreview else canvasColors.rawStroke,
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
    val y = (size.height - bottomOffsetDp * densityPx).safeCoerceIn(72f * densityPx, size.height - 24f * densityPx)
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

private fun Float.safeCoerceIn(minVal: Float, maxVal: Float): Float {
    return if (minVal <= maxVal) coerceIn(minVal, maxVal) else (minVal + maxVal) * 0.5f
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
    val effectiveTextColor = if (bgColor.luminance() > 0.45f) Color(0xFF06201D) else textColor
    textPaint.color = effectiveTextColor.toArgb()
    drawContext.canvas.nativeCanvas.drawText(text, centerX, centerY + 1f * densityPx, textPaint)
}
