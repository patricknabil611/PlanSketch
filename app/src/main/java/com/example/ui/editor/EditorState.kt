package com.example.ui.editor

import androidx.compose.ui.geometry.Offset
import com.example.model.AlignmentGuideLine
import com.example.model.EditorTool
import com.example.model.HandednessMode
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.SPenBarrelAction
import com.example.model.SPenDoubleTapAction
import com.example.model.SelectionTarget
import com.example.model.SnapPreviewKind
import com.example.model.StrokePointMm

enum class SaveStatus {
    SAVED,
    SAVING
}

data class HoverCursorState(
    val worldMm: PointMm,
    val snappedMm: PointMm,
    val screenPx: Offset,
    val snapKind: SnapPreviewKind = SnapPreviewKind.NONE,
    val isEndpointMagnet: Boolean = false,
    val isEraserHover: Boolean = false
)

data class WallMorphAnimation(
    val wallId: String,
    val resampledRawMm: List<PointMm>,
    val resampledTargetMm: List<PointMm>,
    val thicknessMm: Double,
    val colorArgb: Long,
    val startedAtMs: Long
)

data class WallUndoConversion(
    val id: Long = System.nanoTime(),
    val wallId: String,
    val rawStroke: List<StrokePointMm>,
    val formattedLength: String
)

data class PendingRoomPrompt(
    val polygonMm: List<PointMm>,
    val areaSqM: Double
)

data class PendingLabelPrompt(
    val positionMm: PointMm
)

data class PendingCalibrationPrompt(
    val point1Mm: PointMm,
    val point2Mm: PointMm,
    val currentDistanceMm: Double
)

data class CalibrationCameraAdjustment(
    val id: Long = System.nanoTime(),
    val anchorMm: PointMm,
    val scaleFactor: Double
)

data class EditorUiState(
    val isLoading: Boolean = true,
    val projectUnavailable: Boolean = false,
    val project: Project? = null,
    val activeTool: EditorTool = EditorTool.WALL,
    val previousTool: EditorTool = EditorTool.SELECT,
    val selectedTargets: Set<SelectionTarget> = emptySet(),
    val isMultiSelectMode: Boolean = false,
    val hasClipboard: Boolean = false,
    val activeGuides: List<AlignmentGuideLine> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoCount: Int = 0,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val sPenOnlyMode: Boolean = true,
    val isStylusPanMode: Boolean = false,
    val sPenBarrelAction: SPenBarrelAction = SPenBarrelAction.TOGGLE_PAN_DRAW,
    val sPenDoubleTapAction: SPenDoubleTapAction = SPenDoubleTapAction.SWITCH_LAST_TOOL,
    val hapticsEnabled: Boolean = true,
    val oneHandedMode: Boolean = true,
    val handednessMode: HandednessMode = HandednessMode.RIGHT,
    val isStylusDetected: Boolean = false,
    val isPalmRejectionActive: Boolean = false,
    val showFirstLaunchHints: Boolean = false,
    val showSettingsScreen: Boolean = false,
    val showExportScreen: Boolean = false,
    val showFurnitureLibrary: Boolean = false,
    val showSummaryPanel: Boolean = false,
    val showVersionHistory: Boolean = false,
    val dimensionAnchorMm: PointMm? = null,
    val calibrationPoint1Mm: PointMm? = null,
    val pendingCalibrationPrompt: PendingCalibrationPrompt? = null,
    val calibrationCameraAdjustment: CalibrationCameraAdjustment? = null,
    val pendingRoomPrompt: PendingRoomPrompt? = null,
    val pendingLabelPrompt: PendingLabelPrompt? = null,
    val activeWallUndoConversion: WallUndoConversion? = null,
    val wallMorphAnimation: WallMorphAnimation? = null,
    val infoBannerMessage: String? = null,
    val userRole: com.example.model.CollaboratorRole = com.example.model.CollaboratorRole.OWNER,
    val isReadOnly: Boolean = false,
    val is3DMode: Boolean = false
) {
    val singleSelection: SelectionTarget?
        get() = selectedTargets.singleOrNull()
}
