package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.geometry.RectangularRoomMetrics
import com.example.geometry.RoomDimensionAxis
import com.example.geometry.RoomResizeEngine
import com.example.model.ArchitecturalPalette
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.UnitSystem
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors

/**
 * Phase 3 room selection bottom panel positioned under the floating toolbar.
 * - Rectangular rooms: Room name + 3 boxes (Width, Length, Area). Tapping Width or Length opens a
 *   numeric input dialog (when unlocked and editable). Area is always calculated and read-only.
 * - Non-rectangular rooms: Room name + 2 boxes (Area, Perimeter) — read-only.
 * - Respects locked rooms and read-only viewer access while keeping rename/color/lock/delete reachable.
 */
@Composable
fun RoomDimensionBottomPanel(
    room: Room,
    settings: ProjectSettings,
    isReadOnly: Boolean,
    isWideLayout: Boolean,
    onResizeDimension: (axis: RoomDimensionAxis, inputText: String) -> Boolean,
    onUpdateRoomStyle: (name: String, colorArgb: Long) -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rectMetrics = remember(room.polygonMm) {
        RoomResizeEngine.analyzeRectangularRoom(room.polygonMm)
    }
    val areaSqM = remember(room.polygonMm) {
        GeometryEngine.polygonAreaSqM(room.polygonMm)
    }
    val perimeterMm = remember(room.polygonMm) {
        GeometryEngine.polygonPerimeterMm(room.polygonMm)
    }

    var editingAxis by remember(room.id) { mutableStateOf<RoomDimensionAxis?>(null) }
    var showStyleDialog by remember(room.id) { mutableStateOf(false) }

    val canEdit = !isReadOnly && !room.isLocked
    val panelShape = if (isWideLayout) {
        RoundedCornerShape(24.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    }

    Surface(
        shape = panelShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 8.dp,
        modifier = modifier
            .then(
                if (isWideLayout) {
                    Modifier
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                } else {
                    Modifier.fillMaxWidth()
                }
            )
            .testTag("room_dimension_bottom_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isWideLayout) Modifier else Modifier.navigationBarsPadding())
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: Floor color dot + Room name + status chip + action icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(room.colorArgb).copy(alpha = 0.90f))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                    Text(
                        text = room.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (room.isLocked) {
                        StatusChip(label = "Locked")
                    } else if (isReadOnly) {
                        StatusChip(label = stringResource(R.string.editor_view_only))
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isReadOnly) {
                        IconButton(
                            onClick = { showStyleDialog = true },
                            enabled = !room.isLocked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("room_panel_edit_style_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = stringResource(R.string.action_edit),
                                tint = if (room.isLocked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        IconButton(
                            onClick = onToggleLock,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("room_panel_lock_button")
                        ) {
                            Icon(
                                imageVector = if (room.isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = if (room.isLocked) "Unlock room" else "Lock room",
                                tint = if (room.isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            enabled = !room.isLocked,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("room_panel_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = if (room.isLocked) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("room_panel_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_inspector),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Dimension boxes row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (rectMetrics != null) {
                    val widthFormatted = GeometryEngine.formatLength(
                        rectMetrics.widthMm,
                        settings.unitSystem,
                        settings.dimensionDecimals
                    )
                    val lengthFormatted = GeometryEngine.formatLength(
                        rectMetrics.lengthMm,
                        settings.unitSystem,
                        settings.dimensionDecimals
                    )
                    val areaFormatted = GeometryEngine.formatArea(
                        areaSqM,
                        settings.unitSystem,
                        settings.dimensionDecimals
                    )

                    RoomMetricBox(
                        label = "Width",
                        value = widthFormatted,
                        editable = canEdit,
                        isLocked = room.isLocked,
                        highlighted = false,
                        onClick = { if (canEdit) editingAxis = RoomDimensionAxis.WIDTH },
                        testTag = "room_width_box",
                        modifier = Modifier.weight(1f)
                    )
                    RoomMetricBox(
                        label = "Length",
                        value = lengthFormatted,
                        editable = canEdit,
                        isLocked = room.isLocked,
                        highlighted = false,
                        onClick = { if (canEdit) editingAxis = RoomDimensionAxis.LENGTH },
                        testTag = "room_length_box",
                        modifier = Modifier.weight(1f)
                    )
                    RoomMetricBox(
                        label = "Area",
                        value = areaFormatted,
                        editable = false,
                        isLocked = false,
                        highlighted = true,
                        onClick = null,
                        testTag = "room_area_box",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    val areaFormatted = GeometryEngine.formatArea(
                        areaSqM,
                        settings.unitSystem,
                        settings.dimensionDecimals
                    )
                    val perimeterFormatted = GeometryEngine.formatLength(
                        perimeterMm,
                        settings.unitSystem,
                        settings.dimensionDecimals
                    )

                    RoomMetricBox(
                        label = "Area",
                        value = areaFormatted,
                        editable = false,
                        isLocked = false,
                        highlighted = true,
                        onClick = null,
                        testTag = "room_area_box",
                        modifier = Modifier.weight(1f)
                    )
                    RoomMetricBox(
                        label = "Perimeter",
                        value = perimeterFormatted,
                        editable = false,
                        isLocked = false,
                        highlighted = false,
                        onClick = null,
                        testTag = "room_perimeter_box",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // Numeric input dialog when tapping Width or Length on an unlocked editable rectangular room
    val activeAxis = editingAxis
    if (activeAxis != null && rectMetrics != null && canEdit) {
        RoomDimensionEditDialog(
            roomName = room.name,
            axis = activeAxis,
            metrics = rectMetrics,
            settings = settings,
            onDismiss = { editingAxis = null },
            onConfirm = { input ->
                val ok = onResizeDimension(activeAxis, input)
                if (ok) {
                    editingAxis = null
                }
            }
        )
    }

    if (showStyleDialog && canEdit) {
        RoomStyleEditDialog(
            room = room,
            onDismiss = { showStyleDialog = false },
            onConfirm = { name, color ->
                onUpdateRoomStyle(name, color)
                showStyleDialog = false
            }
        )
    }
}

@Composable
private fun StatusChip(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun RoomMetricBox(
    label: String,
    value: String,
    editable: Boolean,
    isLocked: Boolean,
    highlighted: Boolean,
    onClick: (() -> Unit)?,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val extColors = LocalPlanSketchColors.current
    val containerColor = when {
        highlighted -> extColors.selectedRoom.copy(alpha = 0.55f)
        editable -> extColors.inputBackground
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = when {
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        editable -> extColors.inputBorder
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val valueColor = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    val boxContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (editable) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                } else if (isLocked) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (editable && onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(16.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = modifier
                .minimumInteractiveComponentSize()
                .semantics {
                    this.contentDescription = "Edit $label, currently $value"
                }
                .testTag(testTag)
        ) {
            boxContent()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = modifier
                .semantics {
                    this.contentDescription = "$label $value, read only"
                }
                .testTag(testTag)
        ) {
            boxContent()
        }
    }
}

@Composable
private fun RoomDimensionEditDialog(
    roomName: String,
    axis: RoomDimensionAxis,
    metrics: RectangularRoomMetrics,
    settings: ProjectSettings,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val currentMm = if (axis == RoomDimensionAxis.WIDTH) metrics.widthMm else metrics.lengthMm
    val otherMm = if (axis == RoomDimensionAxis.WIDTH) metrics.lengthMm else metrics.widthMm

    var inputText by remember(axis, currentMm, settings.unitSystem, settings.dimensionDecimals) {
        mutableStateOf(
            GeometryEngine.formatNumericLength(
                currentMm,
                settings.unitSystem,
                settings.dimensionDecimals
            )
        )
    }

    val parsedMm = GeometryEngine.parseLengthInputToMm(inputText, settings.unitSystem)
    val validMm = parsedMm?.takeIf {
        it in RoomResizeEngine.MIN_ROOM_SIDE_MM..RoomResizeEngine.MAX_ROOM_SIDE_MM
    }
    val isValid = validMm != null
    val previewAreaFormatted = validMm?.let { mm ->
        val previewAreaSqM = (mm * otherMm) / 1_000_000.0
        GeometryEngine.formatArea(previewAreaSqM, settings.unitSystem, settings.dimensionDecimals)
    }

    val placeholderHint = when (settings.unitSystem) {
        UnitSystem.M -> "e.g. 4.20"
        UnitSystem.CM -> "e.g. 420"
        UnitSystem.MM -> "e.g. 4200"
        UnitSystem.FT_IN -> "e.g. 13' 9\""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = "$roomName · ${axis.label}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Top-left corner stays fixed. The opposite wall and connected walls, doors, and windows move together.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("${axis.label} (${settings.unitSystem.suffix})") },
                    placeholder = { Text(placeholderHint) },
                    singleLine = true,
                    isError = inputText.isNotBlank() && !isValid,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (settings.unitSystem == UnitSystem.FT_IN) {
                            KeyboardType.Text
                        } else {
                            KeyboardType.Decimal
                        },
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (isValid) onConfirm(inputText) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_dimension_numeric_input")
                )
                if (previewAreaFormatted != null) {
                    Text(
                        text = "Calculated area: $previewAreaFormatted",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (inputText.isNotBlank()) {
                    Text(
                        text = "Enter a value between 20 cm and 50 m",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(inputText) },
                enabled = isValid,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("room_dimension_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun RoomStyleEditDialog(
    room: Room,
    onDismiss: () -> Unit,
    onConfirm: (name: String, colorArgb: Long) -> Unit
) {
    var name by remember(room.id, room.name) { mutableStateOf(room.name) }
    var colorArgb by remember(room.id, room.colorArgb) { mutableLongStateOf(room.colorArgb) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text("Room Name & Floor Color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dialog_room_label)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_name_inspector_input")
                )
                Text(
                    text = "Floor Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArchitecturalPalette.roomSwatches.forEach { (label, argb) ->
                        val selected = argb == colorArgb
                        val displayColor = Color(argb).copy(alpha = 0.85f)
                        val checkTint = if (displayColor.luminance() > 0.55f) Color(0xFF0F2E2B) else Color.White
                        Surface(
                            onClick = { colorArgb = argb },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    this.selected = selected
                                    this.role = Role.RadioButton
                                    this.contentDescription = "$label floor color"
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(displayColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = checkTint,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, colorArgb) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("room_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
