package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ControlPointDuplicate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Rotate90DegreesCw
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.AlignOption
import com.example.model.ArchitecturalPalette
import com.example.model.DimensionLine
import com.example.model.DistributeOption
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.SelectionTarget
import com.example.model.UnitSystem
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.common.planSketchChipBorder
import com.example.ui.common.planSketchChipColors
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun SelectionInspectorCard(
    project: Project,
    selectedTargets: Set<SelectionTarget>,
    isSelectionLocked: Boolean,
    onUpdateWall: (wallId: String, name: String, exactLengthMm: Double?, thicknessMm: Double, colorArgb: Long) -> Unit,
    onUpdateOpening: (openingId: String, widthMm: Double, heightMm: Double, sillHeightMm: Double) -> Unit,
    onFlipDoorSwing: (openingId: String) -> Unit,
    onFlipDoorHinge: (openingId: String) -> Unit,
    onUpdateFurniture: (furnitureId: String, name: String, widthMm: Double, depthMm: Double, rotationDeg: Float, colorArgb: Long) -> Unit,
    onRotateFurnitureBy: (furnitureId: String, deltaDeg: Float) -> Unit,
    onUpdateRoom: (roomId: String, name: String, colorArgb: Long) -> Unit,
    onUpdateLabel: (labelId: String, text: String, colorArgb: Long) -> Unit,
    onUpdateDimensionColor: (dimensionId: String, colorArgb: Long) -> Unit,
    onToggleLock: () -> Unit,
    onDuplicateSelected: () -> Unit,
    onAlignSelected: (AlignOption) -> Unit,
    onDistributeSelected: (DistributeOption) -> Unit,
    onDeleteSelected: () -> Unit,
    onClose: () -> Unit,
    isSidePanel: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (selectedTargets.isEmpty()) return

    val cardModifier = if (isSidePanel) {
        modifier
            .fillMaxWidth()
            .testTag("selection_inspector_card")
    } else {
        modifier
            .padding(horizontal = 12.dp)
            .widthIn(max = 480.dp)
            .heightIn(max = 310.dp)
            .fillMaxWidth()
            .testTag("selection_inspector_card")
    }

    Card(
        shape = if (isSidePanel) RoundedCornerShape(0.dp) else RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (isSidePanel) 1f else 0.98f),
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        border = if (isSidePanel) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSidePanel) 0.dp else 6.dp),
        modifier = cardModifier
    ) {
        if (selectedTargets.size > 1) {
            MultiSelectionSummaryContent(
                count = selectedTargets.size,
                isLocked = isSelectionLocked,
                onToggleLock = onToggleLock,
                onDuplicate = onDuplicateSelected,
                onAlign = onAlignSelected,
                onDistribute = onDistributeSelected,
                onDelete = onDeleteSelected,
                onClose = onClose
            )
            return@Card
        }

        when (val selection = selectedTargets.first()) {
            is SelectionTarget.WallTarget -> {
                val wall = project.walls.firstOrNull { it.id == selection.wallId }
                if (wall != null) {
                    WallInspectorContent(
                        wall = wall,
                        settings = project.settings,
                        onApply = { name, lenMm, thickMm, color ->
                            onUpdateWall(wall.id, name, lenMm, thickMm, color)
                        },
                        onToggleLock = onToggleLock,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.OpeningTarget -> {
                val opening = project.openings.firstOrNull { it.id == selection.openingId }
                if (opening != null) {
                    OpeningInspectorContent(
                        opening = opening,
                        settings = project.settings,
                        onApply = { w, h, sill -> onUpdateOpening(opening.id, w, h, sill) },
                        onFlipSwing = { onFlipDoorSwing(opening.id) },
                        onFlipHinge = { onFlipDoorHinge(opening.id) },
                        onToggleLock = onToggleLock,
                        onDuplicate = onDuplicateSelected,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.FurnitureTarget -> {
                val item = project.furniture.firstOrNull { it.id == selection.furnitureId }
                if (item != null) {
                    FurnitureInspectorContent(
                        item = item,
                        settings = project.settings,
                        onApply = { name, w, d, rot, color ->
                            onUpdateFurniture(item.id, name, w, d, rot, color)
                        },
                        onRotateBy = { delta -> onRotateFurnitureBy(item.id, delta) },
                        onToggleLock = onToggleLock,
                        onDuplicate = onDuplicateSelected,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.RoomTarget -> {
                val room = project.rooms.firstOrNull { it.id == selection.roomId }
                if (room != null) {
                    RoomInspectorContent(
                        room = room,
                        settings = project.settings,
                        onApply = { name, color -> onUpdateRoom(room.id, name, color) },
                        onToggleLock = onToggleLock,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.LabelTarget -> {
                val label = project.labels.firstOrNull { it.id == selection.labelId }
                if (label != null) {
                    LabelInspectorContent(
                        label = label,
                        onApply = { text, color -> onUpdateLabel(label.id, text, color) },
                        onToggleLock = onToggleLock,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.DimensionTarget -> {
                val dim = project.dimensions.firstOrNull { it.id == selection.dimensionId }
                if (dim != null) {
                    DimensionInspectorContent(
                        dimension = dim,
                        settings = project.settings,
                        onColorChange = { onUpdateDimensionColor(dim.id, it) },
                        onToggleLock = onToggleLock,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
            is SelectionTarget.NoteTarget -> {
                val note = project.freehandNotes.firstOrNull { it.id == selection.noteId }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (note?.isLocked == true) "Freehand Note (Locked)" else "Freehand Note selected",
                        style = MaterialTheme.typography.titleSmall
                    )
                    InspectorHeaderActions(
                        isLocked = note?.isLocked == true,
                        onToggleLock = onToggleLock,
                        onDelete = onDeleteSelected,
                        onClose = onClose
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiSelectionSummaryContent(
    count: Int,
    isLocked: Boolean,
    onToggleLock: () -> Unit,
    onDuplicate: () -> Unit,
    onAlign: (AlignOption) -> Unit,
    onDistribute: (DistributeOption) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "$count items selected",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Drag any selected item to move as a group",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDuplicate, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.ControlPointDuplicate, contentDescription = "Duplicate")
                }
                InspectorHeaderActions(
                    isLocked = isLocked,
                    onToggleLock = onToggleLock,
                    onDelete = onDelete,
                    onClose = onClose
                )
            }
        }

        Text("Align", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val extColors = LocalPlanSketchColors.current
            AlignOption.entries.forEach { option ->
                SuggestionChip(
                    onClick = { onAlign(option) },
                    label = { Text(option.label, style = MaterialTheme.typography.labelMedium) },
                    shape = RoundedCornerShape(14.dp),
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = extColors.inputBackground,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, extColors.inputBorder),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        if (count >= 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DistributeOption.entries.forEach { option ->
                    OutlinedButton(
                        onClick = { onDistribute(option) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(option.label)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpeningInspectorContent(
    opening: WallOpening,
    settings: ProjectSettings,
    onApply: (widthMm: Double, heightMm: Double, sillHeightMm: Double) -> Unit,
    onFlipSwing: () -> Unit,
    onFlipHinge: () -> Unit,
    onToggleLock: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    var widthText by remember(opening.id, opening.widthMm) { mutableStateOf(opening.widthMm.toInt().toString()) }
    var heightText by remember(opening.id, opening.heightMm) { mutableStateOf(opening.heightMm.toInt().toString()) }
    var sillText by remember(opening.id, opening.sillHeightMm) { mutableStateOf(opening.sillHeightMm.toInt().toString()) }
    val presets = if (opening.kind == OpeningKind.DOOR) {
        listOf(800.0, 900.0, 1000.0, 1200.0)
    } else {
        listOf(900.0, 1200.0, 1500.0, 1800.0)
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "${opening.kind.displayName} Properties" + if (opening.isLocked) " · Locked" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${GeometryEngine.formatLength(opening.widthMm, settings.unitSystem, settings.dimensionDecimals)} W × ${opening.heightMm.toInt()} mm H · Sill ${opening.sillHeightMm.toInt()} mm",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDuplicate, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.ControlPointDuplicate, contentDescription = "Duplicate")
                }
                InspectorHeaderActions(
                    isLocked = opening.isLocked,
                    onToggleLock = onToggleLock,
                    onDelete = onDelete,
                    onClose = onClose
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = widthText,
                onValueChange = { widthText = it },
                label = { Text("W (mm)", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("opening_width_input")
            )
            OutlinedTextField(
                value = heightText,
                onValueChange = { heightText = it },
                label = { Text("H (mm)", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("opening_height_input")
            )
            OutlinedTextField(
                value = sillText,
                onValueChange = { sillText = it },
                label = { Text("Sill", maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("opening_sill_input")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEach { preset ->
                val currentW = widthText.toDoubleOrNull() ?: opening.widthMm
                val isPresetSelected = abs(currentW - preset) < 5.0
                FilterChip(
                    selected = isPresetSelected,
                    onClick = { widthText = preset.toInt().toString() },
                    label = { Text("${preset.toInt()} mm") },
                    shape = RoundedCornerShape(14.dp),
                    colors = planSketchChipColors(),
                    border = planSketchChipBorder(isPresetSelected),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (opening.kind == OpeningKind.DOOR) {
                OutlinedButton(
                    onClick = onFlipSwing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("door_flip_swing_button")
                ) {
                    Icon(Icons.Outlined.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Flip Swing", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onFlipHinge,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("door_flip_hinge_button")
                ) {
                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Hinge", style = MaterialTheme.typography.labelMedium)
                }
            } else {
                Text(
                    text = "Drag on canvas to slide along wall",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }

            Button(
                onClick = {
                    val w = widthText.toDoubleOrNull() ?: opening.widthMm
                    val h = heightText.toDoubleOrNull() ?: opening.heightMm
                    val sill = sillText.toDoubleOrNull() ?: opening.sillHeightMm
                    onApply(w, h, sill)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("opening_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun FurnitureInspectorContent(
    item: FurnitureItem,
    settings: ProjectSettings,
    onApply: (name: String, widthMm: Double, depthMm: Double, rotationDeg: Float, colorArgb: Long) -> Unit,
    onRotateBy: (Float) -> Unit,
    onToggleLock: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    var name by remember(item.id, item.name) { mutableStateOf(item.name) }
    var widthText by remember(item.id, item.widthMm) { mutableStateOf(item.widthMm.toInt().toString()) }
    var depthText by remember(item.id, item.depthMm) { mutableStateOf(item.depthMm.toInt().toString()) }
    var rotationText by remember(item.id, item.rotationDeg) { mutableStateOf(item.rotationDeg.toInt().toString()) }
    var colorArgb by remember(item.id, item.colorArgb) { mutableLongStateOf(item.colorArgb) }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = item.category.defaultName + if (item.isLocked) " · Locked" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${GeometryEngine.formatLength(item.widthMm, settings.unitSystem, settings.dimensionDecimals)} × ${GeometryEngine.formatLength(item.depthMm, settings.unitSystem, settings.dimensionDecimals)} · ${item.rotationDeg.toInt()}°",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDuplicate, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Outlined.ControlPointDuplicate, contentDescription = "Duplicate")
                }
                InspectorHeaderActions(
                    isLocked = item.isLocked,
                    onToggleLock = onToggleLock,
                    onDelete = onDelete,
                    onClose = onClose
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                modifier = Modifier
                    .weight(1.3f)
                    .testTag("furniture_name_input")
            )
            OutlinedTextField(
                value = widthText,
                onValueChange = { widthText = it },
                label = { Text("W (mm)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(0.9f)
                    .testTag("furniture_width_input")
            )
            OutlinedTextField(
                value = depthText,
                onValueChange = { depthText = it },
                label = { Text("D (mm)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(0.9f)
                    .testTag("furniture_depth_input")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = rotationText,
                onValueChange = { rotationText = it },
                label = { Text("Angle °", maxLines = 1, softWrap = false) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
                label = { Text("-90°") },
                shape = RoundedCornerShape(14.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            SuggestionChip(
                onClick = { onRotateBy(90f) },
                icon = { Icon(Icons.Outlined.Rotate90DegreesCw, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("+90°") },
                shape = RoundedCornerShape(14.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("furniture_rotate_90_button")
            )
            SuggestionChip(
                onClick = { onRotateBy(15f) },
                label = { Text("+15°") },
                shape = RoundedCornerShape(14.dp),
                colors = chipColors,
                border = chipBorder,
                modifier = Modifier.minimumInteractiveComponentSize()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SwatchRow(
                swatches = ArchitecturalPalette.wallSwatches,
                selectedColor = colorArgb,
                onSelect = { colorArgb = it },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val w = widthText.toDoubleOrNull() ?: item.widthMm
                    val d = depthText.toDoubleOrNull() ?: item.depthMm
                    val rot = rotationText.toFloatOrNull() ?: item.rotationDeg
                    onApply(name, w, d, rot, colorArgb)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("furniture_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun InspectorHeaderActions(
    isLocked: Boolean,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onToggleLock,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("inspector_lock_button")
        ) {
            Icon(
                imageVector = if (isLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                contentDescription = if (isLocked) "Unlock" else "Lock",
                tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("inspector_delete_button")
        ) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.action_delete),
                tint = MaterialTheme.colorScheme.error
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_close_inspector))
        }
    }
}

@Composable
private fun DimensionInspectorContent(
    dimension: DimensionLine,
    settings: ProjectSettings,
    onColorChange: (Long) -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val formatted = GeometryEngine.formatLength(
        dimension.lengthMm,
        settings.unitSystem,
        settings.dimensionDecimals
    )
    Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "Measurement Line" + if (dimension.isLocked) " · Locked" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$formatted (stored: ${String.format(Locale.US, "%.1f mm", dimension.lengthMm)})",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            InspectorHeaderActions(
                isLocked = dimension.isLocked,
                onToggleLock = onToggleLock,
                onDelete = onDelete,
                onClose = onClose
            )
        }
        SwatchRow(
            swatches = ArchitecturalPalette.wallSwatches,
            selectedColor = dimension.colorArgb,
            onSelect = onColorChange
        )
    }
}

@Composable
private fun WallInspectorContent(
    wall: Wall,
    settings: ProjectSettings,
    onApply: (name: String, exactLengthMm: Double?, thicknessMm: Double, colorArgb: Long) -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val unitSystem = settings.unitSystem
    var name by remember(wall.id, wall.name) { mutableStateOf(wall.name) }
    var lengthText by remember(wall.id, wall.lengthMm, unitSystem, settings.dimensionDecimals) {
        mutableStateOf(GeometryEngine.formatNumericLength(wall.lengthMm, unitSystem, settings.dimensionDecimals))
    }
    var thicknessMm by remember(wall.id, wall.thicknessMm) { mutableDoubleStateOf(wall.thicknessMm) }
    var thicknessText by remember(wall.id, wall.thicknessMm) { mutableStateOf(wall.thicknessMm.toInt().toString()) }
    var colorArgb by remember(wall.id, wall.colorArgb) { mutableLongStateOf(wall.colorArgb) }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "Wall Properties" + if (wall.isLocked) " · Locked" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${GeometryEngine.formatLength(wall.lengthMm, unitSystem, settings.dimensionDecimals)} · ${wall.thicknessMm.toInt()} mm thick",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            InspectorHeaderActions(
                isLocked = wall.isLocked,
                onToggleLock = onToggleLock,
                onDelete = onDelete,
                onClose = onClose
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Wall name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                modifier = Modifier
                    .weight(1.2f)
                    .testTag("wall_name_input")
            )
            OutlinedTextField(
                value = lengthText,
                onValueChange = { lengthText = it },
                label = { Text("Length (${unitSystem.suffix})") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (unitSystem == UnitSystem.FT_IN) KeyboardType.Text else KeyboardType.Decimal
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("wall_length_input")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(100.0, 150.0, 200.0, 250.0).forEach { preset ->
                val isSelected = abs(thicknessMm - preset) < 2.0
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        thicknessMm = preset
                        thicknessText = preset.toInt().toString()
                    },
                    label = { Text("${preset.toInt()}mm") },
                    shape = RoundedCornerShape(14.dp),
                    colors = planSketchChipColors(),
                    border = planSketchChipBorder(isSelected),
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
            OutlinedTextField(
                value = thicknessText,
                onValueChange = { raw ->
                    thicknessText = raw
                    raw.toDoubleOrNull()?.let { thicknessMm = it }
                },
                label = { Text("mm") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = planSketchInputColors(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(86.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SwatchRow(
                swatches = ArchitecturalPalette.wallSwatches,
                selectedColor = colorArgb,
                onSelect = { colorArgb = it },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val parsedLen = GeometryEngine.parseLengthInputToMm(lengthText, unitSystem)
                    val parsedThick = thicknessText.toDoubleOrNull() ?: thicknessMm
                    onApply(name, parsedLen, parsedThick, colorArgb)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("wall_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun RoomInspectorContent(
    room: Room,
    settings: ProjectSettings,
    onApply: (name: String, colorArgb: Long) -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    var name by remember(room.id, room.name) { mutableStateOf(room.name) }
    var colorArgb by remember(room.id, room.colorArgb) { mutableLongStateOf(room.colorArgb) }
    val areaSqM = remember(room.polygonMm) { GeometryEngine.polygonAreaSqM(room.polygonMm) }
    val perimeterMm = remember(room.polygonMm) { GeometryEngine.polygonPerimeterMm(room.polygonMm) }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    text = "Room Properties" + if (room.isLocked) " · Locked" else "",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${GeometryEngine.formatArea(areaSqM, settings.unitSystem, settings.dimensionDecimals)} · Perimeter ${GeometryEngine.formatLength(perimeterMm, settings.unitSystem, settings.dimensionDecimals)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            InspectorHeaderActions(
                isLocked = room.isLocked,
                onToggleLock = onToggleLock,
                onDelete = onDelete,
                onClose = onClose
            )
        }

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.dialog_room_label)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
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

        FloorColorPickerRow(
            selectedColor = colorArgb,
            onSelect = { colorArgb = it }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Button(
                onClick = { onApply(name, colorArgb) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("room_apply_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun LabelInspectorContent(
    label: PlanLabel,
    onApply: (text: String, colorArgb: Long) -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    var text by remember(label.id, label.text) { mutableStateOf(label.text) }
    var colorArgb by remember(label.id, label.colorArgb) { mutableLongStateOf(label.colorArgb) }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Label Properties" + if (label.isLocked) " · Locked" else "",
                style = MaterialTheme.typography.titleSmall
            )
            InspectorHeaderActions(
                isLocked = label.isLocked,
                onToggleLock = onToggleLock,
                onDelete = onDelete,
                onClose = onClose
            )
        }

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.dialog_label_field)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = planSketchInputColors(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SwatchRow(
                swatches = ArchitecturalPalette.wallSwatches,
                selectedColor = colorArgb,
                onSelect = { colorArgb = it },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { onApply(text, colorArgb) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(stringResource(R.string.action_apply))
            }
        }
    }
}

@Composable
private fun FloorColorPickerRow(
    selectedColor: Long,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArchitecturalPalette.roomSwatches.forEach { (label, argb) ->
            val selected = argb == selectedColor
            val displayColor = Color(argb).copy(alpha = 0.85f)
            val checkTint = if (displayColor.luminance() > 0.55f) Color(0xFF0F2E2B) else Color.White
            Surface(
                onClick = { onSelect(argb) },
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

@Composable
private fun SwatchRow(
    swatches: List<Pair<String, Long>>,
    selectedColor: Long,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
    opaquePreview: Boolean = false
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        swatches.forEach { (label, argb) ->
            val selected = argb == selectedColor
            val displayColor = if (opaquePreview) Color(argb).copy(alpha = 0.78f) else Color(argb)
            val checkTint = if (displayColor.luminance() > 0.55f) Color(0xFF0F2E2B) else Color.White
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics {
                        this.selected = selected
                        this.role = Role.RadioButton
                        this.contentDescription = "$label color"
                    }
                    .clickable(onClickLabel = label) { onSelect(argb) }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(displayColor)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoomCreationDialog(
    pending: PendingRoomPrompt,
    settings: ProjectSettings,
    initialColorArgb: Long? = null,
    recentColors: List<Long> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (name: String, colorArgb: Long) -> Unit
) {
    var name by remember(pending) { mutableStateOf("") }
    var fillOpacity by remember(pending, initialColorArgb) {
        mutableStateOf(
            if (initialColorArgb != null) ArchitecturalPalette.DEFAULT_ROOM_FILL_OPACITY
            else ArchitecturalPalette.opacityOf(ArchitecturalPalette.FLOOR_OAK)
        )
    }
    var colorArgb by remember(pending, initialColorArgb) {
        mutableLongStateOf(
            if (initialColorArgb != null) {
                ArchitecturalPalette.withOpacity(initialColorArgb, ArchitecturalPalette.DEFAULT_ROOM_FILL_OPACITY)
            } else {
                ArchitecturalPalette.FLOOR_OAK
            }
        )
    }

    val extColors = LocalPlanSketchColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Column {
                Text(stringResource(R.string.dialog_room_title))
                Text(
                    text = "Detected area: ${GeometryEngine.formatArea(pending.areaSqM, settings.unitSystem, settings.dimensionDecimals)}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.dialog_room_label)) },
                    placeholder = { Text("Write or type room name…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("room_name_dialog_input")
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ArchitecturalPalette.quickRoomNames.forEach { suggestion ->
                        SuggestionChip(
                            onClick = { name = suggestion },
                            label = { Text(suggestion, style = MaterialTheme.typography.labelMedium) },
                            shape = RoundedCornerShape(14.dp),
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                containerColor = extColors.inputBackground,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(1.dp, extColors.inputBorder),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                Text(
                    text = "Floor Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    testTagPrefix = "room_dialog_color"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, colorArgb) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_room_button")
            ) {
                Text(stringResource(R.string.action_create))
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
fun LabelCreationDialog(
    initialColorArgb: Long? = null,
    recentColors: List<Long> = emptyList(),
    onDismiss: () -> Unit,
    onConfirm: (text: String, colorArgb: Long) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var colorArgb by remember(initialColorArgb) {
        mutableLongStateOf(initialColorArgb?.let { ArchitecturalPalette.opaqueOf(it) } ?: ArchitecturalPalette.WALL_SLATE)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.dialog_label_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.dialog_label_field)) },
                    placeholder = { Text("e.g. Entry door, Window 1.8m") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("label_dialog_input")
                )
                FigureColorControlsSection(
                    selectedColorArgb = colorArgb,
                    swatches = ArchitecturalPalette.figureSwatches,
                    recentColors = recentColors,
                    onSelectColor = { colorArgb = ArchitecturalPalette.opaqueOf(it) },
                    testTagPrefix = "label_dialog_color"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text, colorArgb) },
                enabled = text.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_label_button")
            ) {
                Text(stringResource(R.string.action_create))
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
fun CalibrationDistanceDialog(
    pending: PendingCalibrationPrompt,
    settings: ProjectSettings,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val currentFormatted = GeometryEngine.formatLength(
        pending.currentDistanceMm,
        settings.unitSystem,
        settings.dimensionDecimals
    )
    var inputText by remember(pending) {
        mutableStateOf(
            GeometryEngine.formatNumericLength(
                pending.currentDistanceMm,
                settings.unitSystem,
                settings.dimensionDecimals
            )
        )
    }
    val parsedMm = GeometryEngine.parseLengthInputToMm(inputText, settings.unitSystem)
    val previewFactor = if (parsedMm != null && parsedMm >= 10.0 && pending.currentDistanceMm > 0.0) {
        parsedMm / pending.currentDistanceMm
    } else null

    val placeholderHint = when (settings.unitSystem) {
        UnitSystem.M -> "e.g. 3.50"
        UnitSystem.CM -> "e.g. 350"
        UnitSystem.MM -> "e.g. 3500"
        UnitSystem.FT_IN -> "e.g. 11' 6\""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.calibration_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Current measured distance: $currentFormatted",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = JetBrainsMonoFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Real distance (${settings.unitSystem.suffix})") },
                    placeholder = { Text(placeholderHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (settings.unitSystem == UnitSystem.FT_IN) KeyboardType.Text else KeyboardType.Decimal
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("calibration_distance_input")
                )
                if (previewFactor != null) {
                    Text(
                        text = "Whole plan will rescale by ${String.format(Locale.US, "%.3f×", previewFactor)} (Undo supported).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(inputText) },
                enabled = previewFactor != null,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_calibration_button")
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
