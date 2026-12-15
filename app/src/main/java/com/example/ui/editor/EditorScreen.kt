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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.model.EditorTool
import com.example.model.OpeningKind
import com.example.model.PointMm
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

    BackHandler(enabled = !state.showSettingsScreen && !state.showExportScreen) {
        when {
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
                shape = RoundedCornerShape(20.dp),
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
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_unavailable_back_button")
                    ) {
                        Text("Back to Projects")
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
            sPenBarrelAction = state.sPenBarrelAction,
            sPenDoubleTapAction = state.sPenDoubleTapAction,
            hapticsEnabled = state.hapticsEnabled,
            oneHandedMode = state.oneHandedMode,
            handednessMode = state.handednessMode,
            onUpdateSettings = if (state.isReadOnly) { _ -> } else viewModel::updateProjectSettings,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectSPenBarrelAction = viewModel::setSPenBarrelAction,
            onSelectSPenDoubleTapAction = viewModel::setSPenDoubleTapAction,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onToggleOneHandedMode = viewModel::setOneHandedMode,
            onSelectHandednessMode = viewModel::setHandednessMode,
            onBack = { viewModel.setShowSettingsScreen(false) },
            onStartCalibration = if (state.isReadOnly) null else viewModel::startCalibrationFromSettings,
            onSaveAsGlobalDefaults = viewModel::saveProjectSettingsAsGlobalDefaults,
            onLoadGlobalDefaults = if (state.isReadOnly) null else viewModel::resetProjectSettingsToGlobalDefaults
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
        if (project.rooms.isEmpty()) null
        else {
            val totalSqM = project.rooms.sumOf { GeometryEngine.polygonAreaSqM(it.polygonMm) }
            GeometryEngine.formatArea(totalSqM, project.settings.unitSystem, project.settings.dimensionDecimals)
        }
    }
    val isSelectionLocked = remember(project, state.selectedTargets) {
        viewModel.isSelectionFullyLocked(project, state.selectedTargets)
    }
    val isCanvasEmpty = remember(
        project.walls.size,
        project.rooms.size,
        project.furniture.size,
        project.freehandNotes.size,
        project.labels.size,
        project.dimensions.size
    ) {
        project.walls.isEmpty() &&
            project.rooms.isEmpty() &&
            project.furniture.isEmpty() &&
            project.freehandNotes.isEmpty() &&
            project.labels.isEmpty() &&
            project.dimensions.isEmpty()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Tablet & landscape phones get docked left tool rail + right contextual side panel
        val isWideLayout = maxWidth >= 720.dp || (maxWidth > maxHeight && maxWidth >= 600.dp)
        val hasDockedRightPanel = isWideLayout && !state.is3DMode && (
            state.showVersionHistory ||
                state.showFurnitureLibrary ||
                state.showSummaryPanel ||
                (!state.isReadOnly && state.selectedTargets.isNotEmpty())
            )

        Row(modifier = Modifier.fillMaxSize()) {
            // 1. Left Tool Rail (Tablet & Landscape only)
            if (isWideLayout && !state.isReadOnly && !state.is3DMode) {
                EditorLeftToolRail(
                    activeTool = state.activeTool,
                    isFurnitureLibraryOpen = state.showFurnitureLibrary,
                    isVersionHistoryOpen = state.showVersionHistory,
                    isStylusPanMode = state.isStylusPanMode,
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    onSelectTool = { tool ->
                        haptics(PlanHaptic.TICK)
                        viewModel.selectTool(tool)
                    },
                    onOpenFurnitureLibrary = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowFurnitureLibrary(!state.showFurnitureLibrary)
                    },
                    onToggleVersionHistory = {
                        haptics(PlanHaptic.TICK)
                        viewModel.setShowVersionHistory(!state.showVersionHistory)
                    },
                    onToggleStylusPanMode = {
                        haptics(PlanHaptic.TICK)
                        viewModel.toggleStylusPanMode()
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
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    FloorPlanCanvas(
                        project = project,
                        camera = camera,
                        activeTool = if (state.isReadOnly) EditorTool.SELECT else state.activeTool,
                        selectedTargets = if (state.isReadOnly) emptySet() else state.selectedTargets,
                        isMultiSelectMode = if (state.isReadOnly) false else state.isMultiSelectMode,
                        activeGuides = state.activeGuides,
                        sPenOnlyMode = state.sPenOnlyMode,
                        isStylusPanMode = state.isStylusPanMode,
                        sPenBarrelAction = state.sPenBarrelAction,
                        dimensionAnchorMm = state.dimensionAnchorMm,
                        calibrationPoint1Mm = state.calibrationPoint1Mm,
                        pendingCalibrationPrompt = state.pendingCalibrationPrompt,
                        wallMorphAnimation = state.wallMorphAnimation,
                        scaleBarBottomOffsetDp = when {
                            isWideLayout -> 26f
                            state.oneHandedMode && !state.isReadOnly -> 152f
                            else -> 104f
                        },
                        onCameraChange = { camera = it },
                        onCanvasSizeMeasured = { canvasSize = it },
                        onStylusActivity = viewModel::onStylusActivity,
                        onSPenBarrelClick = {
                            haptics(PlanHaptic.TICK)
                            viewModel.onSPenBarrelButtonClicked()
                        },
                        onSPenDoubleTap = {
                            haptics(PlanHaptic.SNAP)
                            viewModel.onSPenDoubleTap()
                        },
                        onHoverSnapMagnet = {
                            haptics(PlanHaptic.SNAP)
                        },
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
                            if (!state.isReadOnly) {
                                val hit = viewModel.selectAt(pt, tol)
                                if (hit != null) haptics(PlanHaptic.TICK)
                                hit
                            } else {
                                null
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
                        onDragWallBody = { id, d, tol -> if (!state.isReadOnly) viewModel.dragWallBody(id, d, tol) },
                        onSlideOpening = { id, pt -> if (!state.isReadOnly) viewModel.slideOpeningAlongWall(id, pt) },
                        onDragFurnitureTo = { id, pt, tol -> if (!state.isReadOnly) viewModel.dragFurnitureTo(id, pt, tol) },
                        onResizeFurniture = { id, pt -> if (!state.isReadOnly) viewModel.resizeFurnitureWithHandle(id, pt) },
                        onRotateFurniture = { id, pt -> if (!state.isReadOnly) viewModel.rotateFurnitureWithHandle(id, pt) },
                        onDragLabel = { id, pt -> if (!state.isReadOnly) viewModel.dragLabel(id, pt) },
                        onDragSelectedGroup = { d -> if (!state.isReadOnly) viewModel.dragSelectedGroup(d) },
                        onEndDrag = viewModel::endDragMutation,
                        modifier = Modifier.fillMaxSize()
                    )

                    EmptyCanvasGuideOverlay(
                        visible = isCanvasEmpty &&
                            !state.showFirstLaunchHints &&
                            !state.isReadOnly &&
                            state.activeTool != EditorTool.CALIBRATE,
                        onStartWallTool = {
                            haptics(PlanHaptic.TICK)
                            viewModel.selectTool(EditorTool.WALL)
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                EditorTopHud(
                    projectName = project.name,
                    saveStatus = state.saveStatus,
                    syncStatus = syncStatus,
                    isReadOnly = state.isReadOnly,
                    is3DMode = state.is3DMode,
                    totalAreaLabel = totalAreaLabel,
                    sPenOnlyMode = state.sPenOnlyMode,
                    isStylusPanMode = state.isStylusPanMode,
                    isPalmRejectionActive = state.isPalmRejectionActive,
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
                    onTriggerSync = viewModel::triggerSync,
                    onToggle3DMode = {
                        haptics(PlanHaptic.CONFIRM)
                        viewModel.toggle3DMode()
                    },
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
                    onToggleSPenOnly = {
                        haptics(PlanHaptic.TICK)
                        viewModel.toggleSPenOnlyMode()
                    },
                    onToggleStylusPan = {
                        haptics(PlanHaptic.TICK)
                        viewModel.toggleStylusPanMode()
                    },
                    onRecenterView = animateRecenter,
                    onOpenExport = { viewModel.setShowExportScreen(true) },
                    onOpenSettings = { viewModel.setShowSettingsScreen(true) },
                    onCycleTheme = {
                        haptics(PlanHaptic.TICK)
                        viewModel.cycleThemeMode()
                    },
                    onOpenHints = viewModel::openFirstLaunchHints,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                if (!state.is3DMode) {
                    FirstLaunchHintsCard(
                        visible = state.showFirstLaunchHints,
                        onDismiss = viewModel::dismissFirstLaunchHints,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 74.dp)
                    )
                }

                // Contextual 2D mode instruction pills
                val modeTopPadding = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)

                if (!state.is3DMode) {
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
                        state.activeTool == EditorTool.DOOR && !state.showFirstLaunchHints -> {
                            ActiveModeInstructionPill(
                                text = "Door: Tap any wall to place, then drag to slide",
                                actionLabel = "Done",
                                isAccentWarm = false,
                                onAction = { viewModel.selectTool(EditorTool.SELECT) },
                                modifier = modeTopPadding
                            )
                        }
                        state.activeTool == EditorTool.WINDOW && !state.showFirstLaunchHints -> {
                            ActiveModeInstructionPill(
                                text = "Window: Tap any wall to place, then drag to slide",
                                actionLabel = "Done",
                                isAccentWarm = false,
                                onAction = { viewModel.selectTool(EditorTool.SELECT) },
                                modifier = modeTopPadding
                            )
                        }
                        else -> {
                            androidx.compose.animation.AnimatedVisibility(
                                visible = state.infoBannerMessage != null && !state.showFirstLaunchHints,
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
                    }
                }

                // Bottom overlays:
                // - Wide/tablet layout: only toast + SelectActionBar (tools are on left rail, inspector is on right panel)
                // - Phone portrait layout: full thumb-reachable bottom dock (+ optional one-handed quick bar)
                if (!state.isReadOnly && !state.is3DMode) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .let { if (isWideLayout) it.navigationBarsPadding().padding(bottom = 12.dp) else it },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WallUndoToastBanner(
                            conversion = state.activeWallUndoConversion,
                            onUndoToFreehand = { conv ->
                                haptics(PlanHaptic.TICK)
                                viewModel.restoreWallAsFreehandNote(conv)
                            },
                            onDismiss = viewModel::dismissWallUndoToast
                        )

                        if (!isWideLayout) {
                            AnimatedVisibility(
                                visible = state.selectedTargets.isNotEmpty(),
                                enter = slideInVertically(
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                                ) { it / 2 } + fadeIn(),
                                exit = slideOutVertically { it / 2 } + fadeOut()
                            ) {
                                SelectionInspectorCard(
                                    project = project,
                                    selectedTargets = state.selectedTargets,
                                    isSelectionLocked = isSelectionLocked,
                                    onUpdateWall = { id, n, l, t, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateWallProperties(id, n, l, t, c)
                                    },
                                    onUpdateOpening = { id, w, h, s ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateOpeningProperties(id, w, h, s)
                                    },
                                    onFlipDoorSwing = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorSwingSide(id)
                                    },
                                    onFlipDoorHinge = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorHingeSide(id)
                                    },
                                    onUpdateFurniture = { id, n, w, d, r, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateFurnitureProperties(id, n, w, d, r, c)
                                    },
                                    onRotateFurnitureBy = { id, deg ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.rotateFurnitureBy(id, deg)
                                    },
                                    onUpdateRoom = { id, n, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateRoomProperties(id, n, c)
                                    },
                                    onUpdateLabel = { id, t, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateLabelProperties(id, t, c)
                                    },
                                    onUpdateDimensionColor = viewModel::updateDimensionColor,
                                    onToggleLock = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.toggleLockSelected()
                                    },
                                    onDuplicateSelected = {
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.duplicateSelected()
                                    },
                                    onAlignSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.alignSelected(it)
                                    },
                                    onDistributeSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.distributeSelected(it)
                                    },
                                    onDeleteSelected = {
                                        haptics(PlanHaptic.WARNING)
                                        viewModel.deleteSelectedItems()
                                    },
                                    onClose = viewModel::clearSelection,
                                    isSidePanel = false
                                )
                            }
                        }

                        if (state.activeTool == EditorTool.SELECT || state.selectedTargets.isNotEmpty()) {
                            SelectActionBar(
                                selectedCount = state.selectedTargets.size,
                                isMultiSelectMode = state.isMultiSelectMode,
                                isSelectionLocked = isSelectionLocked,
                                hasClipboard = state.hasClipboard,
                                onToggleMultiSelect = {
                                    haptics(PlanHaptic.TICK)
                                    viewModel.toggleMultiSelectMode()
                                },
                                onCopy = {
                                    haptics(PlanHaptic.TICK)
                                    viewModel.copySelected()
                                },
                                onPaste = {
                                    haptics(PlanHaptic.CONFIRM)
                                    viewModel.pasteClipboard()
                                },
                                onDuplicate = {
                                    haptics(PlanHaptic.CONFIRM)
                                    viewModel.duplicateSelected()
                                },
                                onToggleLock = {
                                    haptics(PlanHaptic.TICK)
                                    viewModel.toggleLockSelected()
                                },
                                onAlign = {
                                    haptics(PlanHaptic.SNAP)
                                    viewModel.alignSelected(it)
                                },
                                onDistribute = {
                                    haptics(PlanHaptic.SNAP)
                                    viewModel.distributeSelected(it)
                                },
                                onDelete = {
                                    haptics(PlanHaptic.WARNING)
                                    viewModel.deleteSelectedItems()
                                }
                            )
                        }

                        if (!isWideLayout) {
                            if (state.oneHandedMode && state.selectedTargets.isEmpty()) {
                                PhoneOneHandedQuickBar(
                                    handedness = state.handednessMode,
                                    isStylusPanMode = state.isStylusPanMode,
                                    is3DMode = state.is3DMode,
                                    totalAreaLabel = totalAreaLabel,
                                    onToggleStylusPan = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.toggleStylusPanMode()
                                    },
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
                                isFurnitureLibraryOpen = state.showFurnitureLibrary,
                                canUndo = state.canUndo,
                                canRedo = state.canRedo,
                                onSelectTool = { tool ->
                                    haptics(PlanHaptic.TICK)
                                    viewModel.selectTool(tool)
                                },
                                onOpenFurnitureLibrary = {
                                    haptics(PlanHaptic.TICK)
                                    viewModel.setShowFurnitureLibrary(true)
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
                        .width(336.dp)
                        .testTag("editor_right_side_panel")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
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
                            state.selectedTargets.isNotEmpty() && !state.isReadOnly -> {
                                SelectionInspectorCard(
                                    project = project,
                                    selectedTargets = state.selectedTargets,
                                    isSelectionLocked = isSelectionLocked,
                                    onUpdateWall = { id, n, l, t, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateWallProperties(id, n, l, t, c)
                                    },
                                    onUpdateOpening = { id, w, h, s ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateOpeningProperties(id, w, h, s)
                                    },
                                    onFlipDoorSwing = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorSwingSide(id)
                                    },
                                    onFlipDoorHinge = { id ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.flipDoorHingeSide(id)
                                    },
                                    onUpdateFurniture = { id, n, w, d, r, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateFurnitureProperties(id, n, w, d, r, c)
                                    },
                                    onRotateFurnitureBy = { id, deg ->
                                        haptics(PlanHaptic.TICK)
                                        viewModel.rotateFurnitureBy(id, deg)
                                    },
                                    onUpdateRoom = { id, n, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateRoomProperties(id, n, c)
                                    },
                                    onUpdateLabel = { id, t, c ->
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.updateLabelProperties(id, t, c)
                                    },
                                    onUpdateDimensionColor = viewModel::updateDimensionColor,
                                    onToggleLock = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.toggleLockSelected()
                                    },
                                    onDuplicateSelected = {
                                        haptics(PlanHaptic.CONFIRM)
                                        viewModel.duplicateSelected()
                                    },
                                    onAlignSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.alignSelected(it)
                                    },
                                    onDistributeSelected = {
                                        haptics(PlanHaptic.SNAP)
                                        viewModel.distributeSelected(it)
                                    },
                                    onDeleteSelected = {
                                        haptics(PlanHaptic.WARNING)
                                        viewModel.deleteSelectedItems()
                                    },
                                    onClose = viewModel::clearSelection,
                                    isSidePanel = true,
                                    modifier = Modifier.fillMaxSize()
                                )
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

    state.pendingRoomPrompt?.let { pending ->
        RoomCreationDialog(
            pending = pending,
            settings = project.settings,
            onDismiss = viewModel::dismissRoomPrompt,
            onConfirm = { name, color ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.confirmCreateRoom(name, color)
            }
        )
    }

    if (state.pendingLabelPrompt != null) {
        LabelCreationDialog(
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
}
