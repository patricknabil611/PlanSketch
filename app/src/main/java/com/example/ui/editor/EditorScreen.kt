package com.example.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.geometry.ObjectSnapEngine
import com.example.geometry.RectMm
import com.example.model.EditorTool
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.SelectionTarget
import com.example.model.ViewportCamera
import com.example.ui.common.PlanHaptic
import com.example.ui.common.rememberPlanHaptics
import com.example.ui.export.ExportScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.viewer3d.FloorPlan3DViewer
import kotlinx.coroutines.launch

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onOpenShare: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val versionHistory by viewModel.versionHistory.collectAsStateWithLifecycle()

    val haptics = rememberPlanHaptics(enabled = state.hapticsEnabled)
    val coroutineScope = rememberCoroutineScope()

    var camera by remember { mutableStateOf(ViewportCamera()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var initialCameraFitted by remember { mutableStateOf(false) }

    LaunchedEffect(state.project?.id, canvasSize) {
        val project = state.project
        if (!initialCameraFitted && project != null && canvasSize.width > 1 && canvasSize.height > 1) {
            camera = ViewportCamera.fitProject(project, canvasSize.width.toFloat(), canvasSize.height.toFloat())
            initialCameraFitted = true
        }
    }

    // Keep the floor plan visually anchored in place immediately after a calibration rescale
    LaunchedEffect(state.calibrationCameraAdjustment?.id) {
        val adj = state.calibrationCameraAdjustment ?: return@LaunchedEffect
        val newScale = (camera.scalePxPerMm / adj.scaleFactor.toFloat())
            .coerceIn(ViewportCamera.MIN_SCALE_PX_PER_MM, ViewportCamera.MAX_SCALE_PX_PER_MM)
        val newCenterX = adj.anchorMm.x + (camera.centerMmX - adj.anchorMm.x) * adj.scaleFactor
        val newCenterY = adj.anchorMm.y + (camera.centerMmY - adj.anchorMm.y) * adj.scaleFactor
        camera = ViewportCamera(
            centerMmX = newCenterX,
            centerMmY = newCenterY,
            scalePxPerMm = newScale
        )
        viewModel.consumeCalibrationCameraAdjustment()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.flushSave()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.flushSave()
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.flushSave()
        }
    }

    BackHandler(enabled = !state.showSettingsScreen && !state.showExportScreen) {
        when {
            state.showDrawingColorPicker -> viewModel.setShowDrawingColorPicker(false)
            state.showBoardBackgroundPicker -> viewModel.setShowBoardBackgroundPicker(false)
            state.editingTarget != null -> viewModel.dismissEditDialog()
            state.showOptionsPanel -> viewModel.closeOptionsPanel()
            state.is3DMode -> viewModel.set3DMode(false)
            state.showVersionHistory -> viewModel.setShowVersionHistory(false)
            state.showFurnitureLibrary -> viewModel.setShowFurnitureLibrary(false)
            state.showSummaryPanel -> viewModel.setShowSummaryPanel(false)
            state.activeTool == EditorTool.CALIBRATE -> viewModel.cancelCalibrationMode()
            else -> {
                viewModel.flushSave()
                onNavigateBack()
            }
        }
    }

    val project = state.project
    if (state.projectUnavailable || (!state.isLoading && project == null)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .testTag("editor_unavailable_state"),
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Floor plan unavailable",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "This plan was deleted or your collaborator access was revoked.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onNavigateBack,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_unavailable_back_button")
                    ) {
                        Text("Back to My plans")
                    }
                }
            }
        }
        return
    }
    if (state.isLoading || project == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("editor_loading_state"),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    // Smooth camera animation helper for Recenter
    val animateRecenter: () -> Unit = {
        if (canvasSize.width > 1 && canvasSize.height > 1) {
            haptics(PlanHaptic.TICK)
            val startCam = camera
            val targetCam = ViewportCamera.fitProject(
                project,
                canvasSize.width.toFloat(),
                canvasSize.height.toFloat()
            )
            coroutineScope.launch {
                val anim = Animatable(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) {
                    val t = value
                    camera = ViewportCamera(
                        centerMmX = startCam.centerMmX + (targetCam.centerMmX - startCam.centerMmX) * t,
                        centerMmY = startCam.centerMmY + (targetCam.centerMmY - startCam.centerMmY) * t,
                        scalePxPerMm = startCam.scalePxPerMm + (targetCam.scalePxPerMm - startCam.scalePxPerMm) * t
                    )
                }
            }
        }
    }

    // Full-screen Project Settings screen reachable from the editor gear icon
    if (state.showSettingsScreen) {
        SettingsScreen(
            title = stringResource(R.string.settings_title_project),
            subtitle = if (state.isReadOnly) "${project.name} · Read-only viewer" else "${project.name} · Saved per project",
            settings = project.settings,
            themeMode = themeMode,
            isProjectScope = true,
            hapticsEnabled = state.hapticsEnabled,
            oneHandedMode = state.oneHandedMode,
            handednessMode = state.handednessMode,
            onUpdateSettings = if (state.isReadOnly) { _ -> } else viewModel::updateProjectSettings,
            onSelectThemeMode = viewModel::setThemeMode,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onToggleOneHandedMode = viewModel::setOneHandedMode,
            onSelectHandednessMode = viewModel::setHandednessMode,
            onBack = { viewModel.setShowSettingsScreen(false) },
            onStartCalibration = if (state.isReadOnly) null else viewModel::startCalibrationFromSettings,
            onSaveAsGlobalDefaults = viewModel::saveProjectSettingsAsGlobalDefaults,
            onLoadGlobalDefaults = if (state.isReadOnly) null else viewModel::resetProjectSettingsToGlobalDefaults,
            onApplyDefaultHeightsToExisting = if (state.isReadOnly) null else viewModel::applyDefaultHeightsToExisting
        )
        return
    }

    // Full-screen Export screen reachable from the editor share/export button
    if (state.showExportScreen) {
        ExportScreen(
            project = project,
            onBack = { viewModel.setShowExportScreen(false) }
        )
        return
    }

    val totalAreaLabel = remember(project.rooms, project.settings.unitSystem, project.settings.dimensionDecimals) {
        val totalSqM = project.rooms.sumOf { GeometryEngine.polygonAreaSqM(it.polygonMm) }
        GeometryEngine.formatArea(totalSqM, project.settings.unitSystem, project.settings.dimensionDecimals)
    }
    val isSelectionLocked = remember(project, state.selectedTargets) {
        viewModel.isSelectionFullyLocked(project, state.selectedTargets)
    }

    val isOptionsPanelOpen = state.showOptionsPanel &&
        state.selectedTargets.isNotEmpty() &&
        !state.isReadOnly

    val density = LocalDensity.current
    var optionsPanelHeightPx by remember { mutableIntStateOf(0) }
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)

    // Automatically pan the 2D camera upward whenever the selected element is hidden behind
    // the compact options panel (or behind the keyboard + options panel).
    LaunchedEffect(
        isOptionsPanelOpen,
        state.is3DMode,
        state.selectedTargets,
        optionsPanelHeightPx,
        imeBottomPx,
        navBarBottomPx,
        canvasSize
    ) {
        if (!isOptionsPanelOpen || state.is3DMode) {
            optionsPanelHeightPx = 0
            return@LaunchedEffect
        }
        if (canvasSize.width <= 1 || canvasSize.height <= 1) return@LaunchedEffect
        val effectivePanelHeightPx = if (optionsPanelHeightPx > 0) {
            optionsPanelHeightPx.toFloat()
        } else {
            canvasSize.height * 0.20f
        }
        val bottomObstructionPx = effectivePanelHeightPx + maxOf(imeBottomPx, navBarBottomPx).toFloat()
        val topSafePx = with(density) { 64.dp.toPx() }
        val marginPx = with(density) { 24.dp.toPx() }
        val adjusted = computeCameraToRevealSelection(
            project = project,
            selectedTargets = state.selectedTargets,
            camera = camera,
            canvasWidthPx = canvasSize.width.toFloat(),
            canvasHeightPx = canvasSize.height.toFloat(),
            bottomObstructedPx = bottomObstructionPx,
            topSafePx = topSafePx,
            marginPx = marginPx
        )
        if (adjusted != null) {
            camera = adjusted
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Tablet & landscape phones get docked left tool rail + right contextual side panel
        val isWideLayout = maxWidth >= 720.dp || (maxWidth > maxHeight && maxWidth >= 600.dp)
        val maxOptionsPanelHeight = maxHeight * 0.20f
        val rightPanelWidth = if (maxWidth >= 840.dp) 336.dp else 280.dp
        val hasDockedRightPanel = isWideLayout && !state.is3DMode && (
            state.showVersionHistory ||
                state.showFurnitureLibrary ||
                state.showSummaryPanel
            )

        Column(modifier = Modifier.fillMaxSize()) {
            // 0. Clean Top Bar: Back, Project Name + Rooms & Area, Undo, Redo, Share/Export, Menu
            EditorTopBar(
                projectName = project.name,
                roomCount = project.rooms.size,
                totalAreaLabel = totalAreaLabel,
                saveStatus = state.saveStatus,
                syncStatus = syncStatus,
                isReadOnly = state.isReadOnly,
                is3DMode = state.is3DMode,
                canUndo = state.canUndo,
                canRedo = state.canRedo,
                isLocalOnly = project.isLocalOnly,
                themeMode = themeMode,
                onBack = {
                    haptics(PlanHaptic.TICK)
                    if (state.is3DMode) {
                        viewModel.set3DMode(false)
                    } else {
                        viewModel.flushSave()
                        onNavigateBack()
                    }
                },
                onUndo = {
                    haptics(PlanHaptic.TICK)
                    viewModel.undo()
                },
                onRedo = {
                    haptics(PlanHaptic.TICK)
                    viewModel.redo()
                },
                onTriggerSync = viewModel::triggerSync,
                onOpenShare = {
                    viewModel.flushSave()
                    onOpenShare()
                },
                onOpenSummary = {
                    haptics(PlanHaptic.TICK)
                    viewModel.setShowSummaryPanel(!state.showSummaryPanel)
                },
                onOpenHistory = {
                    haptics(PlanHaptic.TICK)
                    viewModel.setShowVersionHistory(!state.showVersionHistory)
                },
                onRecenterView = animateRecenter,
                onOpenExport = { viewModel.setShowExportScreen(true) },
                onOpenBoardBackground = {
                    if (!state.isReadOnly) {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowBoardBackgroundPicker(true)
                    }
                },
                onOpenSettings = { viewModel.setShowSettingsScreen(true) },
                onCycleTheme = {
                    haptics(PlanHaptic.TICK)
                    viewModel.cycleThemeMode()
                },
                onOpenHints = viewModel::openFirstLaunchHints
            )

            // Remaining space below Top Bar: Left Rail (tablet) + Full Canvas + Right Panel (tablet)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // 1. Left Tool Rail (Tablet & Landscape only)
                if (isWideLayout && !state.isReadOnly && !state.is3DMode) {
                    EditorLeftToolRail(
                    activeTool = state.activeTool,
                    activeDrawColorArgb = state.activeDrawColorArgb,
                    isFurnitureLibraryOpen = state.showFurnitureLibrary,
                    isVersionHistoryOpen = state.showVersionHistory,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    onSelectTool = { tool ->
                        haptics(PlanHaptic.TICK)
                        viewModel.selectTool(tool)
                    },
                    onOpenDrawingColorPicker = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowDrawingColorPicker(true)
                    },
                    onOpenBoardBackgroundPicker = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowBoardBackgroundPicker(true)
                    },
                    onOpenFurnitureLibrary = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowFurnitureLibrary(!state.showFurnitureLibrary)
                    },
                    onStartCalibration = {
                        haptics(PlanHaptic.TICK)
                        viewModel.startCalibrationFromSettings()
                    },
                    onToggleVersionHistory = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowVersionHistory(!state.showVersionHistory)
                    },
                    onUndo = {
                        haptics(PlanHaptic.TICK)
                        viewModel.undo()
                    },
                    onRedo = {
                        haptics(PlanHaptic.TICK)
                        viewModel.redo()
                    }
                )
            }

            // 2. Center Interactive Canvas / 3D Viewer & HUD
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (state.is3DMode) {
                    FloorPlan3DViewer(
                        project = project,
                        selectedTarget = state.selectedTargets.firstOrNull(),
                        hideControls = isOptionsPanelOpen,
                        isReadOnly = state.isReadOnly,
                        onElementTapped = { target ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.TICK)
                                viewModel.openOptionsPanelForTarget(target)
                            }
                        },
                        onEmptyTapped = {
                            if (state.showOptionsPanel) {
                                viewModel.closeOptionsPanel()
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    FloorPlanCanvas(
                        project = project,
                        camera = camera,
                        activeTool = if (state.isReadOnly) EditorTool.SELECT else state.activeTool,
                        selectedTargets = if (state.isReadOnly) {
                            state.selectedTargets.filterIsInstance<SelectionTarget.RoomTarget>().toSet()
                        } else {
                            state.selectedTargets
                        },
                        isMultiSelectMode = if (state.isReadOnly) false else state.isMultiSelectMode,
                        isReadOnly = state.isReadOnly,
                        activeDrawColorArgb = state.activeDrawColorArgb,
                        activeGuides = state.activeGuides,
                        dimensionAnchorMm = state.dimensionAnchorMm,
                        calibrationPoint1Mm = state.calibrationPoint1Mm,
                        pendingCalibrationPrompt = state.pendingCalibrationPrompt,
                        wallMorphAnimation = state.wallMorphAnimation,
                        scaleBarBottomOffsetDp = when {
                            isOptionsPanelOpen -> with(density) {
                                (if (optionsPanelHeightPx > 0) optionsPanelHeightPx.toDp().value else maxOptionsPanelHeight.value) + 16f
                            }
                            isWideLayout -> 26f
                            state.oneHandedMode && !state.isReadOnly -> 148f
                            else -> 92f
                        },
                        onCameraChange = { camera = it },
                        onCanvasSizeMeasured = { canvasSize = it },
                        onWallStrokeFinished = { pts, tol ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.commitWallStroke(pts, tol)
                            }
                        },
                        onFreehandStrokeFinished = { pts ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.TICK)
                                viewModel.commitFreehandNote(pts)
                            }
                        },
                        onDoorTap = { pointMm, tolMm ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.placeOpeningOnWallAt(OpeningKind.DOOR, pointMm, tolMm)
                            }
                        },
                        onWindowTap = { pointMm, tolMm ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.placeOpeningOnWallAt(OpeningKind.WINDOW, pointMm, tolMm)
                            }
                        },
                        onRoomTap = { pt ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.onRoomToolTap(pt)
                            }
                        },
                        onDimensionTap = { pt, tol ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.SNAP)
                                viewModel.onDimensionToolTap(pt, tol)
                            }
                        },
                        onCalibrationTap = { pt, tol ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.SNAP)
                                viewModel.onCalibrationTap(pt, tol)
                            }
                        },
                        onLabelTap = { pt ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.TICK)
                                viewModel.onLabelToolTap(pt)
                            }
                        },
                        onEraseAt = { pt, tol ->
                            if (!state.isReadOnly) {
                                viewModel.eraseAt(pt, tol)
                            }
                        },
                        onEraseGestureEnd = viewModel::resetEraserGesture,
                        onSelectAt = { pt, tol ->
                            if (state.isReadOnly) {
                                val hit = viewModel.selectRoomOnlyAt(pt, tol)
                                if (hit != null) haptics(PlanHaptic.TICK)
                                hit
                            } else {
                                val hit = viewModel.selectAt(pt, tol)
                                if (hit != null) haptics(PlanHaptic.TICK)
                                hit
                            }
                        },
                        onCycleSelectionAt = { pt, tol ->
                            if (state.isReadOnly) {
                                val hit = viewModel.selectRoomOnlyAt(pt, tol)
                                if (hit != null) haptics(PlanHaptic.TICK)
                                hit
                            } else {
                                val hit = viewModel.cycleSelectionAt(pt, tol)
                                if (hit != null) haptics(PlanHaptic.TICK)
                                hit
                            }
                        },
                        onSelectMarquee = { rect ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.TICK)
                                viewModel.selectMarquee(rect)
                            }
                        },
                        onBeginDrag = { if (!state.isReadOnly) viewModel.beginDragMutation() },
                        onDragWallEndpoint = { id, isStart, pt, tol -> if (!state.isReadOnly) viewModel.dragWallEndpoint(id, isStart, pt, tol) },
                        onDragDimensionEndpoint = { id, isStart, pt, tol -> if (!state.isReadOnly) viewModel.dragDimensionEndpoint(id, isStart, pt, tol) },
                        onDragDimensionBody = { id, d -> if (!state.isReadOnly) viewModel.dragDimensionBody(id, d) },
                        onDragWallBody = { id, d, tol -> if (!state.isReadOnly) viewModel.dragWallBody(id, d, tol) },
                        onSlideOpening = { id, pt, tol -> if (!state.isReadOnly) viewModel.slideOpeningAlongWall(id, pt, tol) },
                        onDragFurnitureTo = { id, pt, tol -> if (!state.isReadOnly) viewModel.dragFurnitureTo(id, pt, tol) },
                        onResizeFurniture = { id, pt -> if (!state.isReadOnly) viewModel.resizeFurnitureWithHandle(id, pt) },
                        onRotateFurniture = { id, pt -> if (!state.isReadOnly) viewModel.rotateFurnitureWithHandle(id, pt) },
                        onDragLabel = { id, pt -> if (!state.isReadOnly) viewModel.dragLabel(id, pt) },
                        onDragFreehandNote = { id, d -> if (!state.isReadOnly) viewModel.dragFreehandNote(id, d) },
                        onDragRoom = { id, d -> if (!state.isReadOnly) viewModel.dragRoom(id, d) },
                        onDragSelectedGroup = { d -> if (!state.isReadOnly) viewModel.dragSelectedGroup(d) },
                        onEndDrag = viewModel::endDragMutation,
                        onCancelDrag = viewModel::cancelDragMutation,
                        onDoubleTapObject = { target, _ ->
                            if (!state.isReadOnly) {
                                haptics(PlanHaptic.SNAP)
                                viewModel.openOptionsPanelForTarget(target)
                            }
                        },
                        isOptionsPanelOpen = isOptionsPanelOpen,
                        onDragDifferentElement = {
                            viewModel.closeOptionsPanel()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Centered 2D / 3D segmented switch right below the Top Bar
                EditorViewModeSegmentedSwitch(
                    is3DMode = state.is3DMode,
                    onSelect3D = { target3D ->
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.set3DMode(target3D)
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                )

                if (!state.is3DMode) {
                    FirstLaunchHintsCard(
                        visible = state.showFirstLaunchHints,
                        onDismiss = viewModel::dismissFirstLaunchHints,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 74.dp)
                    )
                }

                // Contextual 2D mode instruction pills (below the 2D / 3D switch)
                val modeTopPadding = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 74.dp)

                val showing2DModePill = !state.is3DMode && !state.showFirstLaunchHints && (
                    state.activeTool == EditorTool.CALIBRATE ||
                        (state.activeTool == EditorTool.DIMENSION && state.dimensionAnchorMm != null) ||
                        state.activeTool == EditorTool.DOOR ||
                        state.activeTool == EditorTool.WINDOW
                    )

                if (showing2DModePill) {
                    when {
                        state.activeTool == EditorTool.CALIBRATE -> {
                            ActiveModeInstructionPill(
                                text = if (state.calibrationPoint1Mm == null) {
                                    "Calibrate: Tap 1st reference point"
                                } else {
                                    "Calibrate: Tap 2nd reference point"
                                },
                                actionLabel = "Cancel",
                                isAccentWarm = true,
                                onAction = viewModel::cancelCalibrationMode,
                                modifier = modeTopPadding
                            )
                        }
                        state.activeTool == EditorTool.DIMENSION && state.dimensionAnchorMm != null -> {
                            ActiveModeInstructionPill(
                                text = "Measure: Tap 2nd point to place length",
                                actionLabel = "Clear",
                                isAccentWarm = false,
                                onAction = viewModel::clearDimensionAnchor,
                                modifier = modeTopPadding
                            )
                        }
                        state.activeTool == EditorTool.DOOR -> {
                            ActiveModeInstructionPill(
                                text = "Door: Tap any wall to place, then drag to slide",
                                actionLabel = "Done",
                                isAccentWarm = false,
                                onAction = { viewModel.selectTool(EditorTool.SELECT) },
                                modifier = modeTopPadding
                            )
                        }
                        state.activeTool == EditorTool.WINDOW -> {
                            ActiveModeInstructionPill(
                                text = "Window: Tap any wall to place, then drag to slide",
                                actionLabel = "Done",
                                isAccentWarm = false,
                                onAction = { viewModel.selectTool(EditorTool.SELECT) },
                                modifier = modeTopPadding
                            )
                        }
                    }
                } else {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.infoBannerMessage != null && (state.is3DMode || !state.showFirstLaunchHints),
                        enter = fadeIn() + slideInVertically { -it / 3 },
                        exit = fadeOut() + slideOutVertically { -it / 3 },
                        modifier = modeTopPadding
                    ) {
                        state.infoBannerMessage?.let { msg ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f),
                                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                                shadowElevation = 4.dp
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom overlays:
                // - When compact options panel is open (in 2D or 3D): hide main toolbar / 3D deck and show the single <=20% height panel above keyboard/nav bar.
                // - Otherwise in 2D: show normal editor toolbar (on phone) and WallUndoToastBanner.
                if (!state.is3DMode || isOptionsPanelOpen) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .let { base ->
                                when {
                                    isOptionsPanelOpen -> base.imePadding().navigationBarsPadding()
                                    isWideLayout -> base.navigationBarsPadding().padding(bottom = 12.dp)
                                    else -> base
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!state.isReadOnly) {
                            if (!state.is3DMode && !isOptionsPanelOpen) {
                                WallUndoToastBanner(
                                    conversion = state.activeWallUndoConversion,
                                    onUndoToFreehand = { conv ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.restoreWallAsFreehandNote(conv)
                                    },
                                    onDismiss = viewModel::dismissWallUndoToast
                                )
                            }

                            AnimatedVisibility(
                                visible = isOptionsPanelOpen,
                                enter = slideInVertically(
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                ) { it / 2 } + fadeIn(),
                                exit = slideOutVertically { it / 2 } + fadeOut()
                            ) {
                                CompactElementOptionsPanel(
                                    project = project,
                                    selectedTargets = state.selectedTargets,
                                    isMultiSelectMode = state.isMultiSelectMode,
                                    isSelectionLocked = isSelectionLocked,
                                    hasClipboard = state.hasClipboard,
                                    maxHeight = maxOptionsPanelHeight,
                                    isWideLayout = isWideLayout,
                                    onUpdateWall = { id, n, l, t, c, h, updH ->
                                        val err = viewModel.updateWallProperties(id, n, l, t, c, h, updH)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onUpdateOpening = { id, w, h, s, c, updC ->
                                        val err = viewModel.updateOpeningProperties(id, w, h, s, c, updC)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onFlipDoorSwing = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorSwingSide(id)
                                    },
                                    onFlipDoorHinge = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorHingeSide(id)
                                    },
                                    onUpdateFurniture = { id, n, w, d, r, c, h, e, op ->
                                        val err = viewModel.updateFurnitureProperties(id, n, w, d, r, c, h, e, op)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onRotateFurnitureBy = { id, deg ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.rotateFurnitureBy(id, deg)
                                    },
                                    onUpdateRoom = { id, n, c, ceil ->
                                        val err = viewModel.updateRoomProperties(id, n, c, ceil)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onResizeRoomDimension = { id, axis, input ->
                                        val resized = viewModel.resizeRoomDimension(id, axis, input)
                                        if (resized) haptics(PlanHaptic.CONFIRM)
                                        resized
                                    },
                                    onUpdateLabel = { id, t, c, h, e ->
                                        val err = viewModel.updateLabelProperties(id, t, c, h, e)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onUpdateDimension = { id, c, h, e ->
                                        val err = viewModel.updateDimensionProperties(id, c, h, e)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    onUpdateFreehand = { id, h, e, c ->
                                        val err = viewModel.updateFreehandProperties(id, h, e, c)
                                        if (err == null) haptics(PlanHaptic.CONFIRM) else haptics(PlanHaptic.WARNING)
                                        err
                                    },
                                    recentColors = state.recentColors,
                                    onRecolorSelected = { color, opacity ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.recolorSelectedTargets(color, opacity)
                                    },
                                    onApplyColorToAllOfType = { target, color, opacity ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.applyColorToAllOfType(target, color, opacity)
                                    },
                                    onResetSelectedColors = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.resetSelectedColorsToDefault()
                                    },
                                    onDuplicate = {
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.duplicateSelected()
                                    },
                                    onCopy = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.copySelected()
                                    },
                                    onPaste = {
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.pasteClipboard()
                                    },
                                    onToggleMultiSelect = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.toggleMultiSelectMode()
                                    },
                                    onToggleLock = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.toggleLockSelected()
                                    },
                                    onAlignSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.alignSelected(it)
                                    },
                                    onDistributeSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.distributeSelected(it)
                                    },
                                    onDelete = {
                                        haptics(PlanHaptic.WARNING)
                                        viewModel.deleteSelectedItems()
                                    },
                                    onClose = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.closeOptionsPanel()
                                    },
                                    modifier = Modifier.onSizeChanged { measured ->
                                        optionsPanelHeightPx = measured.height
                                    }
                                )
                            }

                            if (!state.is3DMode && !isWideLayout && !isOptionsPanelOpen) {
                                if (state.oneHandedMode && state.selectedTargets.isEmpty()) {
                                    PhoneOneHandedQuickBar(
                                        handedness = state.handednessMode,
                                        is3DMode = state.is3DMode,
                                        totalAreaLabel = totalAreaLabel,
                                        onOpenHistory = {
                                            haptics(PlanHaptic.TICK)
                                            viewModel.setShowVersionHistory(true)
                                        },
                                        onOpenSummary = {
                                            haptics(PlanHaptic.TICK)
                                            viewModel.setShowSummaryPanel(true)
                                        },
                                        onRecenter = animateRecenter,
                                        onToggle3D = {
                                            haptics(PlanHaptic.CONFIRM)
                                            viewModel.toggle3DMode()
                                        }
                                    )
                                }

                                FloatingBottomToolbar(
                                    activeTool = state.activeTool,
                                    activeDrawColorArgb = state.activeDrawColorArgb,
                                    isFurnitureLibraryOpen = state.showFurnitureLibrary,
                                    syncStatus = syncStatus,
                                    themeMode = themeMode,
                                    onSelectTool = { tool ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.selectTool(tool)
                                    },
                                    onOpenDrawingColorPicker = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.setShowDrawingColorPicker(true)
                                    },
                                    onOpenBoardBackgroundPicker = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.setShowBoardBackgroundPicker(true)
                                    },
                                    onOpenFurnitureLibrary = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.setShowFurnitureLibrary(true)
                                    },
                                    onStartCalibration = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.startCalibrationFromSettings()
                                    },
                                    onOpenSummary = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.setShowSummaryPanel(true)
                                    },
                                    onOpenHistory = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.setShowVersionHistory(true)
                                    },
                                    onRecenterView = animateRecenter,
                                    onOpenSettings = { viewModel.setShowSettingsScreen(true) },
                                    onCycleTheme = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.cycleThemeMode()
                                    },
                                    onOpenHints = viewModel::openFirstLaunchHints,
                                    onTriggerSync = viewModel::triggerSync,
                                    onDoubleTapHaptic = { haptics(PlanHaptic.SNAP) },
                                    includeNavigationBarsPadding = true
                                )
                            }
                        }
                    }
                }
            }

            // 3. Docked Right Side Panel (Tablet & Landscape only)
            AnimatedVisibility(
                visible = hasDockedRightPanel,
                enter = expandHorizontally(
                    expandFrom = Alignment.End,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                ) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(rightPanelWidth)
                        .testTag("editor_right_side_panel")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                    ) {
                        when {
                            state.showVersionHistory -> {
                                VersionHistoryContent(
                                    versions = versionHistory,
                                    isReadOnly = state.isReadOnly,
                                    isDockedSidePanel = true,
                                    onRestoreVersion = { id ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.restoreVersion(id)
                                    },
                                    onDismiss = { viewModel.setShowVersionHistory(false) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            state.showFurnitureLibrary -> {
                                FurnitureLibraryContent(
                                    settings = project.settings,
                                    selectedTab = state.selectedFurnitureTab,
                                    onSelectTab = { tab ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.selectFurnitureLibraryTab(tab)
                                    },
                                    isDockedSidePanel = true,
                                    onSelectCategory = { category ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.placeFurniture(category, PointMm(camera.centerMmX, camera.centerMmY))
                                    },
                                    onDismiss = { viewModel.setShowFurnitureLibrary(false) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            state.showSummaryPanel -> {
                                RoomSummaryContent(
                                    project = project,
                                    isDockedSidePanel = true,
                                    onSelectRoom = { roomId ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.selectSingleTarget(SelectionTarget.RoomTarget(roomId))
                                    },
                                    onDismiss = { viewModel.setShowSummaryPanel(false) },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Modal dialogs on compact portrait phones (on wide screens they dock into the right panel)
        if (!isWideLayout && state.showFurnitureLibrary) {
            FurnitureLibrarySheet(
                settings = project.settings,
                selectedTab = state.selectedFurnitureTab,
                onSelectTab = { tab ->
                    haptics(PlanHaptic.TICK)
                    viewModel.selectFurnitureLibraryTab(tab)
                },
                onSelectCategory = { category ->
                    haptics(PlanHaptic.CONFIRM)
                    viewModel.placeFurniture(category, PointMm(camera.centerMmX, camera.centerMmY))
                },
                onDismiss = { viewModel.setShowFurnitureLibrary(false) }
            )
        }

        if (!isWideLayout && state.showSummaryPanel) {
            RoomSummarySheet(
                project = project,
                onSelectRoom = { roomId ->
                    haptics(PlanHaptic.TICK)
                    viewModel.selectSingleTarget(SelectionTarget.RoomTarget(roomId))
                },
                onDismiss = { viewModel.setShowSummaryPanel(false) }
            )
        }

        if (!isWideLayout && state.showVersionHistory) {
            VersionHistorySheet(
                versions = versionHistory,
                isReadOnly = state.isReadOnly,
                onRestoreVersion = { id ->
                    haptics(PlanHaptic.CONFIRM)
                    viewModel.restoreVersion(id)
                },
                onDismiss = { viewModel.setShowVersionHistory(false) }
            )
        }
    }

    if (state.showDrawingColorPicker && !state.isReadOnly) {
        DrawingColorPickerDialog(
            activeDrawColorArgb = state.activeDrawColorArgb,
            recentColors = state.recentColors,
            currentBoardPreset = project.settings.boardBackgroundPreset,
            currentBoardColorArgb = project.settings.boardBackgroundColorArgb,
            onSelectDrawColor = { color ->
                haptics(PlanHaptic.TICK)
                viewModel.setActiveDrawColor(color)
            },
            onOpenBoardBackgroundPicker = {
                haptics(PlanHaptic.TICK)
                viewModel.setShowBoardBackgroundPicker(true)
            },
            onDismiss = { viewModel.setShowDrawingColorPicker(false) }
        )
    }

    if (state.showBoardBackgroundPicker && !state.isReadOnly) {
        BoardBackgroundPickerDialog(
            currentPreset = project.settings.boardBackgroundPreset,
            currentCustomColorArgb = project.settings.boardBackgroundColorArgb,
            onSelectBackground = { preset, customColor ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.setBoardBackground(preset, customColor)
            },
            onDismiss = { viewModel.setShowBoardBackgroundPicker(false) }
        )
    }

    state.pendingRoomPrompt?.let { pending ->
        RoomCreationDialog(
            pending = pending,
            settings = project.settings,
            initialColorArgb = state.activeDrawColorArgb,
            recentColors = state.recentColors,
            onDismiss = viewModel::dismissRoomPrompt,
            onConfirm = { name, color ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.confirmCreateRoom(name, color)
            }
        )
    }

    if (state.pendingLabelPrompt != null) {
        LabelCreationDialog(
            initialColorArgb = state.activeDrawColorArgb,
            recentColors = state.recentColors,
            onDismiss = viewModel::dismissLabelPrompt,
            onConfirm = { text, color ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.confirmCreateLabel(text, color)
            }
        )
    }

    state.pendingCalibrationPrompt?.let { pending ->
        CalibrationDistanceDialog(
            pending = pending,
            settings = project.settings,
            onDismiss = viewModel::dismissCalibrationDialog,
            onConfirm = { mm ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.confirmCalibration(mm)
            }
        )
    }

    // Focused Edit Dialog opened from element options
    state.editingTarget?.let { target ->
        when (target) {
            is SelectionTarget.WallTarget -> {
                project.walls.firstOrNull { it.id == target.wallId }?.let { wall ->
                    WallEditDialog(
                        wall = wall,
                        settings = project.settings,
                        onDismiss = viewModel::dismissEditDialog,
                        onApply = { name, lenMm, thickMm, color ->
                            haptics(PlanHaptic.CONFIRM)
                            viewModel.updateWallProperties(wall.id, name, lenMm, thickMm, color)
                            viewModel.dismissEditDialog()
                        }
                    )
                }
            }
            is SelectionTarget.OpeningTarget -> {
                project.openings.firstOrNull { it.id == target.openingId }?.let { opening ->
                    if (opening.kind == OpeningKind.DOOR) {
                        DoorEditDialog(
                            opening = opening,
                            onDismiss = viewModel::dismissEditDialog,
                            onApply = { widthMm, heightMm, hingeAtStart, swingSide ->
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.updateDoorProperties(opening.id, widthMm, heightMm, hingeAtStart, swingSide)
                                viewModel.dismissEditDialog()
                            }
                        )
                    } else {
                        WindowEditDialog(
                            opening = opening,
                            onDismiss = viewModel::dismissEditDialog,
                            onApply = { widthMm, heightMm, sillMm ->
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.updateOpeningProperties(opening.id, widthMm, heightMm, sillMm)
                                viewModel.dismissEditDialog()
                            }
                        )
                    }
                }
            }
            else -> {
                GenericObjectEditDialog(
                    target = target,
                    project = project,
                    onDismiss = viewModel::dismissEditDialog,
                    onUpdateFurniture = { id, n, w, d, r, c ->
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.updateFurnitureProperties(id, n, w, d, r, c)
                    },
                    onUpdateLabel = { id, t, c ->
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.updateLabelProperties(id, t, c)
                    },
                    onUpdateRoom = { id, n, c ->
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.updateRoomProperties(id, n, c)
                    },
                    onUpdateDimensionColor = { id, c ->
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.updateDimensionColor(id, c)
                    }
                )
            }
        }
    }
}

internal fun computeSelectionWorldBoundsMm(
    project: Project,
    selectedTargets: Set<SelectionTarget>
): RectMm? {
    var minX = Double.POSITIVE_INFINITY
    var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY
    var maxY = Double.NEGATIVE_INFINITY

    fun includePoint(x: Double, y: Double, pad: Double = 0.0) {
        if (x - pad < minX) minX = x - pad
        if (x + pad > maxX) maxX = x + pad
        if (y - pad < minY) minY = y - pad
        if (y + pad > maxY) maxY = y + pad
    }

    val wallsById = project.walls.associateBy { it.id }

    for (target in selectedTargets) {
        when (target) {
            is SelectionTarget.WallTarget -> {
                val w = wallsById[target.wallId] ?: continue
                val pad = w.thicknessMm * 0.5
                includePoint(w.startMm.x, w.startMm.y, pad)
                includePoint(w.endMm.x, w.endMm.y, pad)
            }
            is SelectionTarget.OpeningTarget -> {
                val op = project.openings.firstOrNull { it.id == target.openingId } ?: continue
                val host = wallsById[op.wallId] ?: continue
                val geom = ObjectSnapEngine.openingWorldGeometry(op, host) ?: continue
                val pad = maxOf(host.thicknessMm * 0.5, 120.0)
                includePoint(geom.startMm.x, geom.startMm.y, pad)
                includePoint(geom.endMm.x, geom.endMm.y, pad)
                includePoint(geom.openLeafTipMm.x, geom.openLeafTipMm.y, pad)
            }
            is SelectionTarget.FurnitureTarget -> {
                val item = project.furniture.firstOrNull { it.id == target.furnitureId } ?: continue
                ObjectSnapEngine.furnitureCornersMm(item).forEach { corner ->
                    includePoint(corner.x, corner.y)
                }
            }
            is SelectionTarget.RoomTarget -> {
                val room = project.rooms.firstOrNull { it.id == target.roomId } ?: continue
                room.polygonMm.forEach { pt -> includePoint(pt.x, pt.y) }
            }
            is SelectionTarget.LabelTarget -> {
                val lbl = project.labels.firstOrNull { it.id == target.labelId } ?: continue
                includePoint(lbl.positionMm.x, lbl.positionMm.y, pad = 200.0)
            }
            is SelectionTarget.DimensionTarget -> {
                val dim = project.dimensions.firstOrNull { it.id == target.dimensionId } ?: continue
                includePoint(dim.startMm.x, dim.startMm.y, pad = 120.0)
                includePoint(dim.endMm.x, dim.endMm.y, pad = 120.0)
            }
            is SelectionTarget.NoteTarget -> {
                val note = project.freehandNotes.firstOrNull { it.id == target.noteId } ?: continue
                note.pointsMm.forEach { pt -> includePoint(pt.x, pt.y, pad = 80.0) }
            }
        }
    }

    if (!minX.isFinite() || !minY.isFinite() || !maxX.isFinite() || !maxY.isFinite()) return null
    return RectMm(minX, minY, maxX, maxY)
}

internal fun computeCameraToRevealSelection(
    project: Project,
    selectedTargets: Set<SelectionTarget>,
    camera: ViewportCamera,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    bottomObstructedPx: Float,
    topSafePx: Float,
    marginPx: Float
): ViewportCamera? {
    if (canvasWidthPx <= 1f || canvasHeightPx <= 1f || selectedTargets.isEmpty()) return null
    val bounds = computeSelectionWorldBoundsMm(project, selectedTargets) ?: return null

    val topLeftPx = camera.worldToScreen(PointMm(bounds.minX, bounds.minY), canvasWidthPx, canvasHeightPx)
    val bottomRightPx = camera.worldToScreen(PointMm(bounds.maxX, bounds.maxY), canvasWidthPx, canvasHeightPx)
    val elemMinY = minOf(topLeftPx.y, bottomRightPx.y)
    val elemMaxY = maxOf(topLeftPx.y, bottomRightPx.y)

    val visibleTopPx = topSafePx + marginPx
    val visibleBottomPx = (canvasHeightPx - bottomObstructedPx - marginPx).coerceAtLeast(visibleTopPx + 1f)

    if (elemMaxY <= visibleBottomPx) return null

    val elemHeightPx = elemMaxY - elemMinY
    val availableHeightPx = visibleBottomPx - visibleTopPx
    val shiftUpPx = if (elemHeightPx <= availableHeightPx) {
        elemMaxY - visibleBottomPx
    } else {
        ((elemMinY + elemMaxY) * 0.5f) - ((visibleTopPx + visibleBottomPx) * 0.5f)
    }.coerceAtLeast(0f)

    if (shiftUpPx <= 1f) return null
    return camera.copy(centerMmY = camera.centerMmY + camera.pxToMm(shiftUpPx))
}

