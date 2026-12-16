package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.ArchitecturalPalette
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureItem
import com.example.model.WallOpening
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.SelectionTarget
import com.example.model.Wall
import com.example.ui.theme.planSketchInputColors
import kotlin.math.roundToInt

/**
 * Compact floating menu shown next to a wall, door, or window after a 500ms long-press.
 * Offers Edit, Move, and Delete actions with 48dp touch targets and respects locks.
 */
@Composable
fun ObjectLongPressMenu(
    menuState: LongPressObjectMenuState,
    project: Project,
    canvasSize: IntSize,
    onEdit: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val (title, isLocked) = remember(menuState.target, project) {
        when (val t = menuState.target) {
            is SelectionTarget.WallTarget -> {
                val wall = project.walls.firstOrNull { it.id == t.wallId }
                val label = wall?.name?.takeIf { it.isNotBlank() } ?: "Wall"
                label to (wall?.isLocked == true)
            }
            is SelectionTarget.OpeningTarget -> {
                val opening = project.openings.firstOrNull { it.id == t.openingId }
                val label = if (opening?.kind == OpeningKind.WINDOW) "Window" else "Door"
                label to (opening?.isLocked == true)
            }
            else -> "Object" to false
        }
    }

    val menuWidthPx = with(density) { 248.dp.toPx() }
    val menuHeightPx = with(density) { 104.dp.toPx() }
    val marginPx = with(density) { 12.dp.toPx() }
    val offsetAbovePx = with(density) { 18.dp.toPx() }

    val maxLeft = (canvasSize.width - menuWidthPx - marginPx).coerceAtLeast(marginPx)
    val leftPx = (menuState.anchorScreenPx.x - menuWidthPx * 0.5f).coerceIn(marginPx, maxLeft)
    val preferredTop = menuState.anchorScreenPx.y - menuHeightPx - offsetAbovePx
    val fallbackBottom = menuState.anchorScreenPx.y + offsetAbovePx
    val maxTop = (canvasSize.height - menuHeightPx - marginPx).coerceAtLeast(marginPx)
    val topPx = (if (preferredTop >= marginPx) preferredTop else fallbackBottom).coerceIn(marginPx, maxTop)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("long_press_menu_backdrop")
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 10.dp,
            modifier = Modifier
                .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                .widthIn(min = 220.dp, max = 276.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("long_press_menu")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isLocked) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Locked",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LongPressMenuActionButton(
                        icon = Icons.Outlined.Edit,
                        label = stringResource(R.string.action_edit),
                        enabled = !isLocked,
                        isDestructive = false,
                        onClick = onEdit,
                        tag = "long_press_edit"
                    )
                    LongPressMenuActionButton(
                        icon = Icons.Outlined.OpenWith,
                        label = stringResource(R.string.action_move),
                        enabled = !isLocked,
                        isDestructive = false,
                        onClick = onMove,
                        tag = "long_press_move"
                    )
                    LongPressMenuActionButton(
                        icon = Icons.Outlined.Delete,
                        label = stringResource(R.string.action_delete),
                        enabled = !isLocked,
                        isDestructive = true,
                        onClick = onDelete,
                        tag = "long_press_delete"
                    )
                }
            }
        }
    }
}

@Composable
private fun LongPressMenuActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    isDestructive: Boolean,
    onClick: () -> Unit,
    tag: String
) {
    val containerColor = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerLow
        isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

/**
 * Focused Wall Edit Dialog: edits length (in active project unit system) and thickness (mm),
 * plus optional name and color.
 */
@Composable
fun WallEditDialog(
    wall: Wall,
    settings: ProjectSettings,
    onDismiss: () -> Unit,
    onApply: (name: String, exactLengthMm: Double?, thicknessMm: Double, colorArgb: Long) -> Unit
) {
    var name by remember(wall.id) { mutableStateOf(wall.name) }
    var lengthText by remember(wall.id, wall.lengthMm, settings.unitSystem) {
        mutableStateOf(
            GeometryEngine.formatNumericLength(wall.lengthMm, settings.unitSystem, settings.dimensionDecimals)
        )
    }
    var thicknessText by remember(wall.id, wall.thicknessMm) {
        mutableStateOf(wall.thicknessMm.roundToInt().toString())
    }
    var colorArgb by remember(wall.id) { mutableLongStateOf(wall.colorArgb) }

    val parsedLenMm = GeometryEngine.parseLengthInputToMm(lengthText, settings.unitSystem)
    val parsedThickMm = thicknessText.toDoubleOrNull()
    val validLen = parsedLenMm != null && parsedLenMm >= GeometryEngine.MIN_WALL_LENGTH_MM
    val validThick = parsedThickMm != null && parsedThickMm in 40.0..800.0

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.testTag("wall_edit_dialog"),
        title = { Text("Edit Wall") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = lengthText,
                    onValueChange = { lengthText = it },
                    label = { Text("Length (${settings.unitSystem.suffix})") },
                    singleLine = true,
                    isError = !validLen,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wall_edit_length_input")
                )

                OutlinedTextField(
                    value = thicknessText,
                    onValueChange = { thicknessText = it },
                    label = { Text("Thickness (mm)") },
                    singleLine = true,
                    isError = !validThick,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("wall_edit_thickness_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(100, 150, 200, 250).forEach { preset ->
                        FilterChip(
                            selected = thicknessText.toIntOrNull() == preset,
                            onClick = { thicknessText = preset.toString() },
                            label = { Text("$preset mm") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Wall label (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                DialogColorSwatchRow(
                    swatches = ArchitecturalPalette.wallSwatches,
                    selectedArgb = colorArgb,
                    onSelect = { colorArgb = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (validLen && validThick && parsedThickMm != null) {
                        onApply(name, parsedLenMm, parsedThickMm, colorArgb)
                    }
                },
                enabled = validLen && validThick,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("wall_edit_apply_button")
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

/**
 * Focused Door Edit Dialog: edits width, height, hinge side, and swing direction.
 */
@Composable
fun DoorEditDialog(
    opening: WallOpening,
    onDismiss: () -> Unit,
    onApply: (widthMm: Double, heightMm: Double, hingeAtStart: Boolean, swingSide: Int) -> Unit
) {
    var widthText by remember(opening.id, opening.widthMm) { mutableStateOf(opening.widthMm.roundToInt().toString()) }
    var heightText by remember(opening.id, opening.heightMm) { mutableStateOf(opening.heightMm.roundToInt().toString()) }
    var hingeAtStart by remember(opening.id, opening.hingeAtStart) { mutableStateOf(opening.hingeAtStart) }
    var swingSide by remember(opening.id, opening.swingSide) { mutableStateOf(if (opening.swingSide >= 0) 1 else -1) }

    val widthVal = widthText.toDoubleOrNull()
    val heightVal = heightText.toDoubleOrNull()
    val isValid = widthVal != null && widthVal in 300.0..4000.0 && heightVal != null && heightVal in 500.0..4000.0

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.testTag("door_edit_dialog"),
        title = { Text("Edit Door") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it },
                        label = { Text("Width (mm)") },
                        singleLine = true,
                        isError = widthVal == null || widthVal !in 300.0..4000.0,
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchInputColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("door_edit_width_input")
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Height (mm)") },
                        singleLine = true,
                        isError = heightVal == null || heightVal !in 500.0..4000.0,
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchInputColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("door_edit_height_input")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(700, 800, 900, 1000, 1200).forEach { preset ->
                        FilterChip(
                            selected = widthText.toIntOrNull() == preset,
                            onClick = { widthText = preset.toString() },
                            label = { Text("$preset mm") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }

                Text(
                    text = "Hinge side",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = hingeAtStart,
                        onClick = { hingeAtStart = true },
                        label = { Text("Left / Start") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("door_edit_hinge_start")
                    )
                    FilterChip(
                        selected = !hingeAtStart,
                        onClick = { hingeAtStart = false },
                        label = { Text("Right / End") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("door_edit_hinge_end")
                    )
                }

                Text(
                    text = "Swing direction",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = swingSide >= 0,
                        onClick = { swingSide = 1 },
                        label = { Text("Inward") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("door_edit_swing_pos")
                    )
                    FilterChip(
                        selected = swingSide < 0,
                        onClick = { swingSide = -1 },
                        label = { Text("Outward") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("door_edit_swing_neg")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid && widthVal != null && heightVal != null) {
                        onApply(widthVal, heightVal, hingeAtStart, swingSide)
                    }
                },
                enabled = isValid,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("door_edit_apply_button")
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

/**
 * Focused Window Edit Dialog: edits width, height, and sill height.
 */
@Composable
fun WindowEditDialog(
    opening: WallOpening,
    onDismiss: () -> Unit,
    onApply: (widthMm: Double, heightMm: Double, sillHeightMm: Double) -> Unit
) {
    var widthText by remember(opening.id, opening.widthMm) { mutableStateOf(opening.widthMm.roundToInt().toString()) }
    var heightText by remember(opening.id, opening.heightMm) { mutableStateOf(opening.heightMm.roundToInt().toString()) }
    var sillText by remember(opening.id, opening.sillHeightMm) { mutableStateOf(opening.sillHeightMm.roundToInt().toString()) }

    val widthVal = widthText.toDoubleOrNull()
    val heightVal = heightText.toDoubleOrNull()
    val sillVal = sillText.toDoubleOrNull()
    val isValid = widthVal != null && widthVal in 300.0..6000.0 &&
        heightVal != null && heightVal in 300.0..4000.0 &&
        sillVal != null && sillVal in 0.0..3000.0

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.testTag("window_edit_dialog"),
        title = { Text("Edit Window") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { widthText = it },
                        label = { Text("Width (mm)") },
                        singleLine = true,
                        isError = widthVal == null || widthVal !in 300.0..6000.0,
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchInputColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("window_edit_width_input")
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { heightText = it },
                        label = { Text("Height (mm)") },
                        singleLine = true,
                        isError = heightVal == null || heightVal !in 300.0..4000.0,
                        shape = RoundedCornerShape(16.dp),
                        colors = planSketchInputColors(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("window_edit_height_input")
                    )
                }

                OutlinedTextField(
                    value = sillText,
                    onValueChange = { sillText = it },
                    label = { Text("Sill height (mm)") },
                    singleLine = true,
                    isError = sillVal == null || sillVal !in 0.0..3000.0,
                    shape = RoundedCornerShape(16.dp),
                    colors = planSketchInputColors(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("window_edit_sill_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(900, 1200, 1500, 1800, 2400).forEach { preset ->
                        FilterChip(
                            selected = widthText.toIntOrNull() == preset,
                            onClick = { widthText = preset.toString() },
                            label = { Text("$preset mm") },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isValid && widthVal != null && heightVal != null && sillVal != null) {
                        onApply(widthVal, heightVal, sillVal)
                    }
                },
                enabled = isValid,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("window_edit_apply_button")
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

/**
 * Edit dialog for Furniture, Labels, Dimensions, Rooms, and Freehand Notes when Edit is tapped.
 */
@Composable
fun GenericObjectEditDialog(
    target: SelectionTarget,
    project: Project,
    onDismiss: () -> Unit,
    onUpdateFurniture: (String, String, Double, Double, Float, Long) -> Unit,
    onUpdateLabel: (String, String, Long) -> Unit,
    onUpdateRoom: (String, String, Long) -> Unit,
    onUpdateDimensionColor: (String, Long) -> Unit
) {
    when (target) {
        is SelectionTarget.FurnitureTarget -> {
            val item: FurnitureItem = project.furniture.firstOrNull { it.id == target.furnitureId } ?: return
            var name by remember(item.id) { mutableStateOf(item.name) }
            var widthText by remember(item.id) { mutableStateOf(item.widthMm.roundToInt().toString()) }
            var depthText by remember(item.id) { mutableStateOf(item.depthMm.roundToInt().toString()) }
            var rotText by remember(item.id) { mutableStateOf(item.rotationDeg.roundToInt().toString()) }
            var colorArgb by remember(item.id) { mutableLongStateOf(item.colorArgb) }

            val wVal = widthText.toDoubleOrNull()
            val dVal = depthText.toDoubleOrNull()
            val rVal = rotText.toFloatOrNull()
            val valid = wVal != null && wVal >= 150.0 && dVal != null && dVal >= 150.0 && rVal != null

            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("furniture_edit_dialog"),
                title = { Text("Edit Furniture") },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Name") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = widthText,
                                onValueChange = { widthText = it },
                                label = { Text("Width (mm)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchInputColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = depthText,
                                onValueChange = { depthText = it },
                                label = { Text("Depth (mm)") },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = planSketchInputColors(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = rotText,
                            onValueChange = { rotText = it },
                            label = { Text("Rotation (°)") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )
                        DialogColorSwatchRow(
                            swatches = ArchitecturalPalette.wallSwatches,
                            selectedArgb = colorArgb,
                            onSelect = { colorArgb = it }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (valid && wVal != null && dVal != null && rVal != null) {
                                onUpdateFurniture(item.id, name, wVal, dVal, rVal, colorArgb)
                                onDismiss()
                            }
                        },
                        enabled = valid,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is SelectionTarget.LabelTarget -> {
            val label: PlanLabel = project.labels.firstOrNull { it.id == target.labelId } ?: return
            var text by remember(label.id) { mutableStateOf(label.text) }
            var colorArgb by remember(label.id) { mutableLongStateOf(label.colorArgb) }

            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("label_edit_dialog"),
                title = { Text("Edit Label") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Label text") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        DialogColorSwatchRow(
                            swatches = ArchitecturalPalette.wallSwatches,
                            selectedArgb = colorArgb,
                            onSelect = { colorArgb = it }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (text.isNotBlank()) {
                                onUpdateLabel(label.id, text, colorArgb)
                                onDismiss()
                            }
                        },
                        enabled = text.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is SelectionTarget.RoomTarget -> {
            val room: Room = project.rooms.firstOrNull { it.id == target.roomId } ?: return
            var name by remember(room.id) { mutableStateOf(room.name) }
            var colorArgb by remember(room.id) { mutableLongStateOf(room.colorArgb) }

            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("room_edit_dialog"),
                title = { Text("Edit Room") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Room name") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = planSketchInputColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        DialogColorSwatchRow(
                            swatches = ArchitecturalPalette.roomSwatches,
                            selectedArgb = colorArgb,
                            onSelect = { colorArgb = it }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdateRoom(room.id, name, colorArgb)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is SelectionTarget.DimensionTarget -> {
            val dim: DimensionLine = project.dimensions.firstOrNull { it.id == target.dimensionId } ?: return
            var colorArgb by remember(dim.id) { mutableLongStateOf(dim.colorArgb) }

            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("dimension_edit_dialog"),
                title = { Text("Edit Dimension") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Measured: ${GeometryEngine.formatLength(dim.lengthMm, project.settings.unitSystem, project.settings.dimensionDecimals)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DialogColorSwatchRow(
                            swatches = ArchitecturalPalette.wallSwatches,
                            selectedArgb = colorArgb,
                            onSelect = { colorArgb = it }
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdateDimensionColor(dim.id, colorArgb)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(stringResource(R.string.action_apply))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            )
        }

        is SelectionTarget.NoteTarget -> {
            val note: FreehandNote = project.freehandNotes.firstOrNull { it.id == target.noteId } ?: return
            AlertDialog(
                onDismissRequest = onDismiss,
                shape = RoundedCornerShape(24.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                modifier = Modifier.testTag("note_edit_dialog"),
                title = { Text("Freehand Stroke") },
                text = {
                    Text(
                        text = "${note.pointsMm.size} points. Drag directly on the canvas to reposition or use Delete to remove.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        else -> Unit
    }
}

@Composable
private fun DialogColorSwatchRow(
    swatches: List<Pair<String, Long>>,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        swatches.forEach { (label, argb) ->
            val selected = argb == selectedArgb
            val displayColor = Color(argb).copy(alpha = 0.92f)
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
                        this.contentDescription = "$label color"
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(displayColor)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = checkTint,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
