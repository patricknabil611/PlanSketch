package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ControlPointDuplicate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.geometry.HeightValidationEngine
import com.example.geometry.RoomDimensionAxis
import com.example.geometry.RoomResizeEngine
import com.example.model.AlignOption
import com.example.model.ArchitecturalPalette
import com.example.model.DimensionLine
import com.example.model.DistributeOption
import com.example.model.FreehandNote
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.SelectionTarget
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.common.planSketchChipBorder
import com.example.ui.common.planSketchChipColors
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import kotlin.math.abs

internal val OptionsTitleColorKey = SemanticsPropertyKey<Color>("OptionsTitleColor")
internal val OptionsDuplicateIconTintKey = SemanticsPropertyKey<Color>("OptionsDuplicateIconTint")
internal val AngleLabelLineCountKey = SemanticsPropertyKey<Int>("AngleLabelLineCount")

/**
 * Single unified compact bottom properties panel used in both 2D and 3D views.
 *
 * - Takes at most 20% of screen height ([maxHeight]).
 * - Top row: element name, Duplicate, Copy, Multi-select, Lock, Delete, Close.
 * - Below: compact, vertically scrollable dimension/height/elevation stepper fields & colors,
 *   with inline validation errors and Apply pinned & always visible.
 */
@Composable
fun CompactElementOptionsPanel(
    project: Project,
    selectedTargets: Set<SelectionTarget>,
    isMultiSelectMode: Boolean,
    isSelectionLocked: Boolean,
    hasClipboard: Boolean,
    maxHeight: Dp,
    isWideLayout: Boolean,
    onUpdateWall: (wallId: String, name: String, exactLengthMm: Double?, thicknessMm: Double, colorArgb: Long, heightMm: Double?, updateHeight: Boolean) -> String?,
    onUpdateOpening: (openingId: String, widthMm: Double, heightMm: Double, sillHeightMm: Double, colorArgb: Long?, updateColor: Boolean) -> String?,
    onFlipDoorSwing: (openingId: String) -> Unit,
    onFlipDoorHinge: (openingId: String) -> Unit,
    onUpdateFurniture: (furnitureId: String, name: String, widthMm: Double, depthMm: Double, rotationDeg: Float, colorArgb: Long, heightMm: Double, elevationMm: Double, fillOpacity: Float?) -> String?,
    onRotateFurnitureBy: (furnitureId: String, deltaDeg: Float) -> Unit,
    onUpdateRoom: (roomId: String, name: String, colorArgb: Long, ceilingHeightMm: Double) -> String?,
    onResizeRoomDimension: (roomId: String, axis: RoomDimensionAxis, inputText: String) -> Boolean,
    onUpdateLabel: (labelId: String, text: String, colorArgb: Long, heightMm: Double, elevationMm: Double) -> String?,
    onUpdateDimension: (dimensionId: String, colorArgb: Long, heightMm: Double, elevationMm: Double) -> String?,
    onUpdateFreehand: (noteId: String, heightMm: Double, elevationMm: Double, colorArgb: Long?) -> String?,
    recentColors: List<Long> = emptyList(),
    onRecolorSelected: (colorArgb: Long, fillOpacity: Float?) -> Unit = { _, _ -> },
    onApplyColorToAllOfType: (SelectionTarget, Long, Float?) -> Unit = { _, _, _ -> },
    onResetSelectedColors: () -> Unit = {},
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onToggleLock: () -> Unit,
    onAlignSelected: (AlignOption) -> Unit,
    onDistributeSelected: (DistributeOption) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedTargets.isEmpty()) return

    val title = remember(project, selectedTargets) {
        resolveOptionsPanelTitle(project, selectedTargets)
    }

    val panelShape = if (isWideLayout) {
        RoundedCornerShape(20.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    }

    Surface(
        shape = panelShape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 8.dp,
        modifier = modifier
            .then(
                if (isWideLayout) {
                    Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                } else {
                    Modifier.fillMaxWidth()
                }
            )
            .heightIn(max = maxHeight)
            .testTag("element_options_panel")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top Row: Element Name + Duplicate, Copy, Multi-select, Lock, Delete, Close
            CompactOptionsTopRow(
                title = title,
                isMultiSelectMode = isMultiSelectMode,
                isSelectionLocked = isSelectionLocked,
                onDuplicate = onDuplicate,
                onCopy = onCopy,
                onToggleMultiSelect = onToggleMultiSelect,
                onToggleLock = onToggleLock,
                onDelete = onDelete,
                onClose = onClose
            )

            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )

            val bodyModifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)

            if (selectedTargets.size > 1) {
                MultiSelectOptionsBody(
                    count = selectedTargets.size,
                    selectedTargets = selectedTargets,
                    recentColors = recentColors,
                    hasClipboard = hasClipboard,
                    onPaste = onPaste,
                    onRecolorSelected = onRecolorSelected,
                    onResetColors = onResetSelectedColors,
                    onAlign = onAlignSelected,
                    onDistribute = onDistributeSelected,
                    modifier = bodyModifier
                )
            } else {
                when (val selection = selectedTargets.first()) {
                    is SelectionTarget.WallTarget -> {
                        val wall = project.walls.firstOrNull { it.id == selection.wallId }
                        if (wall != null) {
                            WallOptionsBody(
                                wall = wall,
                                rooms = project.rooms,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onApplyColorToAll = { color -> onApplyColorToAllOfType(selection, color, null) },
                                onResetColor = onResetSelectedColors,
                                onApply = { name, lenMm, thickMm, color, heightMm, updateHeight ->
                                    onUpdateWall(wall.id, name, lenMm, thickMm, color, heightMm, updateHeight)
                                },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.OpeningTarget -> {
                        val opening = project.openings.firstOrNull { it.id == selection.openingId }
                        if (opening != null) {
                            OpeningOptionsBody(
                                opening = opening,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onFlipSwing = { onFlipDoorSwing(opening.id) },
                                onFlipHinge = { onFlipDoorHinge(opening.id) },
                                onApplyColorToAll = { color -> onApplyColorToAllOfType(selection, color, null) },
                                onResetColor = onResetSelectedColors,
                                onApply = { w, h, sill, color, updateColor ->
                                    onUpdateOpening(opening.id, w, h, sill, color, updateColor)
                                },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.FurnitureTarget -> {
                        val item = project.furniture.firstOrNull { it.id == selection.furnitureId }
                        if (item != null) {
                            FurnitureOptionsBody(
                                item = item,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onRotateBy = { delta -> onRotateFurnitureBy(item.id, delta) },
                                onApplyColorToAll = { color, opacity -> onApplyColorToAllOfType(selection, color, opacity) },
                                onResetColor = onResetSelectedColors,
                                onApply = { name, w, d, rot, color, h, elev, opacity ->
                                    onUpdateFurniture(item.id, name, w, d, rot, color, h, elev, opacity)
                                },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.RoomTarget -> {
                        val room = project.rooms.firstOrNull { it.id == selection.roomId }
                        if (room != null) {
                            RoomOptionsBody(
                                room = room,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onApplyColorToAll = { color, opacity -> onApplyColorToAllOfType(selection, color, opacity) },
                                onResetColor = onResetSelectedColors,
                                onApply = { name, color, ceilingMm, widthInput, lengthInput ->
                                    val roomErr = onUpdateRoom(room.id, name, color, ceilingMm)
                                    if (roomErr != null) {
                                        roomErr
                                    } else {
                                        var resizeErr: String? = null
                                        if (widthInput != null) {
                                            if (!onResizeRoomDimension(room.id, RoomDimensionAxis.WIDTH, widthInput)) {
                                                resizeErr = "Width must be greater than 0."
                                            }
                                        }
                                        if (resizeErr == null && lengthInput != null) {
                                            if (!onResizeRoomDimension(room.id, RoomDimensionAxis.LENGTH, lengthInput)) {
                                                resizeErr = "Length must be greater than 0."
                                            }
                                        }
                                        resizeErr
                                    }
                                },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.LabelTarget -> {
                        val label = project.labels.firstOrNull { it.id == selection.labelId }
                        if (label != null) {
                            LabelOptionsBody(
                                label = label,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onApplyColorToAll = { color -> onApplyColorToAllOfType(selection, color, null) },
                                onResetColor = onResetSelectedColors,
                                onApply = { text, color, h, elev -> onUpdateLabel(label.id, text, color, h, elev) },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.DimensionTarget -> {
                        val dim = project.dimensions.firstOrNull { it.id == selection.dimensionId }
                        if (dim != null) {
                            DimensionOptionsBody(
                                dimension = dim,
                                settings = project.settings,
                                recentColors = recentColors,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onApplyColorToAll = { color -> onApplyColorToAllOfType(selection, color, null) },
                                onResetColor = onResetSelectedColors,
                                onApply = { color, h, elev -> onUpdateDimension(dim.id, color, h, elev) },
                                modifier = bodyModifier
                            )
                        }
                    }
                    is SelectionTarget.NoteTarget -> {
                        val note = project.freehandNotes.firstOrNull { it.id == selection.noteId }
                        if (note != null) {
                            FreehandOptionsBody(
                                note = note,
                                settings = project.settings,
                                recentColors = recentColors,
                                isLocked = isSelectionLocked,
                                hasClipboard = hasClipboard,
                                onPaste = onPaste,
                                onApplyColorToAll = { color -> onApplyColorToAllOfType(selection, color, null) },
                                onResetColor = onResetSelectedColors,
                                onApply = { h, elev, color -> onUpdateFreehand(note.id, h, elev, color) },
                                modifier = bodyModifier
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun resolveOptionsPanelTitle(project: Project, selectedTargets: Set<SelectionTarget>): String {
    if (selectedTargets.size > 1) return "${selectedTargets.size} items"
    return when (val target = selectedTargets.first()) {
        is SelectionTarget.WallTarget -> {
            val wall = project.walls.firstOrNull { it.id == target.wallId }
            wall?.name?.takeIf { it.isNotBlank() } ?: "Wall"
        }
        is SelectionTarget.OpeningTarget -> {
            val opening = project.openings.firstOrNull { it.id == target.openingId }
            opening?.kind?.displayName ?: "Opening"
        }
        is SelectionTarget.FurnitureTarget -> {
            val item = project.furniture.firstOrNull { it.id == target.furnitureId }
            item?.category?.defaultName ?: "Furniture"
        }
        is SelectionTarget.RoomTarget -> {
            val room = project.rooms.firstOrNull { it.id == target.roomId }
            room?.name?.takeIf { it.isNotBlank() } ?: "Room"
        }
        is SelectionTarget.LabelTarget -> "Label"
        is SelectionTarget.DimensionTarget -> "Dimension"
        is SelectionTarget.NoteTarget -> "Freehand"
    }
}

@Composable
private fun CompactOptionsTopRow(
    title: String,
    isMultiSelectMode: Boolean,
    isSelectionLocked: Boolean,
    onDuplicate: () -> Unit,
    onCopy: () -> Unit,
    onToggleMultiSelect: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val titleColor = MaterialTheme.colorScheme.onSurface
    val iconColor = MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 2.dp)
            .testTag("options_panel_top_row"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .widthIn(min = 68.dp)
                .padding(end = 4.dp)
                .testTag("options_panel_title")
                .semantics { this[OptionsTitleColorKey] = titleColor }
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onDuplicate,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_duplicate_button")
                    .semantics { this[OptionsDuplicateIconTintKey] = iconColor }
            ) {
                Icon(
                    imageVector = Icons.Outlined.ControlPointDuplicate,
                    contentDescription = "Duplicate",
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_copy_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy",
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onToggleMultiSelect,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_multiselect_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.SelectAll,
                    contentDescription = "Multi-select",
                    tint = if (isMultiSelectMode) MaterialTheme.colorScheme.primary else iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onToggleLock,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_lock_button")
            ) {
                Icon(
                    imageVector = if (isSelectionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    contentDescription = if (isSelectionLocked) "Unlock" else "Lock",
                    tint = if (isSelectionLocked) MaterialTheme.colorScheme.primary else iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_delete_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("options_close_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_inspector),
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactOptionsBodyScaffold(
    validationError: String?,
    onApply: (() -> Unit)?,
    modifier: Modifier = Modifier,
    scrollableContent: @Composable () -> Unit
) {
    Column(modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        if (validationError != null) {
            OptionsValidationErrorBanner(
                message = validationError,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .testTag("options_panel_scroll_body"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                scrollableContent()
            }

            if (onApply != null) {
                Button(
                    onClick = onApply,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("options_apply_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_apply),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun WallOptionsBody(
    wall: Wall,
    rooms: List<Room>,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onApplyColorToAll: (Long) -> Unit,
    onResetColor: () -> Unit,
    onApply: (name: String, exactLengthMm: Double?, thicknessMm: Double, colorArgb: Long, heightMm: Double?, updateHeight: Boolean) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals
    val resolvedCeilingMm = remember(wall.id, wall.startMm, wall.endMm, rooms, settings) {
        HeightValidationEngine.resolveCeilingForWallMm(wall, rooms, settings)
    }

    var name by remember(wall.id, wall.name) { mutableStateOf(wall.name) }
    var lengthText by remember(wall.id, wall.lengthMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(wall.lengthMm, unitSystem, decimals))
    }
    var thicknessText by remember(wall.id, wall.thicknessMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(wall.thicknessMm, unitSystem, decimals))
    }
    var useAutoHeight by remember(wall.id, wall.heightMm) { mutableStateOf(wall.heightMm == null) }
    var heightText by remember(wall.id, wall.heightMm, resolvedCeilingMm, unitSystem, decimals) {
        mutableStateOf(
            GeometryEngine.formatNumericLength(wall.heightMm ?: resolvedCeilingMm, unitSystem, decimals)
        )
    }
    var colorArgb by remember(wall.id, wall.colorArgb) { mutableLongStateOf(wall.colorArgb) }
    var validationError by remember(wall.id) { mutableStateOf<String?>(null) }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val parsedLen = GeometryEngine.parseSignedLengthInputToMm(lengthText, unitSystem)
            if (parsedLen == null) {
                validationError = "Enter a valid length."
                return@CompactOptionsBodyScaffold
            }
            val parsedThick = GeometryEngine.parseSignedLengthInputToMm(thicknessText, unitSystem)
            if (parsedThick == null) {
                validationError = "Enter a valid thickness."
                return@CompactOptionsBodyScaffold
            }
            val parsedHeight: Double? = if (useAutoHeight) {
                null
            } else {
                val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
                if (h == null) {
                    validationError = "Enter a valid wall height."
                    return@CompactOptionsBodyScaffold
                }
                h
            }
            validationError = onApply(name, parsedLen, parsedThick, colorArgb, parsedHeight, true)
        },
        modifier = modifier
    ) {
        CompactLabeledField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = "Name",
            inputTag = "wall_name_input",
            modifier = Modifier.fillMaxWidth()
        )

        CompactStepperRow(
            label = "Length",
            valueText = lengthText,
            onValueTextChange = { lengthText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "wall_length_input",
            fallbackMm = wall.lengthMm
        )

        CompactStepperRow(
            label = "Thick",
            valueText = thicknessText,
            onValueTextChange = { thicknessText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "wall_thickness_input",
            fineStep = true,
            fallbackMm = wall.thicknessMm
        )

        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = {
                useAutoHeight = false
                heightText = it
                validationError = null
            },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "wall_height_input",
            fallbackMm = wall.heightMm ?: resolvedCeilingMm,
            trailingContent = {
                FilterChip(
                    selected = useAutoHeight,
                    onClick = {
                        useAutoHeight = !useAutoHeight
                        if (useAutoHeight) {
                            heightText = GeometryEngine.formatNumericLength(resolvedCeilingMm, unitSystem, decimals)
                        }
                        validationError = null
                    },
                    label = { Text("Auto", maxLines = 1, softWrap = false) },
                    shape = RoundedCornerShape(10.dp),
                    colors = planSketchChipColors(),
                    border = planSketchChipBorder(useAutoHeight),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("wall_height_auto_chip")
                )
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val currentThickMm = GeometryEngine.parseSignedLengthInputToMm(thicknessText, unitSystem) ?: wall.thicknessMm
            listOf(100.0, 150.0, 200.0, 250.0).forEach { preset ->
                val isSelected = abs(currentThickMm - preset) < 2.0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        thicknessText = GeometryEngine.formatNumericLength(preset, unitSystem, decimals)
                        validationError = null
                    },
                    label = {
                        Text(
                            GeometryEngine.formatLength(preset, unitSystem, decimals),
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = planSketchChipColors(),
                    border = planSketchChipBorder(isSelected),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            if (hasClipboard) {
                CompactPasteChip(onPaste = onPaste)
            }
        }

        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb) },
            applyAllLabel = "Apply to all walls",
            onResetToDefault = {
                colorArgb = ArchitecturalPalette.WALL_SLATE
                onResetColor()
            },
            testTagPrefix = "wall_color"
        )
    }
}

@Composable
private fun OpeningOptionsBody(
    opening: WallOpening,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onFlipSwing: () -> Unit,
    onFlipHinge: () -> Unit,
    onApplyColorToAll: (Long) -> Unit,
    onResetColor: () -> Unit,
    onApply: (widthMm: Double, heightMm: Double, sillHeightMm: Double, colorArgb: Long?, updateColor: Boolean) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals
    var widthText by remember(opening.id, opening.widthMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(opening.widthMm, unitSystem, decimals))
    }
    var heightText by remember(opening.id, opening.heightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(opening.heightMm, unitSystem, decimals))
    }
    var sillText by remember(opening.id, opening.sillHeightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(opening.sillHeightMm, unitSystem, decimals))
    }
    var customColorArgb by remember(opening.id, opening.colorArgb) {
        mutableStateOf(opening.colorArgb)
    }
    val effectiveColorArgb = customColorArgb ?: ArchitecturalPalette.defaultColorForOpening(opening.kind)
    var validationError by remember(opening.id) { mutableStateOf<String?>(null) }

    val presets = if (opening.kind == OpeningKind.DOOR) {
        listOf(800.0, 900.0, 1000.0, 1200.0)
    } else {
        listOf(900.0, 1200.0, 1500.0, 1800.0)
    }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val w = GeometryEngine.parseSignedLengthInputToMm(widthText, unitSystem)
            if (w == null) {
                validationError = "Enter a valid width."
                return@CompactOptionsBodyScaffold
            }
            val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
            if (h == null) {
                validationError = "Enter a valid height."
                return@CompactOptionsBodyScaffold
            }
            val sill = GeometryEngine.parseSignedLengthInputToMm(sillText, unitSystem)
            if (sill == null) {
                validationError = "Enter a valid elevation."
                return@CompactOptionsBodyScaffold
            }
            validationError = onApply(w, h, sill, customColorArgb, true)
        },
        modifier = modifier
    ) {
        CompactStepperRow(
            label = "Width",
            valueText = widthText,
            onValueTextChange = { widthText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "opening_width_input",
            fallbackMm = opening.widthMm
        )
        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = { heightText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "opening_height_input",
            fallbackMm = opening.heightMm
        )
        CompactStepperRow(
            label = "Elev",
            valueText = sillText,
            onValueTextChange = { sillText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "opening_sill_input",
            allowZero = true,
            fallbackMm = opening.sillHeightMm
        )

        if (opening.kind == OpeningKind.DOOR) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onFlipSwing,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("door_flip_swing_button")
                ) {
                    Icon(
                        Icons.Outlined.Flip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " Swing",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onFlipHinge,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("door_flip_hinge_button")
                ) {
                    Icon(
                        Icons.Outlined.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " Hinge",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val currentW = GeometryEngine.parseSignedLengthInputToMm(widthText, unitSystem) ?: opening.widthMm
            presets.forEach { preset ->
                val isSelected = abs(currentW - preset) < 5.0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        widthText = GeometryEngine.formatNumericLength(preset, unitSystem, decimals)
                        validationError = null
                    },
                    label = {
                        Text(
                            GeometryEngine.formatLength(preset, unitSystem, decimals),
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = planSketchChipColors(),
                    border = planSketchChipBorder(isSelected),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            if (hasClipboard) {
                CompactPasteChip(onPaste = onPaste)
            }
        }

        FigureColorControlsSection(
            selectedColorArgb = effectiveColorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            onSelectColor = { customColorArgb = ArchitecturalPalette.opaqueOf(it) },
            onApplyToAllOfType = { onApplyColorToAll(effectiveColorArgb) },
            applyAllLabel = if (opening.kind == OpeningKind.DOOR) "Apply to all doors" else "Apply to all windows",
            onResetToDefault = {
                customColorArgb = null
                onResetColor()
            },
            testTagPrefix = "opening_color"
        )
    }
}

@Composable
private fun FurnitureOptionsBody(
    item: FurnitureItem,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onRotateBy: (Float) -> Unit,
    onApplyColorToAll: (Long, Float) -> Unit,
    onResetColor: () -> Unit,
    onApply: (name: String, widthMm: Double, depthMm: Double, rotationDeg: Float, colorArgb: Long, heightMm: Double, elevationMm: Double, fillOpacity: Float?) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals

    var name by remember(item.id, item.name) { mutableStateOf(item.name) }
    var widthText by remember(item.id, item.widthMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(item.widthMm, unitSystem, decimals))
    }
    var depthText by remember(item.id, item.depthMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(item.depthMm, unitSystem, decimals))
    }
    var heightText by remember(item.id, item.heightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(item.heightMm, unitSystem, decimals))
    }
    var elevationText by remember(item.id, item.elevationMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(item.elevationMm, unitSystem, decimals))
    }
    var rotationText by remember(item.id, item.rotationDeg) { mutableStateOf(item.rotationDeg.toInt().toString()) }
    var colorArgb by remember(item.id, item.colorArgb) { mutableLongStateOf(item.colorArgb) }
    var fillOpacity by remember(item.id, item.fillOpacity) { mutableFloatStateOf(item.fillOpacity) }
    var angleLabelLineCount by remember { mutableStateOf(1) }
    var validationError by remember(item.id) { mutableStateOf<String?>(null) }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val w = GeometryEngine.parseSignedLengthInputToMm(widthText, unitSystem)
            if (w == null) {
                validationError = "Enter a valid width."
                return@CompactOptionsBodyScaffold
            }
            val d = GeometryEngine.parseSignedLengthInputToMm(depthText, unitSystem)
            if (d == null) {
                validationError = "Enter a valid length."
                return@CompactOptionsBodyScaffold
            }
            val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
            if (h == null) {
                validationError = "Enter a valid height."
                return@CompactOptionsBodyScaffold
            }
            val elev = GeometryEngine.parseSignedLengthInputToMm(elevationText, unitSystem)
            if (elev == null) {
                validationError = "Enter a valid elevation."
                return@CompactOptionsBodyScaffold
            }
            val rot = rotationText.toFloatOrNull() ?: item.rotationDeg
            validationError = onApply(name, w, d, rot, colorArgb, h, elev, fillOpacity)
        },
        modifier = modifier
    ) {
        CompactLabeledField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = "Name",
            inputTag = "furniture_name_input",
            modifier = Modifier.fillMaxWidth()
        )
        CompactStepperRow(
            label = "Width",
            valueText = widthText,
            onValueTextChange = { widthText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "furniture_width_input",
            fallbackMm = item.widthMm
        )
        CompactStepperRow(
            label = "Length",
            valueText = depthText,
            onValueTextChange = { depthText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "furniture_depth_input",
            fallbackMm = item.depthMm
        )
        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = { heightText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "furniture_height_input",
            fallbackMm = item.heightMm
        )
        CompactStepperRow(
            label = "Elev",
            valueText = elevationText,
            onValueTextChange = { elevationText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "furniture_elevation_input",
            allowZero = true,
            fallbackMm = item.elevationMm
        )

        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CompactLabeledField(
                value = rotationText,
                onValueChange = { rotationText = it; validationError = null },
                label = "Angle °",
                keyboardType = KeyboardType.Number,
                inputTag = "furniture_angle_input",
                onLabelLineCount = { angleLabelLineCount = it },
                inputExtraSemantics = { this[AngleLabelLineCountKey] = angleLabelLineCount },
                modifier = Modifier.width(108.dp)
            )
            val extColors = LocalPlanSketchColors.current
            val chipColors = SuggestionChipDefaults.suggestionChipColors(
                containerColor = extColors.inputBackground,
                labelColor = MaterialTheme.colorScheme.onSurface,
                iconContentColor = MaterialTheme.colorScheme.primary
            )
            val chipBorder = BorderStroke(1.dp, extColors.inputBorder)
            SuggestionChip(
                onClick = { onRotateBy(-90f) },
                label = { Text("-90°", maxLines = 1, softWrap = false) },
                shape = RoundedCornerShape(12.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            SuggestionChip(
                onClick = { onRotateBy(90f) },
                icon = {
                    Icon(
                        Icons.Outlined.Rotate90DegreesCw,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = { Text("+90°", maxLines = 1, softWrap = false) },
                shape = RoundedCornerShape(12.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("furniture_rotate_90_button")
            )
            SuggestionChip(
                onClick = { onRotateBy(15f) },
                label = { Text("+15°", maxLines = 1, softWrap = false) },
                shape = RoundedCornerShape(12.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            if (hasClipboard) {
                CompactPasteChip(onPaste = onPaste)
            }
        }

        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            showOpacitySlider = true,
            fillOpacity = fillOpacity,
            onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
            onFillOpacityChange = { fillOpacity = it },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb, fillOpacity) },
            applyAllLabel = "Apply to all furniture",
            onResetToDefault = {
                colorArgb = item.category.defaultColorArgb
                fillOpacity = ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY
                onResetColor()
            },
            testTagPrefix = "furniture_color"
        )
    }
}

@Composable
private fun RoomOptionsBody(
    room: Room,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onApplyColorToAll: (Long, Float) -> Unit,
    onResetColor: () -> Unit,
    onApply: (name: String, colorArgb: Long, ceilingHeightMm: Double, widthInput: String?, lengthInput: String?) -> String?,
    modifier: Modifier = Modifier
) {
    val rectMetrics = remember(room.polygonMm) { RoomResizeEngine.analyzeRectangularRoom(room.polygonMm) }
    val areaSqM = remember(room.polygonMm) { GeometryEngine.polygonAreaSqM(room.polygonMm) }
    val perimeterMm = remember(room.polygonMm) { GeometryEngine.polygonPerimeterMm(room.polygonMm) }
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals

    var name by remember(room.id, room.name) { mutableStateOf(room.name) }
    var colorArgb by remember(room.id, room.colorArgb) { mutableLongStateOf(room.colorArgb) }
    var fillOpacity by remember(room.id, room.colorArgb) {
        mutableFloatStateOf(ArchitecturalPalette.opacityOf(room.colorArgb))
    }
    val initialWidth = remember(room.id, rectMetrics?.widthMm, unitSystem, decimals) {
        rectMetrics?.let { GeometryEngine.formatNumericLength(it.widthMm, unitSystem, decimals) }.orEmpty()
    }
    val initialLength = remember(room.id, rectMetrics?.lengthMm, unitSystem, decimals) {
        rectMetrics?.let { GeometryEngine.formatNumericLength(it.lengthMm, unitSystem, decimals) }.orEmpty()
    }
    var widthText by remember(room.id, initialWidth) { mutableStateOf(initialWidth) }
    var lengthText by remember(room.id, initialLength) { mutableStateOf(initialLength) }
    var ceilingText by remember(room.id, room.ceilingHeightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(room.ceilingHeightMm, unitSystem, decimals))
    }
    var validationError by remember(room.id) { mutableStateOf<String?>(null) }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val ceilingMm = GeometryEngine.parseSignedLengthInputToMm(ceilingText, unitSystem)
            if (ceilingMm == null) {
                validationError = "Enter a valid ceiling height."
                return@CompactOptionsBodyScaffold
            }
            val changedWidth = if (rectMetrics != null && widthText != initialWidth) widthText else null
            val changedLength = if (rectMetrics != null && lengthText != initialLength) lengthText else null
            validationError = onApply(name, colorArgb, ceilingMm, changedWidth, changedLength)
        },
        modifier = modifier
    ) {
        CompactLabeledField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = "Room",
            inputTag = "room_name_inspector_input",
            modifier = Modifier.fillMaxWidth()
        )

        if (rectMetrics != null) {
            CompactStepperRow(
                label = "Width",
                valueText = widthText,
                onValueTextChange = { widthText = it; validationError = null },
                unitSystem = unitSystem,
                decimals = decimals,
                inputTag = "room_width_input",
                fallbackMm = rectMetrics.widthMm
            )
            CompactStepperRow(
                label = "Length",
                valueText = lengthText,
                onValueTextChange = { lengthText = it; validationError = null },
                unitSystem = unitSystem,
                decimals = decimals,
                inputTag = "room_length_input",
                fallbackMm = rectMetrics.lengthMm
            )
        }

        CompactStepperRow(
            label = "Ceiling",
            valueText = ceilingText,
            onValueTextChange = { ceilingText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "room_ceiling_input",
            fallbackMm = room.ceilingHeightMm
        )

        Text(
            text = "${GeometryEngine.formatArea(areaSqM, unitSystem, decimals)} · Perim ${
                GeometryEngine.formatLength(perimeterMm, unitSystem, decimals)
            }",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = JetBrainsMonoFontFamily,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.roomSwatches,
            recentColors = recentColors,
            showOpacitySlider = true,
            fillOpacity = fillOpacity,
            onSelectColor = { chosen ->
                colorArgb = ArchitecturalPalette.withOpacity(chosen, fillOpacity)
            },
            onFillOpacityChange = { opacity ->
                fillOpacity = opacity
                colorArgb = ArchitecturalPalette.withOpacity(colorArgb, opacity)
            },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb, fillOpacity) },
            applyAllLabel = "Apply to all rooms",
            onResetToDefault = {
                colorArgb = ArchitecturalPalette.FLOOR_OAK
                fillOpacity = ArchitecturalPalette.opacityOf(ArchitecturalPalette.FLOOR_OAK)
                onResetColor()
            },
            testTagPrefix = "room_color"
        )

        if (hasClipboard) {
            CompactPasteChip(onPaste = onPaste)
        }
    }
}

@Composable
private fun LabelOptionsBody(
    label: PlanLabel,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onApplyColorToAll: (Long) -> Unit,
    onResetColor: () -> Unit,
    onApply: (text: String, colorArgb: Long, heightMm: Double, elevationMm: Double) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals
    var text by remember(label.id, label.text) { mutableStateOf(label.text) }
    var colorArgb by remember(label.id, label.colorArgb) { mutableLongStateOf(label.colorArgb) }
    var heightText by remember(label.id, label.heightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(label.heightMm, unitSystem, decimals))
    }
    var elevationText by remember(label.id, label.elevationMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(label.elevationMm, unitSystem, decimals))
    }
    var validationError by remember(label.id) { mutableStateOf<String?>(null) }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
            val elev = GeometryEngine.parseSignedLengthInputToMm(elevationText, unitSystem)
            if (h == null || elev == null) {
                validationError = "Enter valid height and elevation."
                return@CompactOptionsBodyScaffold
            }
            validationError = onApply(text, colorArgb, h, elev)
        },
        modifier = modifier
    ) {
        CompactLabeledField(
            value = text,
            onValueChange = { text = it; validationError = null },
            label = "Text",
            inputTag = "label_text_input",
            modifier = Modifier.fillMaxWidth()
        )
        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = { heightText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "label_height_input",
            fineStep = true,
            fallbackMm = label.heightMm
        )
        CompactStepperRow(
            label = "Elev",
            valueText = elevationText,
            onValueTextChange = { elevationText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "label_elevation_input",
            allowZero = true,
            fallbackMm = label.elevationMm
        )
        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb) },
            applyAllLabel = "Apply to all labels",
            onResetToDefault = {
                colorArgb = ArchitecturalPalette.WALL_SLATE
                onResetColor()
            },
            testTagPrefix = "label_color"
        )
        if (hasClipboard) {
            CompactPasteChip(onPaste = onPaste)
        }
    }
}

@Composable
private fun DimensionOptionsBody(
    dimension: DimensionLine,
    settings: ProjectSettings,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onApplyColorToAll: (Long) -> Unit,
    onResetColor: () -> Unit,
    onApply: (colorArgb: Long, heightMm: Double, elevationMm: Double) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals
    var colorArgb by remember(dimension.id, dimension.colorArgb) { mutableLongStateOf(dimension.colorArgb) }
    var heightText by remember(dimension.id, dimension.heightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(dimension.heightMm, unitSystem, decimals))
    }
    var elevationText by remember(dimension.id, dimension.elevationMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(dimension.elevationMm, unitSystem, decimals))
    }
    var validationError by remember(dimension.id) { mutableStateOf<String?>(null) }

    val formatted = GeometryEngine.formatLength(dimension.lengthMm, unitSystem, decimals)

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
            val elev = GeometryEngine.parseSignedLengthInputToMm(elevationText, unitSystem)
            if (h == null || elev == null) {
                validationError = "Enter valid height and elevation."
                return@CompactOptionsBodyScaffold
            }
            validationError = onApply(colorArgb, h, elev)
        },
        modifier = modifier
    ) {
        Text(
            text = "Length: $formatted",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = JetBrainsMonoFontFamily,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = { heightText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "dimension_height_input",
            fineStep = true,
            fallbackMm = dimension.heightMm
        )
        CompactStepperRow(
            label = "Elev",
            valueText = elevationText,
            onValueTextChange = { elevationText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "dimension_elevation_input",
            allowZero = true,
            fallbackMm = dimension.elevationMm
        )
        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb) },
            applyAllLabel = "Apply to all dimensions",
            onResetToDefault = {
                colorArgb = ArchitecturalPalette.WALL_COBALT
                onResetColor()
            },
            testTagPrefix = "dimension_color"
        )
        if (hasClipboard) {
            CompactPasteChip(onPaste = onPaste)
        }
    }
}

@Composable
private fun FreehandOptionsBody(
    note: FreehandNote,
    settings: ProjectSettings,
    recentColors: List<Long>,
    isLocked: Boolean,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onApplyColorToAll: (Long) -> Unit,
    onResetColor: () -> Unit,
    onApply: (heightMm: Double, elevationMm: Double, colorArgb: Long?) -> String?,
    modifier: Modifier = Modifier
) {
    val unitSystem = settings.unitSystem
    val decimals = settings.dimensionDecimals
    var heightText by remember(note.id, note.heightMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(note.heightMm, unitSystem, decimals))
    }
    var elevationText by remember(note.id, note.elevationMm, unitSystem, decimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(note.elevationMm, unitSystem, decimals))
    }
    var colorArgb by remember(note.id, note.colorArgb) { mutableLongStateOf(note.colorArgb) }
    var validationError by remember(note.id) { mutableStateOf<String?>(null) }

    CompactOptionsBodyScaffold(
        validationError = validationError,
        onApply = {
            val h = GeometryEngine.parseSignedLengthInputToMm(heightText, unitSystem)
            val elev = GeometryEngine.parseSignedLengthInputToMm(elevationText, unitSystem)
            if (h == null || elev == null) {
                validationError = "Enter valid height and elevation."
                return@CompactOptionsBodyScaffold
            }
            validationError = onApply(h, elev, colorArgb)
        },
        modifier = modifier
    ) {
        CompactStepperRow(
            label = "Height",
            valueText = heightText,
            onValueTextChange = { heightText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "freehand_height_input",
            fineStep = true,
            fallbackMm = note.heightMm
        )
        CompactStepperRow(
            label = "Elev",
            valueText = elevationText,
            onValueTextChange = { elevationText = it; validationError = null },
            unitSystem = unitSystem,
            decimals = decimals,
            inputTag = "freehand_elevation_input",
            allowZero = true,
            fallbackMm = note.elevationMm
        )
        FigureColorControlsSection(
            selectedColorArgb = colorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
            onApplyToAllOfType = { onApplyColorToAll(colorArgb) },
            applyAllLabel = "Apply to all freehand",
            onResetToDefault = {
                colorArgb = ArchitecturalPalette.NOTE_TERRACOTTA
                onResetColor()
            },
            testTagPrefix = "freehand_color"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isLocked) "Locked freehand line" else "Drag on canvas to move",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasClipboard) {
                CompactPasteChip(onPaste = onPaste)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiSelectOptionsBody(
    count: Int,
    selectedTargets: Set<SelectionTarget>,
    recentColors: List<Long>,
    hasClipboard: Boolean,
    onPaste: () -> Unit,
    onRecolorSelected: (Long, Float?) -> Unit,
    onResetColors: () -> Unit,
    onAlign: (AlignOption) -> Unit,
    onDistribute: (DistributeOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasFillTargets = remember(selectedTargets) {
        selectedTargets.any { it is SelectionTarget.RoomTarget || it is SelectionTarget.FurnitureTarget }
    }
    var selectedColorArgb by remember { mutableLongStateOf(ArchitecturalPalette.WALL_EMERALD) }
    var fillOpacity by remember { mutableFloatStateOf(ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY) }

    CompactOptionsBodyScaffold(
        validationError = null,
        onApply = {
            onRecolorSelected(selectedColorArgb, if (hasFillTargets) fillOpacity else null)
        },
        modifier = modifier
    ) {
        FigureColorControlsSection(
            selectedColorArgb = selectedColorArgb,
            swatches = ArchitecturalPalette.figureSwatches,
            recentColors = recentColors,
            showOpacitySlider = hasFillTargets,
            fillOpacity = fillOpacity,
            onSelectColor = { chosen ->
                val opaque = ArchitecturalPalette.opaqueOf(chosen)
                selectedColorArgb = opaque
                onRecolorSelected(opaque, if (hasFillTargets) fillOpacity else null)
            },
            onFillOpacityChange = { opacity -> fillOpacity = opacity },
            onResetToDefault = onResetColors,
            testTagPrefix = "multiselect_color"
        )

        val extColors = LocalPlanSketchColors.current
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AlignOption.entries.forEach { option ->
                SuggestionChip(
                    onClick = { onAlign(option) },
                    label = { Text(option.label, maxLines = 1, softWrap = false) },
                    shape = RoundedCornerShape(12.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = extColors.inputBackground,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, extColors.inputBorder),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            if (count >= 3) {
                DistributeOption.entries.forEach { option ->
                    SuggestionChip(
                        onClick = { onDistribute(option) },
                        label = { Text(option.label, maxLines = 1, softWrap = false) },
                        shape = RoundedCornerShape(12.dp),
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = extColors.inputBackground,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, extColors.inputBorder),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (hasClipboard) {
                CompactPasteChip(onPaste = onPaste)
            }
        }
    }
}
