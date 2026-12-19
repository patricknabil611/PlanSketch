package com.example.ui.editor

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.geometry.GeometryEngine
import com.example.geometry.HeightValidationEngine
import com.example.geometry.ObjectSnapEngine
import com.example.geometry.RoomDimensionAxis
import com.example.geometry.RoomResizeEngine
import com.example.geometry.RoomResizeResult
import com.example.geometry.RectMm
import com.example.model.AlignOption
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.model.CollaboratorRole
import com.example.model.DimensionLine
import com.example.model.DistributeOption
import com.example.model.EditorTool
import com.example.model.SyncIndicatorState
import com.example.model.FreehandNote
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.FurnitureLibraryTab
import com.example.model.HandednessMode
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.ProjectVersion
import androidx.compose.ui.geometry.Offset
import com.example.model.Room
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.ThemeMode
import com.example.model.Wall
import com.example.model.WallOpening
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private data class ClipboardPayload(
    val walls: List<Wall> = emptyList(),
    val openings: List<WallOpening> = emptyList(),
    val furniture: List<FurnitureItem> = emptyList(),
    val labels: List<PlanLabel> = emptyList(),
    val freehandNotes: List<FreehandNote> = emptyList(),
    val dimensions: List<DimensionLine> = emptyList()
) {
    val totalCount: Int
        get() = walls.size + openings.size + furniture.size + labels.size + freehandNotes.size + dimensions.size
}

class EditorViewModel(
    private val projectId: String,
    private val projectRepository: ProjectRepository,
    private val prefsRepository: AppPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = prefsRepository.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val syncStatus: StateFlow<SyncIndicatorState> = projectRepository.syncStatus

    val versionHistory: StateFlow<List<ProjectVersion>> = projectRepository.observeVersionHistory(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private var autosaveJob: Job? = null
    private var bannerClearJob: Job? = null
    private var morphClearJob: Job? = null
    private var lastEraseActionId: String? = null
    private var activeDragSnapshotTaken = false
    private var toolBeforeCalibration: EditorTool = EditorTool.WALL
    private var clipboard: ClipboardPayload? = null
    private var pasteCascadeCount = 0
    private var lastTapCyclePointMm: PointMm? = null
    private var lastTapCycleHits: List<SelectionTarget> = emptyList()
    private val saveGeneration = AtomicLong(0L)
    @Volatile
    private var hasUnsavedChanges = false
    private val persistMutex = Mutex()
    private val emergencySaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        viewModelScope.launch {
            val loaded = projectRepository.getProject(projectId)
            val user = projectRepository.activeUser.value
            val role = if (loaded != null && user != null) {
                loaded.roleFor(user.uid, user.emailLower)
            } else {
                CollaboratorRole.OWNER
            }
            val readOnly = role == CollaboratorRole.VIEWER
            _uiState.update {
                it.copy(
                    isLoading = false,
                    projectUnavailable = loaded == null,
                    project = loaded,
                    activeTool = if (readOnly) EditorTool.SELECT else it.activeTool,
                    showFirstLaunchHints = false,
                    userRole = role,
                    isReadOnly = readOnly
                )
            }
        }
        // Live real-time updates from Cloud Firestore / Room merged per-object via LWW
        viewModelScope.launch {
            projectRepository.observeProject(projectId).collect { incoming ->
                if (incoming == null) {
                    _uiState.update { state ->
                        if (state.project != null) {
                            state.copy(
                                isLoading = false,
                                projectUnavailable = true,
                                project = null,
                                selectedTargets = emptySet(),
                                activeGuides = emptyList()
                            )
                        } else {
                            state
                        }
                    }
                    return@collect
                }
                if (activeDragSnapshotTaken || hasUnsavedChanges || _uiState.value.saveStatus == SaveStatus.SAVING) return@collect
                val user = projectRepository.activeUser.value
                val role = if (user != null) incoming.roleFor(user.uid, user.emailLower) else CollaboratorRole.OWNER
                val readOnly = role == CollaboratorRole.VIEWER
                _uiState.update { state ->
                    if (hasUnsavedChanges || state.saveStatus == SaveStatus.SAVING) return@update state
                    state.copy(
                        isLoading = false,
                        projectUnavailable = false,
                        project = incoming,
                        userRole = role,
                        isReadOnly = readOnly,
                        activeTool = if (readOnly) EditorTool.SELECT else state.activeTool,
                        selectedTargets = if (readOnly) emptySet() else state.selectedTargets
                    )
                }
            }
        }
        viewModelScope.launch {
            prefsRepository.hapticsEnabled.collect { enabled ->
                _uiState.update { it.copy(hapticsEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefsRepository.oneHandedMode.collect { enabled ->
                _uiState.update { it.copy(oneHandedMode = enabled) }
            }
        }
        viewModelScope.launch {
            prefsRepository.handednessMode.collect { mode ->
                _uiState.update { it.copy(handednessMode = mode) }
            }
        }
        viewModelScope.launch {
            prefsRepository.furnitureLibraryTab.collect { tab ->
                _uiState.update { it.copy(selectedFurnitureTab = tab) }
            }
        }
        viewModelScope.launch {
            prefsRepository.recentColors.collect { colors ->
                _uiState.update { it.copy(recentColors = colors) }
            }
        }
    }

    fun triggerSync() {
        projectRepository.triggerSync()
    }

    fun selectTool(tool: EditorTool) {
        if (_uiState.value.isReadOnly && tool != EditorTool.SELECT) {
            showTransientBanner("View-only access: ask the owner for Editor permissions")
            return
        }
        lastTapCyclePointMm = null
        lastTapCycleHits = emptyList()
        _uiState.update { state ->
            state.copy(
                activeTool = tool,
                selectedTargets = if (tool == EditorTool.SELECT) state.selectedTargets else emptySet(),
                isMultiSelectMode = if (tool == EditorTool.SELECT) state.isMultiSelectMode else false,
                activeGuides = emptyList(),
                dimensionAnchorMm = null,
                calibrationPoint1Mm = null,
                pendingCalibrationPrompt = null,
                showOptionsPanel = if (tool == EditorTool.SELECT) state.showOptionsPanel else false
            )
        }
    }

    fun toggleMultiSelectMode() {
        _uiState.update { state ->
            val next = !state.isMultiSelectMode
            state.copy(
                activeTool = EditorTool.SELECT,
                isMultiSelectMode = next
            )
        }
        showTransientBanner(
            if (_uiState.value.isMultiSelectMode) "Multi-select ON: tap items or drag a selection box"
            else "Multi-select OFF"
        )
    }

    fun setShowFurnitureLibrary(show: Boolean) {
        _uiState.update {
            it.copy(
                showFurnitureLibrary = show,
                showSummaryPanel = false,
                showVersionHistory = false,
                showOptionsPanel = if (show) false else it.showOptionsPanel
            )
        }
    }

    fun selectFurnitureLibraryTab(tab: FurnitureLibraryTab) {
        _uiState.update { it.copy(selectedFurnitureTab = tab) }
        viewModelScope.launch {
            prefsRepository.setFurnitureLibraryTab(tab)
        }
    }

    fun setShowSummaryPanel(show: Boolean) {
        _uiState.update {
            it.copy(
                showSummaryPanel = show,
                showFurnitureLibrary = false,
                showVersionHistory = false,
                showOptionsPanel = if (show) false else it.showOptionsPanel
            )
        }
    }

    fun setShowVersionHistory(show: Boolean) {
        if (show) flushSave()
        _uiState.update {
            it.copy(
                showVersionHistory = show,
                showFurnitureLibrary = false,
                showSummaryPanel = false,
                showOptionsPanel = if (show) false else it.showOptionsPanel
            )
        }
    }

    fun restoreVersion(versionId: Long) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: cannot restore versions")
            return
        }
        val current = _uiState.value.project ?: return
        viewModelScope.launch {
            pushUndoSnapshot(current)
            val restored = projectRepository.restoreVersion(projectId, versionId)
            if (restored != null) {
                _uiState.update {
                    it.copy(
                        project = restored,
                        selectedTargets = emptySet(),
                        activeGuides = emptyList(),
                        saveStatus = SaveStatus.SAVED,
                        showVersionHistory = false
                    )
                }
                showTransientBanner("Restored floor plan version")
            } else {
                showTransientBanner("Could not restore selected version")
            }
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(hapticsEnabled = enabled) }
        viewModelScope.launch { prefsRepository.setHapticsEnabled(enabled) }
    }

    fun setOneHandedMode(enabled: Boolean) {
        _uiState.update { it.copy(oneHandedMode = enabled) }
        viewModelScope.launch { prefsRepository.setOneHandedMode(enabled) }
    }

    fun setHandednessMode(mode: HandednessMode) {
        _uiState.update { it.copy(handednessMode = mode) }
        viewModelScope.launch { prefsRepository.setHandednessMode(mode) }
    }

    fun setShowSettingsScreen(show: Boolean) {
        _uiState.update { it.copy(showSettingsScreen = show, showExportScreen = false) }
    }

    fun setShowExportScreen(show: Boolean) {
        if (show) flushSave()
        _uiState.update {
            it.copy(
                showExportScreen = show,
                showSettingsScreen = false,
                showFurnitureLibrary = false,
                showSummaryPanel = false,
                showVersionHistory = false
            )
        }
    }

    fun set3DMode(enabled: Boolean) {
        if (enabled) flushSave()
        _uiState.update {
            it.copy(
                is3DMode = enabled,
                showFurnitureLibrary = false,
                showSummaryPanel = false,
                showVersionHistory = false,
                showOptionsPanel = if (enabled) false else it.showOptionsPanel,
                selectedTargets = if (enabled) emptySet() else it.selectedTargets,
                activeGuides = emptyList()
            )
        }
    }

    fun toggle3DMode() {
        set3DMode(!_uiState.value.is3DMode)
    }

    fun openFirstLaunchHints() {
        _uiState.update { it.copy(showFirstLaunchHints = true) }
    }

    fun dismissFirstLaunchHints() {
        _uiState.update { it.copy(showFirstLaunchHints = false) }
        viewModelScope.launch { prefsRepository.setHintsDismissed(true) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun cycleThemeMode() {
        val next = when (themeMode.value) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        setThemeMode(next)
    }

    // -------------------------------------------------------------------------
    // Board Background & Figure Colour Controls
    // -------------------------------------------------------------------------

    fun setShowDrawingColorPicker(show: Boolean) {
        _uiState.update {
            it.copy(
                showDrawingColorPicker = show,
                showBoardBackgroundPicker = if (show) false else it.showBoardBackgroundPicker
            )
        }
    }

    fun setShowBoardBackgroundPicker(show: Boolean) {
        _uiState.update {
            it.copy(
                showBoardBackgroundPicker = show,
                showDrawingColorPicker = if (show) false else it.showDrawingColorPicker
            )
        }
    }

    fun setActiveDrawColor(colorArgb: Long?) {
        val opaque = colorArgb?.let { ArchitecturalPalette.opaqueOf(it) }
        _uiState.update { it.copy(activeDrawColorArgb = opaque) }
        if (opaque != null) {
            recordRecentColor(opaque)
        }
    }

    fun recordRecentColor(colorArgb: Long) {
        val opaque = ArchitecturalPalette.opaqueOf(colorArgb)
        _uiState.update { state ->
            val updated = (listOf(opaque) + state.recentColors.filterNot { it == opaque }).take(8)
            state.copy(recentColors = updated)
        }
        viewModelScope.launch {
            prefsRepository.addRecentColor(opaque)
        }
    }

    fun setBoardBackground(preset: BoardBackgroundPreset, customColorArgb: Long? = null) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val resolvedColor = when {
            preset == BoardBackgroundPreset.CUSTOM && customColorArgb != null ->
                ArchitecturalPalette.opaqueOf(customColorArgb)
            preset == BoardBackgroundPreset.CUSTOM ->
                project.settings.boardBackgroundColorArgb
            else -> preset.defaultColorArgb
        }
        if (project.settings.boardBackgroundPreset == preset &&
            project.settings.boardBackgroundColorArgb == resolvedColor
        ) {
            return
        }
        mutateProject { current ->
            current.copy(
                settings = current.settings.copy(
                    boardBackgroundPreset = preset,
                    boardBackgroundColorArgb = resolvedColor
                )
            )
        }
        if (preset == BoardBackgroundPreset.CUSTOM && customColorArgb != null) {
            recordRecentColor(resolvedColor)
        }
    }

    fun recolorSelectedTargets(colorArgb: Long, fillOpacity: Float? = null) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return
        if (isSelectionFullyLocked(project, targets)) {
            showTransientBanner("Selection is locked — unlock first to edit")
            return
        }
        val opaque = ArchitecturalPalette.opaqueOf(colorArgb)
        mutateProject { current ->
            current.copy(
                walls = current.walls.map { w ->
                    if (SelectionTarget.WallTarget(w.id) in targets && !w.isLocked) {
                        w.copy(colorArgb = opaque)
                    } else w
                },
                openings = current.openings.map { op ->
                    if (SelectionTarget.OpeningTarget(op.id) in targets && !op.isLocked) {
                        op.copy(colorArgb = opaque)
                    } else op
                },
                furniture = current.furniture.map { f ->
                    if (SelectionTarget.FurnitureTarget(f.id) in targets && !f.isLocked) {
                        f.copy(
                            colorArgb = opaque,
                            fillOpacity = fillOpacity?.coerceIn(0.05f, 1f) ?: f.fillOpacity
                        )
                    } else f
                },
                rooms = current.rooms.map { r ->
                    if (SelectionTarget.RoomTarget(r.id) in targets && !r.isLocked) {
                        val alpha = fillOpacity?.coerceIn(0.05f, 1f)
                            ?: ArchitecturalPalette.opacityOf(r.colorArgb).coerceIn(0.05f, 1f)
                        r.copy(colorArgb = ArchitecturalPalette.withOpacity(opaque, alpha))
                    } else r
                },
                labels = current.labels.map { l ->
                    if (SelectionTarget.LabelTarget(l.id) in targets && !l.isLocked) {
                        l.copy(colorArgb = opaque)
                    } else l
                },
                freehandNotes = current.freehandNotes.map { n ->
                    if (SelectionTarget.NoteTarget(n.id) in targets && !n.isLocked) {
                        n.copy(colorArgb = opaque)
                    } else n
                },
                dimensions = current.dimensions.map { d ->
                    if (SelectionTarget.DimensionTarget(d.id) in targets && !d.isLocked) {
                        d.copy(colorArgb = opaque)
                    } else d
                }
            )
        }
        recordRecentColor(opaque)
    }

    fun applyColorToAllOfType(
        target: SelectionTarget,
        colorArgb: Long,
        fillOpacity: Float? = null
    ) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val opaque = ArchitecturalPalette.opaqueOf(colorArgb)
        val bannerLabel: String = when (target) {
            is SelectionTarget.WallTarget -> {
                mutateProject { current ->
                    current.copy(walls = current.walls.map { if (it.isLocked) it else it.copy(colorArgb = opaque) })
                }
                "Applied colour to all walls"
            }
            is SelectionTarget.OpeningTarget -> {
                val kind = project.openings.firstOrNull { it.id == target.openingId }?.kind ?: return
                mutateProject { current ->
                    current.copy(
                        openings = current.openings.map { op ->
                            if (op.kind == kind && !op.isLocked) op.copy(colorArgb = opaque) else op
                        }
                    )
                }
                "Applied colour to all ${kind.displayName.lowercase()}s"
            }
            is SelectionTarget.FurnitureTarget -> {
                mutateProject { current ->
                    current.copy(
                        furniture = current.furniture.map { f ->
                            if (f.isLocked) f else f.copy(
                                colorArgb = opaque,
                                fillOpacity = fillOpacity?.coerceIn(0.05f, 1f) ?: f.fillOpacity
                            )
                        }
                    )
                }
                "Applied colour to all furniture"
            }
            is SelectionTarget.RoomTarget -> {
                val alpha = fillOpacity?.coerceIn(0.05f, 1f)
                    ?: ArchitecturalPalette.opacityOf(colorArgb).takeIf { it in 0.05f..0.99f }
                    ?: ArchitecturalPalette.DEFAULT_ROOM_FILL_OPACITY
                val roomArgb = ArchitecturalPalette.withOpacity(opaque, alpha)
                mutateProject { current ->
                    current.copy(rooms = current.rooms.map { if (it.isLocked) it else it.copy(colorArgb = roomArgb) })
                }
                "Applied floor colour to all rooms"
            }
            is SelectionTarget.LabelTarget -> {
                mutateProject { current ->
                    current.copy(labels = current.labels.map { if (it.isLocked) it else it.copy(colorArgb = opaque) })
                }
                "Applied colour to all labels"
            }
            is SelectionTarget.NoteTarget -> {
                mutateProject { current ->
                    current.copy(freehandNotes = current.freehandNotes.map { if (it.isLocked) it else it.copy(colorArgb = opaque) })
                }
                "Applied colour to all freehand lines"
            }
            is SelectionTarget.DimensionTarget -> {
                mutateProject { current ->
                    current.copy(dimensions = current.dimensions.map { if (it.isLocked) it else it.copy(colorArgb = opaque) })
                }
                "Applied colour to all dimensions"
            }
        }
        recordRecentColor(opaque)
        showTransientBanner(bannerLabel)
    }

    fun resetSelectedColorsToDefault() {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return
        if (isSelectionFullyLocked(project, targets)) {
            showTransientBanner("Selection is locked — unlock first to edit")
            return
        }
        mutateProject { current ->
            current.copy(
                walls = current.walls.map { w ->
                    if (SelectionTarget.WallTarget(w.id) in targets && !w.isLocked) {
                        w.copy(colorArgb = ArchitecturalPalette.WALL_SLATE)
                    } else w
                },
                openings = current.openings.map { op ->
                    if (SelectionTarget.OpeningTarget(op.id) in targets && !op.isLocked) {
                        op.copy(colorArgb = null)
                    } else op
                },
                furniture = current.furniture.map { f ->
                    if (SelectionTarget.FurnitureTarget(f.id) in targets && !f.isLocked) {
                        f.copy(
                            colorArgb = f.category.defaultColorArgb,
                            fillOpacity = ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY
                        )
                    } else f
                },
                rooms = current.rooms.map { r ->
                    if (SelectionTarget.RoomTarget(r.id) in targets && !r.isLocked) {
                        r.copy(colorArgb = ArchitecturalPalette.FLOOR_OAK)
                    } else r
                },
                labels = current.labels.map { l ->
                    if (SelectionTarget.LabelTarget(l.id) in targets && !l.isLocked) {
                        l.copy(colorArgb = ArchitecturalPalette.WALL_SLATE)
                    } else l
                },
                freehandNotes = current.freehandNotes.map { n ->
                    if (SelectionTarget.NoteTarget(n.id) in targets && !n.isLocked) {
                        n.copy(colorArgb = ArchitecturalPalette.NOTE_TERRACOTTA)
                    } else n
                },
                dimensions = current.dimensions.map { d ->
                    if (SelectionTarget.DimensionTarget(d.id) in targets && !d.isLocked) {
                        d.copy(colorArgb = ArchitecturalPalette.WALL_COBALT)
                    } else d
                }
            )
        }
        showTransientBanner("Reset to default colour")
    }

    // -------------------------------------------------------------------------
    // Door & Window Tools
    // -------------------------------------------------------------------------

    fun placeOpeningOnWallAt(kind: OpeningKind, tapPointMm: PointMm, hitToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val wall = GeometryEngine.hitTestWall(tapPointMm, project.walls, hitToleranceMm * 1.6)
        if (wall == null) {
            showTransientBanner("Tap directly on a wall to place a ${kind.displayName.lowercase()}")
            return
        }
        val defaultWidth = if (kind == OpeningKind.DOOR) 900.0 else 1200.0
        val effectiveW = defaultWidth.coerceAtMost(wall.lengthMm * 0.92).coerceAtLeast(300.0)
        val offsetMm = ObjectSnapEngine.projectOffsetAlongWall(
            pointMm = tapPointMm,
            wall = wall,
            widthMm = effectiveW,
            snapStepMm = project.settings.snapStep.stepMm
        )
        val defaults = project.settings.defaultHeights
        val wallHeightMm = HeightValidationEngine.resolveWallEffectiveHeightMm(wall, project.rooms, project.settings)
        val rawHeight = if (kind == OpeningKind.DOOR) defaults.doorHeightMm else defaults.windowHeightMm
        val rawElev = if (kind == OpeningKind.DOOR) defaults.doorElevationMm else defaults.windowElevationMm
        val safeElev = rawElev.coerceIn(0.0, (wallHeightMm - 100.0).coerceAtLeast(0.0))
        val safeHeight = rawHeight.coerceIn(100.0, (wallHeightMm - safeElev).coerceAtLeast(100.0))
        val opening = WallOpening(
            wallId = wall.id,
            kind = kind,
            offsetAlongWallMm = offsetMm,
            widthMm = effectiveW,
            heightMm = safeHeight,
            sillHeightMm = safeElev,
            colorArgb = _uiState.value.activeDrawColorArgb
        )
        mutateProject { current ->
            current.copy(openings = current.openings + opening)
        }
        _uiState.update {
            it.copy(
                activeTool = EditorTool.SELECT,
                selectedTargets = setOf(SelectionTarget.OpeningTarget(opening.id))
            )
        }
    }

    fun slideOpeningAlongWall(
        openingId: String,
        pointerMm: PointMm,
        wallSwitchToleranceMm: Double = 240.0
    ) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val opening = project.openings.firstOrNull { it.id == openingId } ?: return
        if (opening.isLocked) {
            showTransientBanner("Opening is locked")
            return
        }
        val currentWall = project.walls.firstOrNull { it.id == opening.wallId } ?: return
        val distToCurrent = GeometryEngine.distancePointToSegmentMm(
            pointerMm,
            currentWall.startMm,
            currentWall.endMm
        )

        // Check if dragged onto another unlocked wall to re-host the door/window
        var targetWall = currentWall
        var bestOtherDist = Double.POSITIVE_INFINITY
        for (candidate in project.walls) {
            if (candidate.id == currentWall.id) continue
            if (candidate.isLocked) continue
            if (candidate.lengthMm < 300.0) continue
            val d = GeometryEngine.distancePointToSegmentMm(pointerMm, candidate.startMm, candidate.endMm)
            val threshold = maxOf(candidate.thicknessMm * 0.5, 60.0) + wallSwitchToleranceMm
            if (d <= threshold && d + 20.0 < distToCurrent && d < bestOtherDist) {
                bestOtherDist = d
                targetWall = candidate
            }
        }

        val maxW = maxOf(100.0, targetWall.lengthMm * 0.95)
        val clampedWidth = opening.widthMm.coerceAtMost(maxW).coerceAtLeast(minOf(300.0, maxW))
        val newOffset = ObjectSnapEngine.projectOffsetAlongWall(
            pointMm = pointerMm,
            wall = targetWall,
            widthMm = clampedWidth,
            snapStepMm = project.settings.snapStep.stepMm
        )
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    openings = p.openings.map {
                        if (it.id == openingId) {
                            it.copy(
                                wallId = targetWall.id,
                                widthMm = clampedWidth,
                                offsetAlongWallMm = newOffset
                            )
                        } else it
                    }
                ),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun updateOpeningProperties(
        openingId: String,
        widthMm: Double,
        heightMm: Double,
        sillHeightMm: Double,
        colorArgb: Long? = null,
        updateColor: Boolean = false
    ): String? {
        if (_uiState.value.isReadOnly) {
            val msg = "View-only access: editing disabled"
            showTransientBanner(msg)
            return msg
        }
        val project = _uiState.value.project ?: return null
        val existing = project.openings.firstOrNull { it.id == openingId } ?: return null
        if (existing.isLocked) {
            val msg = "Opening is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        val widthErr = HeightValidationEngine.validatePositiveDimension(widthMm, "Width")
        if (widthErr != null) {
            showTransientBanner(widthErr)
            return widthErr
        }
        val hostWall = project.walls.firstOrNull { it.id == existing.wallId }
        val maxWallHeightMm = if (hostWall != null) {
            HeightValidationEngine.resolveWallEffectiveHeightMm(hostWall, project.rooms, project.settings)
        } else {
            project.settings.defaultHeights.ceilingHeightMm
        }
        val heightErr = HeightValidationEngine.validateHeightAndElevation(
            heightMm = heightMm,
            elevationMm = sillHeightMm,
            maxCeilingMm = maxWallHeightMm,
            unitSystem = project.settings.unitSystem,
            decimals = project.settings.dimensionDecimals,
            ceilingLabel = if (hostWall?.heightMm != null) "wall height" else "ceiling"
        )
        if (heightErr != null) {
            showTransientBanner(heightErr)
            return heightErr
        }
        val nextColor = if (updateColor) colorArgb?.let { ArchitecturalPalette.opaqueOf(it) } else existing.colorArgb
        mutateProject { current ->
            val wallsById = current.walls.associateBy { it.id }
            current.copy(
                openings = current.openings.map { op ->
                    if (op.id != openingId) op
                    else {
                        val wallLen = wallsById[op.wallId]?.lengthMm ?: 4000.0
                        val maxW = maxOf(100.0, wallLen * 0.95)
                        val clampedW = widthMm.coerceAtMost(maxW)
                        op.copy(
                            widthMm = clampedW,
                            heightMm = heightMm,
                            sillHeightMm = sillHeightMm,
                            colorArgb = nextColor,
                            offsetAlongWallMm = ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm, clampedW, wallLen)
                        )
                    }
                }
            )
        }
        if (updateColor && nextColor != null) {
            recordRecentColor(nextColor)
        }
        return null
    }

    fun updateDoorProperties(
        openingId: String,
        widthMm: Double,
        heightMm: Double,
        hingeAtStart: Boolean,
        swingSide: Int
    ) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val existing = project.openings.firstOrNull { it.id == openingId } ?: return
        if (existing.isLocked) {
            showTransientBanner("Door is locked — unlock first to edit")
            return
        }
        val hostWall = project.walls.firstOrNull { it.id == existing.wallId }
        val maxWallHeightMm = if (hostWall != null) {
            HeightValidationEngine.resolveWallEffectiveHeightMm(hostWall, project.rooms, project.settings)
        } else {
            project.settings.defaultHeights.ceilingHeightMm
        }
        val heightErr = HeightValidationEngine.validateHeightAndElevation(
            heightMm = heightMm,
            elevationMm = existing.sillHeightMm,
            maxCeilingMm = maxWallHeightMm,
            unitSystem = project.settings.unitSystem,
            decimals = project.settings.dimensionDecimals,
            ceilingLabel = if (hostWall?.heightMm != null) "wall height" else "ceiling"
        )
        if (heightErr != null) {
            showTransientBanner(heightErr)
            return
        }
        mutateProject { current ->
            val wallsById = current.walls.associateBy { it.id }
            current.copy(
                openings = current.openings.map { op ->
                    if (op.id != openingId) op
                    else {
                        val wallLen = wallsById[op.wallId]?.lengthMm ?: 4000.0
                        val maxW = maxOf(100.0, wallLen * 0.95)
                        val clampedW = widthMm.coerceIn(minOf(300.0, maxW), maxW)
                        op.copy(
                            widthMm = clampedW,
                            heightMm = heightMm,
                            hingeAtStart = hingeAtStart,
                            swingSide = if (swingSide >= 0) 1 else -1,
                            offsetAlongWallMm = ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm, clampedW, wallLen)
                        )
                    }
                }
            )
        }
    }

    fun flipDoorSwingSide(openingId: String) {
        if (_uiState.value.isReadOnly) return
        val existing = _uiState.value.project?.openings?.firstOrNull { it.id == openingId } ?: return
        if (existing.isLocked) {
            showTransientBanner("Door is locked — unlock first to edit")
            return
        }
        mutateProject { current ->
            current.copy(
                openings = current.openings.map { op ->
                    if (op.id == openingId) op.copy(swingSide = -op.swingSide) else op
                }
            )
        }
    }

    fun flipDoorHingeSide(openingId: String) {
        if (_uiState.value.isReadOnly) return
        val existing = _uiState.value.project?.openings?.firstOrNull { it.id == openingId } ?: return
        if (existing.isLocked) {
            showTransientBanner("Door is locked — unlock first to edit")
            return
        }
        mutateProject { current ->
            current.copy(
                openings = current.openings.map { op ->
                    if (op.id == openingId) op.copy(hingeAtStart = !op.hingeAtStart) else op
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Furniture & Fixtures Library, Snap-Drag, Resize, Rotate
    // -------------------------------------------------------------------------

    fun placeFurniture(category: FurnitureCategory, viewportCenterMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val snappedStart = GeometryEngine.snapToStep(viewportCenterMm, project.settings.snapStep.stepMm)
        val defaults = project.settings.defaultHeights
        val rawItem = FurnitureItem(
            category = category,
            name = category.defaultName,
            centerMm = snappedStart,
            widthMm = category.defaultWidthMm,
            depthMm = category.defaultDepthMm,
            heightMm = defaults.heightFor(category),
            elevationMm = defaults.elevationFor(category),
            colorArgb = _uiState.value.activeDrawColorArgb ?: category.defaultColorArgb
        )
        val snapped = ObjectSnapEngine.snapFurniturePosition(
            candidate = rawItem,
            walls = project.walls,
            otherFurniture = project.furniture,
            snapToleranceMm = 180.0
        )
        val item = rawItem.copy(centerMm = snapped.snappedCenterMm)
        mutateProject { current ->
            current.copy(furniture = current.furniture + item)
        }
        _uiState.update {
            it.copy(
                showFurnitureLibrary = false,
                activeTool = EditorTool.SELECT,
                isMultiSelectMode = false,
                selectedTargets = setOf(SelectionTarget.FurnitureTarget(item.id))
            )
        }
    }

    fun dragFurnitureTo(furnitureId: String, rawNewCenterMm: PointMm, snapToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val item = project.furniture.firstOrNull { it.id == furnitureId } ?: return
        if (item.isLocked) {
            showTransientBanner("${item.name} is locked")
            return
        }
        val stepSnapped = GeometryEngine.snapToStep(rawNewCenterMm, project.settings.snapStep.stepMm)
        val candidate = item.copy(centerMm = stepSnapped)
        val snapResult = ObjectSnapEngine.snapFurniturePosition(
            candidate = candidate,
            walls = project.walls,
            otherFurniture = project.furniture,
            snapToleranceMm = snapToleranceMm
        )
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    furniture = p.furniture.map {
                        if (it.id == furnitureId) it.copy(centerMm = snapResult.snappedCenterMm) else it
                    }
                ),
                activeGuides = snapResult.guides,
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun resizeFurnitureWithHandle(furnitureId: String, pointerMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val item = project.furniture.firstOrNull { it.id == furnitureId } ?: return
        if (item.isLocked) return
        val resized = ObjectSnapEngine.resizeFurnitureFromCorner(
            item = item,
            pointerMm = pointerMm,
            snapStepMm = project.settings.snapStep.stepMm
        )
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(furniture = p.furniture.map { if (it.id == furnitureId) resized else it }),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun rotateFurnitureWithHandle(furnitureId: String, pointerMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val item = project.furniture.firstOrNull { it.id == furnitureId } ?: return
        if (item.isLocked) return
        val rotated = ObjectSnapEngine.rotateFurnitureToward(
            item = item,
            pointerMm = pointerMm,
            angleSnapStepDeg = project.settings.angleSnapMode.stepDegrees
        )
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(furniture = p.furniture.map { if (it.id == furnitureId) rotated else it }),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun updateFurnitureProperties(
        furnitureId: String,
        name: String,
        widthMm: Double,
        depthMm: Double,
        rotationDeg: Float,
        colorArgb: Long,
        heightMm: Double? = null,
        elevationMm: Double? = null,
        fillOpacity: Float? = null
    ): String? {
        if (_uiState.value.isReadOnly) {
            val msg = "View-only access: editing disabled"
            showTransientBanner(msg)
            return msg
        }
        val project = _uiState.value.project ?: return null
        val existing = project.furniture.firstOrNull { it.id == furnitureId } ?: return null
        if (existing.isLocked) {
            val msg = "${existing.name} is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        val wErr = HeightValidationEngine.validatePositiveDimension(widthMm, "Width")
        if (wErr != null) {
            showTransientBanner(wErr)
            return wErr
        }
        val dErr = HeightValidationEngine.validatePositiveDimension(depthMm, "Length")
        if (dErr != null) {
            showTransientBanner(dErr)
            return dErr
        }
        val targetHeightMm = heightMm ?: existing.heightMm
        val targetElevationMm = elevationMm ?: existing.elevationMm
        val ceilingMm = HeightValidationEngine.resolveCeilingAtPointMm(
            pointMm = existing.centerMm,
            rooms = project.rooms,
            settings = project.settings
        )
        val hErr = HeightValidationEngine.validateHeightAndElevation(
            heightMm = targetHeightMm,
            elevationMm = targetElevationMm,
            maxCeilingMm = ceilingMm,
            unitSystem = project.settings.unitSystem,
            decimals = project.settings.dimensionDecimals
        )
        if (hErr != null) {
            showTransientBanner(hErr)
            return hErr
        }
        val opaqueColor = ArchitecturalPalette.opaqueOf(colorArgb)
        mutateProject { current ->
            current.copy(
                furniture = current.furniture.map { item ->
                    if (item.id != furnitureId) item
                    else item.copy(
                        name = name.trim().ifEmpty { item.name },
                        widthMm = widthMm.coerceAtMost(8000.0),
                        depthMm = depthMm.coerceAtMost(8000.0),
                        heightMm = targetHeightMm,
                        elevationMm = targetElevationMm,
                        rotationDeg = (((rotationDeg % 360f) + 360f) % 360f),
                        colorArgb = opaqueColor,
                        fillOpacity = fillOpacity?.coerceIn(0.05f, 1f) ?: item.fillOpacity
                    )
                }
            )
        }
        if (opaqueColor != existing.colorArgb) {
            recordRecentColor(opaqueColor)
        }
        return null
    }

    fun rotateFurnitureBy(furnitureId: String, deltaDeg: Float) {
        if (_uiState.value.isReadOnly) return
        val existing = _uiState.value.project?.furniture?.firstOrNull { it.id == furnitureId } ?: return
        if (existing.isLocked) {
            showTransientBanner("${existing.name} is locked")
            return
        }
        mutateProject { current ->
            current.copy(
                furniture = current.furniture.map { item ->
                    if (item.id == furnitureId && !item.isLocked) {
                        val next = (((item.rotationDeg + deltaDeg) % 360f) + 360f) % 360f
                        item.copy(rotationDeg = next)
                    } else item
                }
            )
        }
    }

    // -------------------------------------------------------------------------
    // Multi-Select, Copy / Paste, Duplicate, Lock, Align & Distribute
    // -------------------------------------------------------------------------

    fun selectSingleTarget(target: SelectionTarget) {
        _uiState.update {
            it.copy(
                activeTool = EditorTool.SELECT,
                selectedTargets = setOf(target),
                showSummaryPanel = false
            )
        }
    }

    fun selectMarquee(rectMm: RectMm) {
        val project = _uiState.value.project ?: return
        val hits = ObjectSnapEngine.targetsInMarquee(project, rectMm)
        _uiState.update { state ->
            val merged = if (state.isMultiSelectMode) state.selectedTargets + hits else hits
            state.copy(selectedTargets = merged)
        }
    }

    fun dragSelectedGroup(deltaMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.size < 2) return
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    furniture = p.furniture.map { item ->
                        if (SelectionTarget.FurnitureTarget(item.id) in targets && !item.isLocked) {
                            item.copy(centerMm = item.centerMm + deltaMm)
                        } else item
                    },
                    walls = p.walls.map { wall ->
                        if (SelectionTarget.WallTarget(wall.id) in targets && !wall.isLocked) {
                            wall.copy(startMm = wall.startMm + deltaMm, endMm = wall.endMm + deltaMm)
                        } else wall
                    },
                    labels = p.labels.map { label ->
                        if (SelectionTarget.LabelTarget(label.id) in targets && !label.isLocked) {
                            label.copy(positionMm = label.positionMm + deltaMm)
                        } else label
                    },
                    dimensions = p.dimensions.map { dim ->
                        if (SelectionTarget.DimensionTarget(dim.id) in targets && !dim.isLocked) {
                            dim.copy(startMm = dim.startMm + deltaMm, endMm = dim.endMm + deltaMm)
                        } else dim
                    },
                    freehandNotes = p.freehandNotes.map { note ->
                        if (SelectionTarget.NoteTarget(note.id) in targets && !note.isLocked) {
                            note.copy(pointsMm = note.pointsMm.map { it.copy(x = it.x + deltaMm.x, y = it.y + deltaMm.y) })
                        } else note
                    }
                ),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun copySelected() {
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return

        val selectedWallIds = targets.filterIsInstance<SelectionTarget.WallTarget>().map { it.wallId }.toSet()
        val payload = ClipboardPayload(
            walls = project.walls.filter { it.id in selectedWallIds },
            openings = project.openings.filter {
                it.wallId in selectedWallIds || SelectionTarget.OpeningTarget(it.id) in targets
            },
            furniture = project.furniture.filter { SelectionTarget.FurnitureTarget(it.id) in targets },
            labels = project.labels.filter { SelectionTarget.LabelTarget(it.id) in targets },
            freehandNotes = project.freehandNotes.filter { SelectionTarget.NoteTarget(it.id) in targets },
            dimensions = project.dimensions.filter { SelectionTarget.DimensionTarget(it.id) in targets }
        )
        if (payload.totalCount == 0) {
            showTransientBanner("Select walls, furniture, labels, or measurements to copy")
            return
        }
        clipboard = payload
        pasteCascadeCount = 0
        _uiState.update { it.copy(hasClipboard = true) }
        showTransientBanner("Copied ${payload.totalCount} ${if (payload.totalCount == 1) "item" else "items"}")
    }

    fun pasteClipboard() {
        if (_uiState.value.isReadOnly) return
        val payload = clipboard ?: return
        pasteCascadeCount += 1
        val offset = PointMm(300.0 * pasteCascadeCount, 300.0 * pasteCascadeCount)
        insertClonedPayload(payload, offset)
    }

    fun duplicateSelected() {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return

        val selectedWallIds = targets.filterIsInstance<SelectionTarget.WallTarget>().map { it.wallId }.toSet()
        val payload = ClipboardPayload(
            walls = project.walls.filter { it.id in selectedWallIds },
            openings = project.openings.filter {
                it.wallId in selectedWallIds || SelectionTarget.OpeningTarget(it.id) in targets
            },
            furniture = project.furniture.filter { SelectionTarget.FurnitureTarget(it.id) in targets },
            labels = project.labels.filter { SelectionTarget.LabelTarget(it.id) in targets },
            freehandNotes = project.freehandNotes.filter { SelectionTarget.NoteTarget(it.id) in targets },
            dimensions = project.dimensions.filter { SelectionTarget.DimensionTarget(it.id) in targets }
        )
        if (payload.totalCount == 0) return
        insertClonedPayload(payload, PointMm(300.0, 300.0))
    }

    private fun insertClonedPayload(payload: ClipboardPayload, offset: PointMm) {
        val wallIdMap = HashMap<String, String>()
        val newWalls = payload.walls.map { w ->
            val newId = UUID.randomUUID().toString()
            wallIdMap[w.id] = newId
            w.copy(id = newId, startMm = w.startMm + offset, endMm = w.endMm + offset, isLocked = false)
        }
        val currentWallsById = (_uiState.value.project?.walls.orEmpty() + newWalls).associateBy { it.id }
        val newOpenings = payload.openings.mapNotNull { op ->
            val targetWallId = wallIdMap[op.wallId] ?: op.wallId
            val hostWall = currentWallsById[targetWallId] ?: return@mapNotNull null
            val shiftedOffset = if (wallIdMap.containsKey(op.wallId)) {
                op.offsetAlongWallMm
            } else {
                ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm + 400.0, op.widthMm, hostWall.lengthMm)
            }
            op.copy(
                id = UUID.randomUUID().toString(),
                wallId = targetWallId,
                offsetAlongWallMm = shiftedOffset,
                isLocked = false
            )
        }
        val newFurniture = payload.furniture.map { f ->
            f.copy(id = UUID.randomUUID().toString(), centerMm = f.centerMm + offset, isLocked = false)
        }
        val newLabels = payload.labels.map { l ->
            l.copy(id = UUID.randomUUID().toString(), positionMm = l.positionMm + offset, isLocked = false)
        }
        val newNotes = payload.freehandNotes.map { n ->
            n.copy(
                id = UUID.randomUUID().toString(),
                pointsMm = n.pointsMm.map { it.copy(x = it.x + offset.x, y = it.y + offset.y) },
                isLocked = false
            )
        }
        val newDims = payload.dimensions.map { d ->
            d.copy(id = UUID.randomUUID().toString(), startMm = d.startMm + offset, endMm = d.endMm + offset, isLocked = false)
        }

        mutateProject { current ->
            current.copy(
                walls = current.walls + newWalls,
                openings = current.openings + newOpenings,
                furniture = current.furniture + newFurniture,
                labels = current.labels + newLabels,
                freehandNotes = current.freehandNotes + newNotes,
                dimensions = current.dimensions + newDims
            )
        }

        val newSelection = buildSet<SelectionTarget> {
            newWalls.forEach { add(SelectionTarget.WallTarget(it.id)) }
            newOpenings.forEach { add(SelectionTarget.OpeningTarget(it.id)) }
            newFurniture.forEach { add(SelectionTarget.FurnitureTarget(it.id)) }
            newLabels.forEach { add(SelectionTarget.LabelTarget(it.id)) }
            newNotes.forEach { add(SelectionTarget.NoteTarget(it.id)) }
            newDims.forEach { add(SelectionTarget.DimensionTarget(it.id)) }
        }
        _uiState.update { it.copy(activeTool = EditorTool.SELECT, selectedTargets = newSelection) }
    }

    fun isSelectionFullyLocked(project: Project, targets: Set<SelectionTarget>): Boolean {
        if (targets.isEmpty()) return false
        return targets.all { target ->
            when (target) {
                is SelectionTarget.WallTarget -> project.walls.firstOrNull { it.id == target.wallId }?.isLocked == true
                is SelectionTarget.OpeningTarget -> project.openings.firstOrNull { it.id == target.openingId }?.isLocked == true
                is SelectionTarget.FurnitureTarget -> project.furniture.firstOrNull { it.id == target.furnitureId }?.isLocked == true
                is SelectionTarget.RoomTarget -> project.rooms.firstOrNull { it.id == target.roomId }?.isLocked == true
                is SelectionTarget.LabelTarget -> project.labels.firstOrNull { it.id == target.labelId }?.isLocked == true
                is SelectionTarget.NoteTarget -> project.freehandNotes.firstOrNull { it.id == target.noteId }?.isLocked == true
                is SelectionTarget.DimensionTarget -> project.dimensions.firstOrNull { it.id == target.dimensionId }?.isLocked == true
            }
        }
    }

    fun toggleLockSelected() {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return
        val newLocked = !isSelectionFullyLocked(project, targets)

        mutateProject { current ->
            current.copy(
                walls = current.walls.map { if (SelectionTarget.WallTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                openings = current.openings.map { if (SelectionTarget.OpeningTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                furniture = current.furniture.map { if (SelectionTarget.FurnitureTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                rooms = current.rooms.map { if (SelectionTarget.RoomTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                labels = current.labels.map { if (SelectionTarget.LabelTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                freehandNotes = current.freehandNotes.map { if (SelectionTarget.NoteTarget(it.id) in targets) it.copy(isLocked = newLocked) else it },
                dimensions = current.dimensions.map { if (SelectionTarget.DimensionTarget(it.id) in targets) it.copy(isLocked = newLocked) else it }
            )
        }
        showTransientBanner(if (newLocked) "Locked selection" else "Unlocked selection")
    }

    fun alignSelected(option: AlignOption) {
        if (_uiState.value.isReadOnly) return
        val targets = _uiState.value.selectedTargets
        if (targets.size < 2) return
        mutateProject { current ->
            ObjectSnapEngine.alignTargets(current, targets, option)
        }
    }

    fun distributeSelected(option: DistributeOption) {
        if (_uiState.value.isReadOnly) return
        val targets = _uiState.value.selectedTargets
        if (targets.size < 3) {
            showTransientBanner("Select 3 or more items to distribute")
            return
        }
        mutateProject { current ->
            ObjectSnapEngine.distributeTargets(current, targets, option)
        }
    }

    // -------------------------------------------------------------------------
    // Scale Calibration Tool
    // -------------------------------------------------------------------------

    fun startCalibrationFromSettings() {
        if (_uiState.value.isReadOnly) return
        val currentTool = _uiState.value.activeTool
        if (currentTool != EditorTool.CALIBRATE) {
            toolBeforeCalibration = currentTool
        }
        _uiState.update {
            it.copy(
                showSettingsScreen = false,
                activeTool = EditorTool.CALIBRATE,
                selectedTargets = emptySet(),
                dimensionAnchorMm = null,
                calibrationPoint1Mm = null,
                pendingCalibrationPrompt = null
            )
        }
    }

    fun cancelCalibrationMode() {
        _uiState.update {
            it.copy(
                activeTool = toolBeforeCalibration,
                calibrationPoint1Mm = null,
                pendingCalibrationPrompt = null
            )
        }
    }

    fun onCalibrationTap(rawPointMm: PointMm, endpointSnapToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val (snappedPoint, _) = GeometryEngine.snapInteractivePoint(
            rawPointMm = rawPointMm,
            walls = project.walls,
            settings = project.settings,
            endpointToleranceMm = endpointSnapToleranceMm
        )
        val first = _uiState.value.calibrationPoint1Mm
        if (first == null) {
            _uiState.update { it.copy(calibrationPoint1Mm = snappedPoint) }
        } else {
            val distMm = first.distanceTo(snappedPoint)
            if (distMm < 10.0) {
                showTransientBanner("Tap a second point further away to calibrate")
                return
            }
            _uiState.update {
                it.copy(
                    pendingCalibrationPrompt = PendingCalibrationPrompt(
                        point1Mm = first,
                        point2Mm = snappedPoint,
                        currentDistanceMm = distMm
                    )
                )
            }
        }
    }

    fun dismissCalibrationDialog() {
        _uiState.update { it.copy(pendingCalibrationPrompt = null, calibrationPoint1Mm = null) }
    }

    fun confirmCalibration(realDistanceInput: String) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val pending = _uiState.value.pendingCalibrationPrompt ?: return
        val targetMm = GeometryEngine.parseLengthInputToMm(realDistanceInput, project.settings.unitSystem)
        if (targetMm == null || targetMm < 10.0) {
            showTransientBanner("Enter a valid positive distance")
            return
        }
        val factor = targetMm / pending.currentDistanceMm
        if (!factor.isFinite() || factor <= 0.001 || factor >= 1000.0) {
            showTransientBanner("Calibration ratio out of valid range")
            return
        }

        mutateProject { current ->
            GeometryEngine.calibrateProjectGeometry(
                project = current,
                anchorMm = pending.point1Mm,
                scaleFactor = factor
            )
        }

        val formattedTarget = GeometryEngine.formatLength(
            targetMm,
            project.settings.unitSystem,
            project.settings.dimensionDecimals
        )
        _uiState.update {
            it.copy(
                activeTool = toolBeforeCalibration,
                calibrationPoint1Mm = null,
                pendingCalibrationPrompt = null,
                calibrationCameraAdjustment = CalibrationCameraAdjustment(
                    anchorMm = pending.point1Mm,
                    scaleFactor = factor
                )
            )
        }
        showTransientBanner("Plan calibrated to $formattedTarget")
    }

    fun consumeCalibrationCameraAdjustment() {
        _uiState.update { it.copy(calibrationCameraAdjustment = null) }
    }

    // -------------------------------------------------------------------------
    // Dimension Tool
    // -------------------------------------------------------------------------

    fun onDimensionToolTap(rawPointMm: PointMm, endpointSnapToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val (snapped, _) = GeometryEngine.snapInteractivePoint(
            rawPointMm = rawPointMm,
            walls = project.walls,
            settings = project.settings,
            endpointToleranceMm = endpointSnapToleranceMm
        )
        val first = _uiState.value.dimensionAnchorMm
        if (first == null) {
            _uiState.update { it.copy(dimensionAnchorMm = snapped) }
        } else {
            val distMm = first.distanceTo(snapped)
            if (distMm < 10.0) {
                showTransientBanner("Tap a second point to finish measurement")
                return
            }
            val defaults = project.settings.defaultHeights
            val newDimension = DimensionLine(
                startMm = first,
                endMm = snapped,
                heightMm = defaults.dimensionHeightMm,
                elevationMm = defaults.dimensionElevationMm,
                colorArgb = _uiState.value.activeDrawColorArgb ?: ArchitecturalPalette.WALL_COBALT
            )
            mutateProject { current -> current.copy(dimensions = current.dimensions + newDimension) }
            _uiState.update { it.copy(dimensionAnchorMm = null) }
        }
    }

    fun clearDimensionAnchor() {
        _uiState.update { it.copy(dimensionAnchorMm = null) }
    }

    // -------------------------------------------------------------------------
    // Wall Tool
    // -------------------------------------------------------------------------

    fun commitWallStroke(rawPoints: List<StrokePointMm>, endpointSnapToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val snapped = GeometryEngine.computeSnappedWall(
            rawPoints = rawPoints,
            existingWalls = project.walls,
            settings = project.settings,
            endpointSnapToleranceMm = endpointSnapToleranceMm
        )
        if (snapped == null) {
            if (GeometryEngine.polylineLengthMm(rawPoints) > 10.0) {
                showTransientBanner("Stroke shorter than 5 cm discarded")
            }
            return
        }

        val newWall = Wall(
            startMm = snapped.startMm,
            endMm = snapped.endMm,
            thicknessMm = project.settings.defaultWallThicknessMm,
            colorArgb = _uiState.value.activeDrawColorArgb ?: ArchitecturalPalette.WALL_SLATE
        )

        mutateProject { current -> current.copy(walls = current.walls + newWall) }

        val sampleCount = 24
        val rawPoly = GeometryEngine.resamplePolyline(rawPoints.map { it.toPointMm() }, sampleCount)
        val targetPoly = GeometryEngine.resamplePolyline(listOf(newWall.startMm, newWall.endMm), sampleCount)
        val morph = WallMorphAnimation(
            wallId = newWall.id,
            resampledRawMm = rawPoly,
            resampledTargetMm = targetPoly,
            thicknessMm = newWall.thicknessMm,
            colorArgb = newWall.colorArgb,
            startedAtMs = SystemClock.uptimeMillis()
        )

        val formattedLen = GeometryEngine.formatLength(
            newWall.lengthMm,
            project.settings.unitSystem,
            project.settings.dimensionDecimals
        )
        _uiState.update {
            it.copy(
                wallMorphAnimation = morph,
                activeWallUndoConversion = WallUndoConversion(
                    wallId = newWall.id,
                    rawStroke = rawPoints,
                    formattedLength = formattedLen
                )
            )
        }

        morphClearJob?.cancel()
        morphClearJob = viewModelScope.launch {
            delay(MORPH_DURATION_MS + 32L)
            _uiState.update { state ->
                if (state.wallMorphAnimation?.wallId == newWall.id) state.copy(wallMorphAnimation = null) else state
            }
        }
    }

    fun restoreWallAsFreehandNote(conversion: WallUndoConversion) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        if (project.walls.none { it.id == conversion.wallId }) {
            dismissWallUndoToast()
            return
        }
        val note = FreehandNote(pointsMm = conversion.rawStroke, colorArgb = ArchitecturalPalette.NOTE_TERRACOTTA)
        mutateProject { current ->
            current.copy(
                walls = current.walls.filterNot { it.id == conversion.wallId },
                openings = current.openings.filterNot { it.wallId == conversion.wallId },
                freehandNotes = current.freehandNotes + note
            )
        }
        _uiState.update {
            it.copy(
                activeWallUndoConversion = null,
                wallMorphAnimation = null,
                selectedTargets = it.selectedTargets - SelectionTarget.WallTarget(conversion.wallId)
            )
        }
    }

    fun dismissWallUndoToast() {
        _uiState.update { it.copy(activeWallUndoConversion = null) }
    }

    // -------------------------------------------------------------------------
    // Room, Freehand Note, Label & Eraser Tools
    // -------------------------------------------------------------------------

    fun onRoomToolTap(tapPointMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val polygon = GeometryEngine.findClosedRoomAtPoint(tapPointMm, project.walls)
        if (polygon == null) {
            showTransientBanner("Tap inside a closed wall loop to create a room")
            return
        }
        val areaSqM = GeometryEngine.polygonAreaSqM(polygon)
        val center = GeometryEngine.polygonVisualCenterMm(polygon)
        val duplicate = project.rooms.firstOrNull { existing ->
            val existingCenter = GeometryEngine.polygonVisualCenterMm(existing.polygonMm)
            val existingArea = GeometryEngine.polygonAreaSqM(existing.polygonMm)
            existingCenter.distanceTo(center) < 250.0 && abs(existingArea - areaSqM) < 0.25
        }
        if (duplicate != null) {
            _uiState.update {
                it.copy(
                    activeTool = EditorTool.SELECT,
                    selectedTargets = setOf(SelectionTarget.RoomTarget(duplicate.id))
                )
            }
            showTransientBanner("Selected existing room \"${duplicate.name}\"")
            return
        }

        _uiState.update {
            it.copy(pendingRoomPrompt = PendingRoomPrompt(polygonMm = polygon, areaSqM = areaSqM))
        }
    }

    fun confirmCreateRoom(name: String, colorArgb: Long) {
        if (_uiState.value.isReadOnly) return
        val pending = _uiState.value.pendingRoomPrompt ?: return
        val project = _uiState.value.project ?: return
        val cleanName = name.trim().ifEmpty { "Room ${(project.rooms.size) + 1}" }
        val room = Room(
            name = cleanName,
            polygonMm = pending.polygonMm,
            ceilingHeightMm = project.settings.defaultHeights.ceilingHeightMm,
            colorArgb = colorArgb
        )
        mutateProject { current -> current.copy(rooms = current.rooms + room) }
        recordRecentColor(colorArgb)
        _uiState.update {
            it.copy(
                pendingRoomPrompt = null,
                selectedTargets = setOf(SelectionTarget.RoomTarget(room.id))
            )
        }
    }

    fun dismissRoomPrompt() {
        _uiState.update { it.copy(pendingRoomPrompt = null) }
    }

    fun commitFreehandNote(pointsMm: List<StrokePointMm>) {
        if (_uiState.value.isReadOnly) return
        if (pointsMm.size < 2) return
        val defaults = _uiState.value.project?.settings?.defaultHeights ?: com.example.model.DefaultHeightsMm()
        val note = FreehandNote(
            pointsMm = pointsMm,
            colorArgb = _uiState.value.activeDrawColorArgb ?: ArchitecturalPalette.NOTE_TERRACOTTA,
            heightMm = defaults.freehandHeightMm,
            elevationMm = defaults.freehandElevationMm
        )
        mutateProject { current -> current.copy(freehandNotes = current.freehandNotes + note) }
    }

    fun onLabelToolTap(positionMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        _uiState.update { it.copy(pendingLabelPrompt = PendingLabelPrompt(positionMm)) }
    }

    fun confirmCreateLabel(text: String, colorArgb: Long) {
        if (_uiState.value.isReadOnly) return
        val pending = _uiState.value.pendingLabelPrompt ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            dismissLabelPrompt()
            return
        }
        val defaults = _uiState.value.project?.settings?.defaultHeights ?: com.example.model.DefaultHeightsMm()
        val label = PlanLabel(
            text = trimmed,
            positionMm = pending.positionMm,
            heightMm = defaults.labelHeightMm,
            elevationMm = defaults.labelElevationMm,
            colorArgb = colorArgb
        )
        mutateProject { current -> current.copy(labels = current.labels + label) }
        recordRecentColor(colorArgb)
        _uiState.update {
            it.copy(
                pendingLabelPrompt = null,
                selectedTargets = setOf(SelectionTarget.LabelTarget(label.id))
            )
        }
    }

    fun dismissLabelPrompt() {
        _uiState.update { it.copy(pendingLabelPrompt = null) }
    }

    fun resetEraserGesture() {
        lastEraseActionId = null
    }

    fun eraseAt(pointMm: PointMm, toleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return

        ObjectSnapEngine.hitTestOpening(pointMm, project.openings, project.walls, toleranceMm)?.let { op ->
            if (op.isLocked) return
            if (lastEraseActionId == op.id) return
            lastEraseActionId = op.id
            mutateProject { it.copy(openings = it.openings.filterNot { o -> o.id == op.id }) }
            removeTargetFromSelection(SelectionTarget.OpeningTarget(op.id))
            return
        }
        ObjectSnapEngine.hitTestFurniture(pointMm, project.furniture, toleranceMm)?.let { item ->
            if (item.isLocked) return
            if (lastEraseActionId == item.id) return
            lastEraseActionId = item.id
            mutateProject { it.copy(furniture = it.furniture.filterNot { f -> f.id == item.id }) }
            removeTargetFromSelection(SelectionTarget.FurnitureTarget(item.id))
            return
        }
        GeometryEngine.hitTestDimension(pointMm, project.dimensions, toleranceMm)?.let { dim ->
            if (dim.isLocked) return
            if (lastEraseActionId == dim.id) return
            lastEraseActionId = dim.id
            mutateProject { it.copy(dimensions = it.dimensions.filterNot { d -> d.id == dim.id }) }
            removeTargetFromSelection(SelectionTarget.DimensionTarget(dim.id))
            return
        }
        GeometryEngine.hitTestLabel(pointMm, project.labels, toleranceMm * 1.4)?.let { label ->
            if (label.isLocked) return
            if (lastEraseActionId == label.id) return
            lastEraseActionId = label.id
            mutateProject { it.copy(labels = it.labels.filterNot { l -> l.id == label.id }) }
            removeTargetFromSelection(SelectionTarget.LabelTarget(label.id))
            return
        }
        GeometryEngine.hitTestWall(pointMm, project.walls, toleranceMm)?.let { wall ->
            if (wall.isLocked) return
            if (lastEraseActionId == wall.id) return
            lastEraseActionId = wall.id
            mutateProject {
                it.copy(
                    walls = it.walls.filterNot { w -> w.id == wall.id },
                    openings = it.openings.filterNot { o -> o.wallId == wall.id }
                )
            }
            removeTargetFromSelection(SelectionTarget.WallTarget(wall.id))
            return
        }
        GeometryEngine.hitTestFreehandNote(pointMm, project.freehandNotes, toleranceMm)?.let { note ->
            if (note.isLocked) return
            if (lastEraseActionId == note.id) return
            lastEraseActionId = note.id
            mutateProject { it.copy(freehandNotes = it.freehandNotes.filterNot { n -> n.id == note.id }) }
            removeTargetFromSelection(SelectionTarget.NoteTarget(note.id))
            return
        }
        GeometryEngine.hitTestRoom(pointMm, project.rooms)?.let { room ->
            if (room.isLocked) return
            if (lastEraseActionId == room.id) return
            lastEraseActionId = room.id
            mutateProject { it.copy(rooms = it.rooms.filterNot { r -> r.id == room.id }) }
            removeTargetFromSelection(SelectionTarget.RoomTarget(room.id))
        }
    }

    // -------------------------------------------------------------------------
    // Selection, Overlap Cycling & Dragging
    // -------------------------------------------------------------------------

    fun selectAt(
        pointMm: PointMm,
        toleranceMm: Double,
        cycleOnSameSpot: Boolean = true
    ): SelectionTarget? {
        val project = _uiState.value.project ?: return null
        val hits = ObjectSnapEngine.hitTestAllOrdered(project, pointMm, toleranceMm)
        if (hits.isEmpty()) {
            lastTapCyclePointMm = null
            lastTapCycleHits = emptyList()
            _uiState.update { state ->
                val clearAll = !state.isMultiSelectMode
                state.copy(
                    selectedTargets = if (clearAll) emptySet() else state.selectedTargets,
                    showOptionsPanel = if (clearAll) false else state.showOptionsPanel
                )
            }
            return null
        }

        val stateBefore = _uiState.value
        if (stateBefore.isMultiSelectMode) {
            val topHit = hits.first()
            _uiState.update { state ->
                val nextSet = if (topHit in state.selectedTargets) {
                    state.selectedTargets - topHit
                } else {
                    state.selectedTargets + topHit
                }
                state.copy(selectedTargets = nextSet)
            }
            return topHit
        }

        // Preserve multi-selection intact if user taps an already-selected item to drag the group
        if (stateBefore.selectedTargets.size > 1) {
            val existingHit = hits.firstOrNull { it in stateBefore.selectedTargets }
            if (existingHit != null) {
                return existingHit
            }
        }

        val currentSingle = stateBefore.singleSelection
        val isNearLastTap = lastTapCyclePointMm?.let { prev ->
            pointMm.distanceTo(prev) <= maxOf(toleranceMm * 1.15, 30.0)
        } == true

        val chosen = if (cycleOnSameSpot && currentSingle != null && currentSingle in hits && isNearLastTap && hits.size > 1) {
            val idx = hits.indexOf(currentSingle)
            hits[(idx + 1) % hits.size]
        } else {
            hits.first()
        }

        lastTapCyclePointMm = pointMm
        lastTapCycleHits = hits
        _uiState.update {
            it.copy(
                selectedTargets = setOf(chosen),
                showFurnitureLibrary = false,
                showSummaryPanel = false,
                showVersionHistory = false
            )
        }
        return chosen
    }

    /**
     * Advances selection to the next overlapping object at [pointMm] when the user taps
     * the same spot again without dragging.
     */
    fun cycleSelectionAt(pointMm: PointMm, toleranceMm: Double): SelectionTarget? {
        val project = _uiState.value.project ?: return null
        val hits = ObjectSnapEngine.hitTestAllOrdered(project, pointMm, toleranceMm)
        if (hits.isEmpty()) {
            clearSelection()
            return null
        }
        val currentSingle = _uiState.value.singleSelection
        val chosen = if (currentSingle != null && currentSingle in hits && hits.size > 1) {
            hits[(hits.indexOf(currentSingle) + 1) % hits.size]
        } else {
            hits.first()
        }
        lastTapCyclePointMm = pointMm
        lastTapCycleHits = hits
        _uiState.update {
            it.copy(
                selectedTargets = setOf(chosen)
            )
        }
        return chosen
    }

    /**
     * Read-only room selection so viewers can inspect room dimensions without editing or selecting other handles.
     */
    fun selectRoomOnlyAt(pointMm: PointMm, edgeToleranceMm: Double = 0.0): SelectionTarget? {
        val project = _uiState.value.project ?: return null
        val roomTarget = GeometryEngine.hitTestRoom(pointMm, project.rooms, edgeToleranceMm)
            ?.let { SelectionTarget.RoomTarget(it.id) }
        _uiState.update { state ->
            state.copy(
                selectedTargets = if (roomTarget != null) setOf(roomTarget) else emptySet()
            )
        }
        return roomTarget
    }

    fun clearSelection() {
        lastTapCyclePointMm = null
        lastTapCycleHits = emptyList()
        _uiState.update {
            it.copy(
                selectedTargets = emptySet(),
                activeGuides = emptyList(),
                showOptionsPanel = false
            )
        }
    }

    // -------------------------------------------------------------------------
    // Double-Tap Compact Options Panel + Edit / Delete
    // -------------------------------------------------------------------------

    fun isTargetLocked(project: Project, target: SelectionTarget): Boolean = when (target) {
        is SelectionTarget.WallTarget -> project.walls.firstOrNull { it.id == target.wallId }?.isLocked == true
        is SelectionTarget.OpeningTarget -> project.openings.firstOrNull { it.id == target.openingId }?.isLocked == true
        is SelectionTarget.FurnitureTarget -> project.furniture.firstOrNull { it.id == target.furnitureId }?.isLocked == true
        is SelectionTarget.RoomTarget -> project.rooms.firstOrNull { it.id == target.roomId }?.isLocked == true
        is SelectionTarget.LabelTarget -> project.labels.firstOrNull { it.id == target.labelId }?.isLocked == true
        is SelectionTarget.NoteTarget -> project.freehandNotes.firstOrNull { it.id == target.noteId }?.isLocked == true
        is SelectionTarget.DimensionTarget -> project.dimensions.firstOrNull { it.id == target.dimensionId }?.isLocked == true
    }

    fun openOptionsPanelForTarget(target: SelectionTarget) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val exists = when (target) {
            is SelectionTarget.WallTarget -> project.walls.any { it.id == target.wallId }
            is SelectionTarget.OpeningTarget -> project.openings.any { it.id == target.openingId }
            is SelectionTarget.RoomTarget -> project.rooms.any { it.id == target.roomId }
            is SelectionTarget.FurnitureTarget -> project.furniture.any { it.id == target.furnitureId }
            is SelectionTarget.LabelTarget -> project.labels.any { it.id == target.labelId }
            is SelectionTarget.DimensionTarget -> project.dimensions.any { it.id == target.dimensionId }
            is SelectionTarget.NoteTarget -> project.freehandNotes.any { it.id == target.noteId }
        }
        if (!exists) return
        _uiState.update { state ->
            val nextSelection = if (state.selectedTargets.size > 1 && target in state.selectedTargets) {
                state.selectedTargets
            } else {
                setOf(target)
            }
            state.copy(
                selectedTargets = nextSelection,
                showOptionsPanel = true,
                showFurnitureLibrary = false,
                showSummaryPanel = false,
                showVersionHistory = false,
                editingTarget = null
            )
        }
    }

    fun closeOptionsPanel() {
        _uiState.update {
            it.copy(
                showOptionsPanel = false,
                editingTarget = null
            )
        }
    }

    fun openEditForTarget(target: SelectionTarget) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        if (isTargetLocked(project, target)) {
            showTransientBanner("Object is locked — unlock first to edit")
            return
        }
        _uiState.update {
            it.copy(
                selectedTargets = setOf(target),
                editingTarget = target
            )
        }
    }

    fun dismissEditDialog() {
        _uiState.update { it.copy(editingTarget = null) }
    }

    fun deleteTarget(target: SelectionTarget) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        if (isTargetLocked(project, target)) {
            showTransientBanner("Object is locked — unlock first to delete")
            return
        }
        mutateProject { current ->
            when (target) {
                is SelectionTarget.WallTarget -> current.copy(
                    walls = current.walls.filterNot { it.id == target.wallId },
                    openings = current.openings.filterNot { it.wallId == target.wallId }
                )
                is SelectionTarget.OpeningTarget -> current.copy(
                    openings = current.openings.filterNot { it.id == target.openingId }
                )
                is SelectionTarget.FurnitureTarget -> current.copy(
                    furniture = current.furniture.filterNot { it.id == target.furnitureId }
                )
                is SelectionTarget.RoomTarget -> current.copy(
                    rooms = current.rooms.filterNot { it.id == target.roomId }
                )
                is SelectionTarget.LabelTarget -> current.copy(
                    labels = current.labels.filterNot { it.id == target.labelId }
                )
                is SelectionTarget.NoteTarget -> current.copy(
                    freehandNotes = current.freehandNotes.filterNot { it.id == target.noteId }
                )
                is SelectionTarget.DimensionTarget -> current.copy(
                    dimensions = current.dimensions.filterNot { it.id == target.dimensionId }
                )
            }
        }
        _uiState.update {
            val remaining = it.selectedTargets - target
            it.copy(
                selectedTargets = remaining,
                showOptionsPanel = if (remaining.isEmpty()) false else it.showOptionsPanel,
                editingTarget = if (it.editingTarget == target) null else it.editingTarget,
                activeGuides = emptyList()
            )
        }
    }

    fun beginDragMutation() {
        activeDragSnapshotTaken = false
    }

    fun endDragMutation() {
        if (activeDragSnapshotTaken) {
            _uiState.value.project?.let { scheduleDebouncedSave(it) }
        }
        activeDragSnapshotTaken = false
        _uiState.update { it.copy(activeGuides = emptyList()) }
    }

    /**
     * Aborts an in-progress drag (for example when a second finger touches down to pan/zoom)
     * by restoring the pre-drag snapshot without modifying the plan or leaving an undo entry.
     */
    fun cancelDragMutation() {
        if (activeDragSnapshotTaken && undoStack.isNotEmpty()) {
            val original = undoStack.removeLast()
            activeDragSnapshotTaken = false
            hasUnsavedChanges = false
            _uiState.update {
                it.copy(
                    project = original,
                    activeGuides = emptyList(),
                    canUndo = undoStack.isNotEmpty(),
                    undoCount = undoStack.size,
                    saveStatus = SaveStatus.SAVED
                )
            }
        } else {
            activeDragSnapshotTaken = false
            _uiState.update { it.copy(activeGuides = emptyList()) }
        }
    }

    fun dragWallEndpoint(
        wallId: String,
        isStartEndpoint: Boolean,
        rawTargetMm: PointMm,
        endpointSnapToleranceMm: Double
    ) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val wall = project.walls.firstOrNull { it.id == wallId } ?: return
        if (wall.isLocked) {
            showTransientBanner("Wall is locked")
            return
        }
        val oldCorner = if (isStartEndpoint) wall.startMm else wall.endMm
        val anchor = if (isStartEndpoint) wall.endMm else wall.startMm

        // Exclude walls connected at this moving corner from snap targets so the corner moves smoothly
        val connectedWallIds = project.walls
            .filter { other ->
                other.id != wallId &&
                    (other.startMm.distanceTo(oldCorner) <= CORNER_CONNECTION_TOLERANCE_MM ||
                        other.endMm.distanceTo(oldCorner) <= CORNER_CONNECTION_TOLERANCE_MM)
            }
            .map { it.id }
            .toSet()

        val snapCandidates = project.walls.filter { it.id != wallId && it.id !in connectedWallIds }
        val snapped = GeometryEngine.findNearestEndpoint(rawTargetMm, snapCandidates, endpointSnapToleranceMm)
            ?: GeometryEngine.snapToStep(rawTargetMm, project.settings.snapStep.stepMm)

        if (anchor.distanceTo(snapped) < GeometryEngine.MIN_WALL_LENGTH_MM) return

        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            val updatedWalls = p.walls.map { w ->
                when {
                    w.id == wallId -> if (isStartEndpoint) w.copy(startMm = snapped) else w.copy(endMm = snapped)
                    w.id in connectedWallIds && !w.isLocked -> {
                        val moveStart = w.startMm.distanceTo(oldCorner) <= CORNER_CONNECTION_TOLERANCE_MM
                        val moveEnd = w.endMm.distanceTo(oldCorner) <= CORNER_CONNECTION_TOLERANCE_MM
                        val nextStart = if (moveStart) snapped else w.startMm
                        val nextEnd = if (moveEnd) snapped else w.endMm
                        if (nextStart.distanceTo(nextEnd) >= GeometryEngine.MIN_WALL_LENGTH_MM) {
                            w.copy(startMm = nextStart, endMm = nextEnd)
                        } else w
                    }
                    else -> w
                }
            }
            val wallsById = updatedWalls.associateBy { it.id }
            val updatedOpenings = p.openings.map { op ->
                val host = wallsById[op.wallId] ?: return@map op
                val maxW = maxOf(100.0, host.lengthMm * 0.95)
                val clampedW = op.widthMm.coerceAtMost(maxW)
                op.copy(
                    widthMm = clampedW,
                    offsetAlongWallMm = ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm, clampedW, host.lengthMm)
                )
            }
            val updatedRooms = p.rooms.map { room ->
                if (room.isLocked) room
                else room.copy(
                    polygonMm = room.polygonMm.map { pt ->
                        if (pt.distanceTo(oldCorner) <= CORNER_CONNECTION_TOLERANCE_MM) snapped else pt
                    }
                )
            }
            state.copy(
                project = p.copy(walls = updatedWalls, openings = updatedOpenings, rooms = updatedRooms),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragDimensionEndpoint(
        dimensionId: String,
        isStartEndpoint: Boolean,
        rawTargetMm: PointMm,
        endpointSnapToleranceMm: Double
    ) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val dim = project.dimensions.firstOrNull { it.id == dimensionId } ?: return
        if (dim.isLocked) return
        val anchor = if (isStartEndpoint) dim.endMm else dim.startMm
        val (snapped, _) = GeometryEngine.snapInteractivePoint(
            rawPointMm = rawTargetMm,
            walls = project.walls,
            settings = project.settings,
            endpointToleranceMm = endpointSnapToleranceMm
        )
        if (anchor.distanceTo(snapped) < 10.0) return

        ensureDragSnapshot()
        val updated = if (isStartEndpoint) dim.copy(startMm = snapped) else dim.copy(endMm = snapped)
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(dimensions = p.dimensions.map { if (it.id == dimensionId) updated else it }),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragDimensionBody(dimensionId: String, deltaMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val dim = project.dimensions.firstOrNull { it.id == dimensionId } ?: return
        if (dim.isLocked) {
            showTransientBanner("Dimension is locked")
            return
        }
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    dimensions = p.dimensions.map {
                        if (it.id == dimensionId) it.copy(startMm = it.startMm + deltaMm, endMm = it.endMm + deltaMm)
                        else it
                    }
                ),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragFreehandNote(noteId: String, deltaMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val note = project.freehandNotes.firstOrNull { it.id == noteId } ?: return
        if (note.isLocked) {
            showTransientBanner("Note is locked")
            return
        }
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    freehandNotes = p.freehandNotes.map {
                        if (it.id == noteId) {
                            it.copy(pointsMm = it.pointsMm.map { sp -> sp.copy(x = sp.x + deltaMm.x, y = sp.y + deltaMm.y) })
                        } else it
                    }
                ),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragRoom(roomId: String, deltaMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val room = project.rooms.firstOrNull { it.id == roomId } ?: return
        if (room.isLocked) {
            showTransientBanner("Room is locked")
            return
        }
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(
                    rooms = p.rooms.map { r ->
                        if (r.id == roomId) r.copy(polygonMm = r.polygonMm.map { it + deltaMm }) else r
                    }
                ),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragWallBody(wallId: String, deltaMm: PointMm, snapToleranceMm: Double) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val wall = project.walls.firstOrNull { it.id == wallId } ?: return
        if (wall.isLocked) {
            showTransientBanner("Wall is locked")
            return
        }
        val oldStart = wall.startMm
        val oldEnd = wall.endMm

        // Identify walls sharing a corner with this wall so corners stay attached while dragging
        val connectedWallIds = project.walls
            .filter { other ->
                other.id != wallId &&
                    (other.startMm.distanceTo(oldStart) <= CORNER_CONNECTION_TOLERANCE_MM ||
                        other.startMm.distanceTo(oldEnd) <= CORNER_CONNECTION_TOLERANCE_MM ||
                        other.endMm.distanceTo(oldStart) <= CORNER_CONNECTION_TOLERANCE_MM ||
                        other.endMm.distanceTo(oldEnd) <= CORNER_CONNECTION_TOLERANCE_MM)
            }
            .map { it.id }
            .toSet()

        val unconnectedWalls = project.walls.filter { it.id != wallId && it.id !in connectedWallIds }
        val (snappedDelta, guides) = ObjectSnapEngine.snapWallMoveDelta(
            wall = wall,
            proposedDelta = deltaMm,
            otherWalls = unconnectedWalls,
            snapToleranceMm = snapToleranceMm * 0.6
        )

        ensureDragSnapshot()
        val newStart = oldStart + snappedDelta
        val newEnd = oldEnd + snappedDelta

        _uiState.update { state ->
            val p = state.project ?: return@update state
            val updatedWalls = p.walls.map { w ->
                when {
                    w.id == wallId -> w.copy(startMm = newStart, endMm = newEnd)
                    w.id in connectedWallIds && !w.isLocked -> {
                        val nextStart = when {
                            w.startMm.distanceTo(oldStart) <= CORNER_CONNECTION_TOLERANCE_MM -> newStart
                            w.startMm.distanceTo(oldEnd) <= CORNER_CONNECTION_TOLERANCE_MM -> newEnd
                            else -> w.startMm
                        }
                        val nextEnd = when {
                            w.endMm.distanceTo(oldStart) <= CORNER_CONNECTION_TOLERANCE_MM -> newStart
                            w.endMm.distanceTo(oldEnd) <= CORNER_CONNECTION_TOLERANCE_MM -> newEnd
                            else -> w.endMm
                        }
                        if (nextStart.distanceTo(nextEnd) >= GeometryEngine.MIN_WALL_LENGTH_MM) {
                            w.copy(startMm = nextStart, endMm = nextEnd)
                        } else w
                    }
                    else -> w
                }
            }
            val wallsById = updatedWalls.associateBy { it.id }
            val updatedOpenings = p.openings.map { op ->
                val host = wallsById[op.wallId] ?: return@map op
                val maxW = maxOf(100.0, host.lengthMm * 0.95)
                val clampedW = op.widthMm.coerceAtMost(maxW)
                op.copy(
                    widthMm = clampedW,
                    offsetAlongWallMm = ObjectSnapEngine.clampOpeningOffset(op.offsetAlongWallMm, clampedW, host.lengthMm)
                )
            }
            val updatedRooms = p.rooms.map { room ->
                if (room.isLocked) room
                else room.copy(
                    polygonMm = room.polygonMm.map { pt ->
                        when {
                            pt.distanceTo(oldStart) <= CORNER_CONNECTION_TOLERANCE_MM -> newStart
                            pt.distanceTo(oldEnd) <= CORNER_CONNECTION_TOLERANCE_MM -> newEnd
                            else -> pt
                        }
                    }
                )
            }
            state.copy(
                project = p.copy(walls = updatedWalls, openings = updatedOpenings, rooms = updatedRooms),
                activeGuides = guides,
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun dragLabel(labelId: String, newPosMm: PointMm) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val label = project.labels.firstOrNull { it.id == labelId } ?: return
        if (label.isLocked) {
            showTransientBanner("Label is locked")
            return
        }
        ensureDragSnapshot()
        _uiState.update { state ->
            val p = state.project ?: return@update state
            state.copy(
                project = p.copy(labels = p.labels.map { if (it.id == labelId) it.copy(positionMm = newPosMm) else it }),
                saveStatus = SaveStatus.SAVING
            )
        }
    }

    fun updateWallProperties(
        wallId: String,
        name: String,
        exactLengthMm: Double?,
        thicknessMm: Double,
        colorArgb: Long,
        heightMm: Double? = null,
        updateHeight: Boolean = false
    ): String? {
        if (_uiState.value.isReadOnly) {
            val msg = "View-only access: editing disabled"
            showTransientBanner(msg)
            return msg
        }
        val project = _uiState.value.project ?: return null
        val existing = project.walls.firstOrNull { it.id == wallId } ?: return null
        if (existing.isLocked) {
            val msg = "Wall is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        if (exactLengthMm != null) {
            val lenErr = HeightValidationEngine.validatePositiveDimension(exactLengthMm, "Length")
            if (lenErr != null) {
                showTransientBanner(lenErr)
                return lenErr
            }
        }
        val thickErr = HeightValidationEngine.validatePositiveDimension(thicknessMm, "Thickness")
        if (thickErr != null) {
            showTransientBanner(thickErr)
            return thickErr
        }
        if (updateHeight) {
            val heightErr = HeightValidationEngine.validateWallHeight(existing, heightMm, project)
            if (heightErr != null) {
                showTransientBanner(heightErr)
                return heightErr
            }
        }
        mutateProject { current ->
            val updatedWalls = current.walls.map { wall ->
                if (wall.id != wallId) wall
                else {
                    val resized = if (exactLengthMm != null && abs(exactLengthMm - wall.lengthMm) > 0.5) {
                        GeometryEngine.resizeWallFromStart(wall, exactLengthMm)
                    } else wall
                    resized.copy(
                        name = name.trim(),
                        thicknessMm = thicknessMm.coerceAtMost(1200.0),
                        heightMm = if (updateHeight) heightMm else wall.heightMm,
                        colorArgb = colorArgb
                    )
                }
            }
            val updatedWall = updatedWalls.firstOrNull { it.id == wallId }
            val updatedOpenings = if (updatedWall != null) {
                current.openings.map { op ->
                    if (op.wallId != wallId) op
                    else {
                        val maxW = maxOf(100.0, updatedWall.lengthMm * 0.95)
                        val clampedW = op.widthMm.coerceAtMost(maxW)
                        op.copy(
                            widthMm = clampedW,
                            offsetAlongWallMm = ObjectSnapEngine.clampOpeningOffset(
                                op.offsetAlongWallMm,
                                clampedW,
                                updatedWall.lengthMm
                            )
                        )
                    }
                }
            } else current.openings
            current.copy(walls = updatedWalls, openings = updatedOpenings)
        }
        if (colorArgb != existing.colorArgb) {
            recordRecentColor(colorArgb)
        }
        return null
    }

    fun updateRoomProperties(
        roomId: String,
        name: String,
        colorArgb: Long,
        ceilingHeightMm: Double? = null
    ): String? {
        if (_uiState.value.isReadOnly) {
            val msg = "View-only access: editing disabled"
            showTransientBanner(msg)
            return msg
        }
        val project = _uiState.value.project ?: return null
        val room = project.rooms.firstOrNull { it.id == roomId } ?: return null
        if (room.isLocked) {
            val msg = "Room is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        if (ceilingHeightMm != null) {
            val ceilErr = HeightValidationEngine.validateRoomCeilingHeight(room, ceilingHeightMm, project)
            if (ceilErr != null) {
                showTransientBanner(ceilErr)
                return ceilErr
            }
        }
        mutateProject { current ->
            current.copy(
                rooms = current.rooms.map { r ->
                    if (r.id != roomId) r
                    else r.copy(
                        name = name.trim().ifEmpty { r.name },
                        ceilingHeightMm = ceilingHeightMm ?: r.ceilingHeightMm,
                        colorArgb = colorArgb
                    )
                }
            )
        }
        if (colorArgb != room.colorArgb) {
            recordRecentColor(colorArgb)
        }
        return null
    }

    /**
     * Resizes a rectangular room's Width or Length from numeric input in the project's unit system.
     * Anchors the top-left corner, moves the opposite wall, keeps connected walls, doors, and windows
     * attached, respects locks and read-only mode, and records an atomic undo snapshot.
     */
    fun resizeRoomDimension(
        roomId: String,
        axis: RoomDimensionAxis,
        inputText: String
    ): Boolean {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access — cannot resize rooms")
            return false
        }
        val project = _uiState.value.project ?: return false
        val targetMm = GeometryEngine.parseLengthInputToMm(inputText, project.settings.unitSystem)
        if (targetMm == null) {
            showTransientBanner("Enter a valid positive ${axis.label.lowercase()}")
            return false
        }
        return when (val result = RoomResizeEngine.resizeRectangularRoom(project, roomId, axis, targetMm)) {
            is RoomResizeResult.Blocked -> {
                showTransientBanner(result.reason)
                false
            }
            is RoomResizeResult.Success -> {
                if (result.project !== project) {
                    mutateProject { result.project }
                    val formatted = GeometryEngine.formatLength(
                        targetMm,
                        project.settings.unitSystem,
                        project.settings.dimensionDecimals
                    )
                    showTransientBanner("${axis.label} updated to $formatted")
                }
                true
            }
        }
    }

    fun updateLabelProperties(
        labelId: String,
        text: String,
        colorArgb: Long,
        heightMm: Double? = null,
        elevationMm: Double? = null
    ): String? {
        if (_uiState.value.isReadOnly) return "View-only access: editing disabled"
        val project = _uiState.value.project ?: return null
        val existing = project.labels.firstOrNull { it.id == labelId } ?: return null
        if (existing.isLocked) {
            val msg = "Label is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        val clean = text.trim()
        if (clean.isEmpty()) return "Label text cannot be empty."
        val targetH = heightMm ?: existing.heightMm
        val targetE = elevationMm ?: existing.elevationMm
        val ceilingMm = HeightValidationEngine.resolveCeilingAtPointMm(existing.positionMm, project.rooms, project.settings)
        val hErr = HeightValidationEngine.validateHeightAndElevation(
            targetH, targetE, ceilingMm, project.settings.unitSystem, project.settings.dimensionDecimals
        )
        if (hErr != null) {
            showTransientBanner(hErr)
            return hErr
        }
        mutateProject { current ->
            current.copy(
                labels = current.labels.map { label ->
                    if (label.id != labelId) label
                    else label.copy(text = clean, colorArgb = colorArgb, heightMm = targetH, elevationMm = targetE)
                }
            )
        }
        if (colorArgb != existing.colorArgb) {
            recordRecentColor(colorArgb)
        }
        return null
    }

    fun updateDimensionColor(dimensionId: String, colorArgb: Long) {
        updateDimensionProperties(dimensionId, colorArgb, null, null)
    }

    fun updateDimensionProperties(
        dimensionId: String,
        colorArgb: Long,
        heightMm: Double? = null,
        elevationMm: Double? = null
    ): String? {
        if (_uiState.value.isReadOnly) return "View-only access: editing disabled"
        val project = _uiState.value.project ?: return null
        val existing = project.dimensions.firstOrNull { it.id == dimensionId } ?: return null
        if (existing.isLocked) {
            val msg = "Dimension is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        val targetH = heightMm ?: existing.heightMm
        val targetE = elevationMm ?: existing.elevationMm
        val mid = PointMm((existing.startMm.x + existing.endMm.x) * 0.5, (existing.startMm.y + existing.endMm.y) * 0.5)
        val ceilingMm = HeightValidationEngine.resolveCeilingAtPointMm(mid, project.rooms, project.settings)
        val hErr = HeightValidationEngine.validateHeightAndElevation(
            targetH, targetE, ceilingMm, project.settings.unitSystem, project.settings.dimensionDecimals
        )
        if (hErr != null) {
            showTransientBanner(hErr)
            return hErr
        }
        mutateProject { current ->
            current.copy(
                dimensions = current.dimensions.map { dim ->
                    if (dim.id == dimensionId) dim.copy(colorArgb = colorArgb, heightMm = targetH, elevationMm = targetE) else dim
                }
            )
        }
        if (colorArgb != existing.colorArgb) {
            recordRecentColor(colorArgb)
        }
        return null
    }

    fun updateFreehandProperties(
        noteId: String,
        heightMm: Double,
        elevationMm: Double,
        colorArgb: Long? = null
    ): String? {
        if (_uiState.value.isReadOnly) return "View-only access: editing disabled"
        val project = _uiState.value.project ?: return null
        val existing = project.freehandNotes.firstOrNull { it.id == noteId } ?: return null
        if (existing.isLocked) {
            val msg = "Note is locked — unlock first to edit"
            showTransientBanner(msg)
            return msg
        }
        val anchor = existing.pointsMm.firstOrNull()?.toPointMm() ?: PointMm(0.0, 0.0)
        val ceilingMm = HeightValidationEngine.resolveCeilingAtPointMm(anchor, project.rooms, project.settings)
        val hErr = HeightValidationEngine.validateHeightAndElevation(
            heightMm, elevationMm, ceilingMm, project.settings.unitSystem, project.settings.dimensionDecimals
        )
        if (hErr != null) {
            showTransientBanner(hErr)
            return hErr
        }
        val nextColor = colorArgb?.let { ArchitecturalPalette.opaqueOf(it) } ?: existing.colorArgb
        mutateProject { current ->
            current.copy(
                freehandNotes = current.freehandNotes.map { note ->
                    if (note.id == noteId) note.copy(heightMm = heightMm, elevationMm = elevationMm, colorArgb = nextColor) else note
                }
            )
        }
        if (nextColor != existing.colorArgb) {
            recordRecentColor(nextColor)
        }
        return null
    }

    /**
     * Applies the project's configured DefaultHeightsMm to all existing unlocked rooms, openings,
     * and furniture items in a single undoable transaction.
     */
    fun applyDefaultHeightsToExisting() {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val project = _uiState.value.project ?: return
        val defaults = project.settings.defaultHeights
        mutateProject { current ->
            val updatedRooms = current.rooms.map { room ->
                if (room.isLocked) room else room.copy(ceilingHeightMm = defaults.ceilingHeightMm)
            }
            val wallsById = current.walls.associateBy { it.id }
            val updatedOpenings = current.openings.map { op ->
                if (op.isLocked) op else {
                    val hostWall = wallsById[op.wallId]
                    val maxH = if (hostWall != null) {
                        HeightValidationEngine.resolveWallEffectiveHeightMm(hostWall, updatedRooms, current.settings)
                    } else {
                        defaults.ceilingHeightMm
                    }
                    val targetElev = if (op.kind == OpeningKind.DOOR) defaults.doorElevationMm else defaults.windowElevationMm
                    val targetH = if (op.kind == OpeningKind.DOOR) defaults.doorHeightMm else defaults.windowHeightMm
                    val safeElev = targetElev.coerceIn(0.0, (maxH - 100.0).coerceAtLeast(0.0))
                    val safeH = targetH.coerceIn(100.0, (maxH - safeElev).coerceAtLeast(100.0))
                    op.copy(heightMm = safeH, sillHeightMm = safeElev)
                }
            }
            val updatedFurniture = current.furniture.map { item ->
                if (item.isLocked) item else {
                    val ceil = HeightValidationEngine.resolveCeilingAtPointMm(item.centerMm, updatedRooms, current.settings)
                    val targetElev = defaults.elevationFor(item.category).coerceIn(0.0, (ceil - 50.0).coerceAtLeast(0.0))
                    val targetH = defaults.heightFor(item.category).coerceIn(50.0, (ceil - targetElev).coerceAtLeast(50.0))
                    item.copy(heightMm = targetH, elevationMm = targetElev)
                }
            }
            val updatedLabels = current.labels.map { label ->
                if (label.isLocked) label else {
                    val ceil = HeightValidationEngine.resolveCeilingAtPointMm(label.positionMm, updatedRooms, current.settings)
                    val safeElev = defaults.labelElevationMm.coerceIn(0.0, (ceil - 10.0).coerceAtLeast(0.0))
                    val safeH = defaults.labelHeightMm.coerceIn(10.0, (ceil - safeElev).coerceAtLeast(10.0))
                    label.copy(heightMm = safeH, elevationMm = safeElev)
                }
            }
            val updatedDimensions = current.dimensions.map { dim ->
                if (dim.isLocked) dim else {
                    val mid = PointMm((dim.startMm.x + dim.endMm.x) * 0.5, (dim.startMm.y + dim.endMm.y) * 0.5)
                    val ceil = HeightValidationEngine.resolveCeilingAtPointMm(mid, updatedRooms, current.settings)
                    val safeElev = defaults.dimensionElevationMm.coerceIn(0.0, (ceil - 10.0).coerceAtLeast(0.0))
                    val safeH = defaults.dimensionHeightMm.coerceIn(10.0, (ceil - safeElev).coerceAtLeast(10.0))
                    dim.copy(heightMm = safeH, elevationMm = safeElev)
                }
            }
            val updatedNotes = current.freehandNotes.map { note ->
                if (note.isLocked) note else {
                    val anchor = note.pointsMm.firstOrNull()?.toPointMm() ?: PointMm(0.0, 0.0)
                    val ceil = HeightValidationEngine.resolveCeilingAtPointMm(anchor, updatedRooms, current.settings)
                    val safeElev = defaults.freehandElevationMm.coerceIn(0.0, (ceil - 10.0).coerceAtLeast(0.0))
                    val safeH = defaults.freehandHeightMm.coerceIn(10.0, (ceil - safeElev).coerceAtLeast(10.0))
                    note.copy(heightMm = safeH, elevationMm = safeElev)
                }
            }
            current.copy(
                rooms = updatedRooms,
                openings = updatedOpenings,
                furniture = updatedFurniture,
                labels = updatedLabels,
                dimensions = updatedDimensions,
                freehandNotes = updatedNotes
            )
        }
        showTransientBanner("Applied default heights to existing items")
    }

    fun deleteSelectedItems() {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val targets = _uiState.value.selectedTargets
        if (targets.isEmpty()) return
        if (isSelectionFullyLocked(project, targets)) {
            showTransientBanner("Selection is locked — unlock first to delete")
            return
        }
        val deletedWallIds = targets.filterIsInstance<SelectionTarget.WallTarget>()
            .map { it.wallId }
            .filter { id -> project.walls.firstOrNull { it.id == id }?.isLocked != true }
            .toSet()

        mutateProject { current ->
            current.copy(
                walls = current.walls.filterNot { it.id in deletedWallIds },
                openings = current.openings.filterNot {
                    it.wallId in deletedWallIds || (SelectionTarget.OpeningTarget(it.id) in targets && !it.isLocked)
                },
                furniture = current.furniture.filterNot { SelectionTarget.FurnitureTarget(it.id) in targets && !it.isLocked },
                rooms = current.rooms.filterNot { SelectionTarget.RoomTarget(it.id) in targets && !it.isLocked },
                labels = current.labels.filterNot { SelectionTarget.LabelTarget(it.id) in targets && !it.isLocked },
                freehandNotes = current.freehandNotes.filterNot { SelectionTarget.NoteTarget(it.id) in targets && !it.isLocked },
                dimensions = current.dimensions.filterNot { SelectionTarget.DimensionTarget(it.id) in targets && !it.isLocked }
            )
        }
        _uiState.update {
            it.copy(
                selectedTargets = emptySet(),
                showOptionsPanel = false,
                activeGuides = emptyList()
            )
        }
    }

    fun updateProjectSettings(transform: (ProjectSettings) -> ProjectSettings) {
        if (_uiState.value.isReadOnly) return
        val project = _uiState.value.project ?: return
        val nextSettings = transform(project.settings)
        val boardBgChanged = nextSettings.boardBackgroundPreset != project.settings.boardBackgroundPreset ||
            nextSettings.boardBackgroundColorArgb != project.settings.boardBackgroundColorArgb
        if (boardBgChanged) {
            mutateProject { current ->
                current.copy(settings = nextSettings)
            }
            flushSave()
        } else {
            val updated = project.copy(settings = nextSettings)
            hasUnsavedChanges = true
            _uiState.update { it.copy(project = updated, saveStatus = SaveStatus.SAVING) }
            flushSave()
        }
    }

    fun saveProjectSettingsAsGlobalDefaults() {
        val settings = _uiState.value.project?.settings ?: return
        viewModelScope.launch { prefsRepository.setDefaultProjectSettings(settings) }
    }

    fun resetProjectSettingsToGlobalDefaults() {
        if (_uiState.value.isReadOnly) return
        viewModelScope.launch {
            val defaults = prefsRepository.defaultProjectSettings.first()
            updateProjectSettings { defaults }
        }
    }

    // -------------------------------------------------------------------------
    // Undo / Redo & Autosave
    // -------------------------------------------------------------------------

    fun undo() {
        if (_uiState.value.isReadOnly) return
        val current = _uiState.value.project ?: return
        if (undoStack.isEmpty()) return
        val previous = undoStack.removeLast()
        redoStack.addLast(current)
        if (redoStack.size > MAX_UNDO_STEPS) redoStack.removeFirst()

        _uiState.update {
            it.copy(
                project = previous,
                selectedTargets = emptySet(),
                showOptionsPanel = false,
                activeGuides = emptyList(),
                activeWallUndoConversion = null,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                undoCount = undoStack.size,
                saveStatus = SaveStatus.SAVING
            )
        }
        scheduleDebouncedSave(previous)
    }

    fun redo() {
        if (_uiState.value.isReadOnly) return
        val current = _uiState.value.project ?: return
        if (redoStack.isEmpty()) return
        val next = redoStack.removeLast()
        undoStack.addLast(current)
        if (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()

        _uiState.update {
            it.copy(
                project = next,
                selectedTargets = emptySet(),
                showOptionsPanel = false,
                activeGuides = emptyList(),
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                undoCount = undoStack.size,
                saveStatus = SaveStatus.SAVING
            )
        }
        scheduleDebouncedSave(next)
    }

    /**
     * Immediately flushes any pending or in-progress edits to the device database.
     * Runs on an uncancelled background scope so minimising or closing the app never drops edits.
     * Skips writing if the plan was only viewed without edits (avoiding spurious syncs or date bumps).
     */
    fun flushSave(force: Boolean = false) {
        if (_uiState.value.isReadOnly) return
        val hasPendingWork = force ||
            hasUnsavedChanges ||
            activeDragSnapshotTaken ||
            _uiState.value.saveStatus == SaveStatus.SAVING
        if (!hasPendingWork) return
        autosaveJob?.cancel()
        val project = _uiState.value.project ?: return
        val gen = saveGeneration.incrementAndGet()
        hasUnsavedChanges = true
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        autosaveJob = emergencySaveScope.launch {
            val savedOk = withContext(NonCancellable) {
                persistMutex.withLock {
                    if (gen < saveGeneration.get()) {
                        return@withLock false
                    }
                    runCatching {
                        projectRepository.saveProject(project)
                    }.isSuccess
                }
            }
            if (savedOk && gen == saveGeneration.get()) {
                hasUnsavedChanges = false
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            }
        }
    }

    /**
     * Suspends until the current project state is written to Room SQLite.
     */
    suspend fun flushSaveNow(): Boolean {
        if (_uiState.value.isReadOnly) return true
        autosaveJob?.cancel()
        val project = _uiState.value.project ?: return false
        val gen = saveGeneration.incrementAndGet()
        hasUnsavedChanges = true
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        val savedOk = withContext(NonCancellable) {
            persistMutex.withLock {
                if (gen < saveGeneration.get()) {
                    return@withLock false
                }
                runCatching {
                    projectRepository.saveProject(project)
                }.isSuccess
            }
        }
        if (savedOk && gen == saveGeneration.get()) {
            hasUnsavedChanges = false
            _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
        }
        return savedOk
    }

    private fun ensureDragSnapshot() {
        if (_uiState.value.isReadOnly) return
        if (!activeDragSnapshotTaken) {
            val current = _uiState.value.project ?: return
            pushUndoSnapshot(current)
            activeDragSnapshotTaken = true
        }
        hasUnsavedChanges = true
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
    }

    private fun pushUndoSnapshot(snapshot: Project) {
        undoStack.addLast(snapshot)
        if (undoStack.size > MAX_UNDO_STEPS) undoStack.removeFirst()
        redoStack.clear()
        _uiState.update {
            it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false, undoCount = undoStack.size)
        }
    }

    private fun mutateProject(transform: (Project) -> Project) {
        if (_uiState.value.isReadOnly) {
            showTransientBanner("View-only access: editing disabled")
            return
        }
        val current = _uiState.value.project ?: return
        pushUndoSnapshot(current)
        val updated = transform(current)
        hasUnsavedChanges = true
        _uiState.update { it.copy(project = updated, saveStatus = SaveStatus.SAVING) }
        scheduleDebouncedSave(updated)
    }

    private fun removeTargetFromSelection(target: SelectionTarget) {
        _uiState.update { it.copy(selectedTargets = it.selectedTargets - target) }
    }

    /**
     * Auto-saves automatically a short moment after editing stops, batching rapid edits cleanly.
     */
    private fun scheduleDebouncedSave(project: Project, delayMs: Long = AUTOSAVE_DEBOUNCE_MS) {
        if (_uiState.value.isReadOnly) return
        autosaveJob?.cancel()
        val gen = saveGeneration.incrementAndGet()
        hasUnsavedChanges = true
        autosaveJob = emergencySaveScope.launch {
            if (delayMs > 0L) {
                delay(delayMs)
            }
            val savedOk = withContext(NonCancellable) {
                persistMutex.withLock {
                    if (gen < saveGeneration.get()) {
                        return@withLock false
                    }
                    runCatching {
                        projectRepository.saveProject(project)
                    }.isSuccess
                }
            }
            if (savedOk && gen == saveGeneration.get()) {
                hasUnsavedChanges = false
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            }
        }
    }

    private fun showTransientBanner(message: String) {
        _uiState.update { it.copy(infoBannerMessage = message) }
        bannerClearJob?.cancel()
        bannerClearJob = viewModelScope.launch {
            delay(2800L)
            _uiState.update { state ->
                if (state.infoBannerMessage == message) state.copy(infoBannerMessage = null) else state
            }
        }
    }

    override fun onCleared() {
        val pendingProject = _uiState.value.project
        val shouldPersist = !_uiState.value.isReadOnly &&
            (hasUnsavedChanges || activeDragSnapshotTaken || _uiState.value.saveStatus == SaveStatus.SAVING)
        autosaveJob?.cancel()
        if (shouldPersist && pendingProject != null) {
            val gen = saveGeneration.incrementAndGet()
            emergencySaveScope.launch {
                persistMutex.withLock {
                    if (gen == saveGeneration.get()) {
                        runCatching { projectRepository.saveProject(pendingProject) }
                    }
                }
            }
        }
        super.onCleared()
    }

    companion object {
        const val MAX_UNDO_STEPS = 64
        const val MORPH_DURATION_MS = 150L
        const val AUTOSAVE_DEBOUNCE_MS = 450L
        const val CORNER_CONNECTION_TOLERANCE_MM = 25.0
    }

    class Factory(
        private val projectId: String,
        private val projectRepository: ProjectRepository,
        private val prefsRepository: AppPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EditorViewModel(projectId, projectRepository, prefsRepository) as T
        }
    }
}
