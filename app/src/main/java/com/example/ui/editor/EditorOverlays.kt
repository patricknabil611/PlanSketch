package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlignHorizontalCenter
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ControlPointDuplicate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SensorDoor
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.SensorDoor
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AlignOption
import com.example.model.DistributeOption
import com.example.model.EditorTool
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import kotlinx.coroutines.delay

@Composable
fun SelectActionBar(
    selectedCount: Int,
    isMultiSelectMode: Boolean,
    isSelectionLocked: Boolean,
    hasClipboard: Boolean,
    onEdit: (() -> Unit)? = null,
    onToggleMultiSelect: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleLock: () -> Unit,
    onAlign: (AlignOption) -> Unit,
    onDistribute: (DistributeOption) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAlignMenu by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = modifier
            .padding(horizontal = 12.dp)
            .testTag("select_action_bar")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (selectedCount == 1 && onEdit != null) {
                CompactActionChip(
                    label = stringResource(R.string.action_edit),
                    icon = Icons.Outlined.Edit,
                    highlighted = !isSelectionLocked,
                    onClick = onEdit,
                    testTag = "action_edit_button"
                )
            }

            if (selectedCount > 0) {
                CompactActionChip(
                    label = stringResource(R.string.action_delete),
                    icon = Icons.Outlined.Delete,
                    highlighted = false,
                    isDestructive = true,
                    onClick = onDelete,
                    testTag = "action_delete_button"
                )
            }

            CompactActionChip(
                label = if (isMultiSelectMode) "Multi ON" else "Multi",
                icon = Icons.Outlined.SelectAll,
                highlighted = isMultiSelectMode,
                onClick = onToggleMultiSelect,
                testTag = "toggle_multiselect_button"
            )

            if (selectedCount > 0) {
                CompactActionChip(
                    label = "Copy",
                    icon = Icons.Outlined.ContentCopy,
                    highlighted = false,
                    onClick = onCopy,
                    testTag = "action_copy_button"
                )
            }

            if (hasClipboard) {
                CompactActionChip(
                    label = "Paste",
                    icon = Icons.Outlined.ContentPaste,
                    highlighted = false,
                    onClick = onPaste,
                    testTag = "action_paste_button"
                )
            }

            if (selectedCount > 0) {
                CompactActionChip(
                    label = "Duplicate",
                    icon = Icons.Outlined.ControlPointDuplicate,
                    highlighted = false,
                    onClick = onDuplicate,
                    testTag = "action_duplicate_button"
                )
                CompactActionChip(
                    label = if (isSelectionLocked) "Unlock" else "Lock",
                    icon = if (isSelectionLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    highlighted = isSelectionLocked,
                    onClick = onToggleLock,
                    testTag = "action_lock_button"
                )
            }

            if (selectedCount >= 2) {
                Box {
                    CompactActionChip(
                        label = "Align",
                        icon = Icons.Outlined.AlignHorizontalCenter,
                        highlighted = showAlignMenu,
                        onClick = { showAlignMenu = true },
                        testTag = "action_align_button"
                    )
                    DropdownMenu(
                        expanded = showAlignMenu,
                        onDismissRequest = { showAlignMenu = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        AlignOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text("Align ${option.label}") },
                                onClick = {
                                    showAlignMenu = false
                                    onAlign(option)
                                }
                            )
                        }
                    }
                }
            }

            if (selectedCount >= 3) {
                CompactActionChip(
                    label = "Dist H",
                    icon = Icons.Outlined.ViewColumn,
                    highlighted = false,
                    onClick = { onDistribute(DistributeOption.HORIZONTAL) },
                    testTag = "action_distribute_h_button"
                )
                CompactActionChip(
                    label = "Dist V",
                    icon = Icons.Outlined.ViewStream,
                    highlighted = false,
                    onClick = { onDistribute(DistributeOption.VERTICAL) },
                    testTag = "action_distribute_v_button"
                )
            }
        }
    }
}

@Composable
private fun CompactActionChip(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false
) {
    val bg = when {
        highlighted -> MaterialTheme.colorScheme.primary
        isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fg = when {
        highlighted -> MaterialTheme.colorScheme.onPrimary
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

/**
 * Floating rounded bottom toolbar with icons only:
 * Select, Wall, Room, Door, Window, Eraser, More.
 * Active tool receives a filled primary background; double tap displays a tool name tooltip.
 * Every button reserves at least a 48dp touch target.
 */
@Composable
fun FloatingBottomToolbar(
    activeTool: EditorTool,
    isFurnitureLibraryOpen: Boolean,
    syncStatus: SyncIndicatorState,
    themeMode: ThemeMode,
    activeDrawColorArgb: Long? = null,
    onSelectTool: (EditorTool) -> Unit,
    onOpenDrawingColorPicker: () -> Unit = {},
    onOpenBoardBackgroundPicker: () -> Unit = {},
    onOpenFurnitureLibrary: () -> Unit,
    onStartCalibration: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenHistory: () -> Unit,
    onRecenterView: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenHints: () -> Unit,
    onTriggerSync: () -> Unit,
    onDoubleTapHaptic: () -> Unit,
    includeNavigationBarsPadding: Boolean = true,
    modifier: Modifier = Modifier
) {
    var showMoreSheet by remember { mutableStateOf(false) }
    var tooltipLabel by remember { mutableStateOf<String?>(null) }
    var tooltipTriggerKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(tooltipTriggerKey) {
        if (tooltipLabel != null) {
            delay(1800L)
            tooltipLabel = null
        }
    }

    val isSecondaryToolActive = isFurnitureLibraryOpen ||
        activeTool == EditorTool.DIMENSION ||
        activeTool == EditorTool.FREEHAND ||
        activeTool == EditorTool.LABEL ||
        activeTool == EditorTool.CALIBRATE

    fun showTooltip(name: String) {
        onDoubleTapHaptic()
        tooltipLabel = name
        tooltipTriggerKey++
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (includeNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(
                horizontal = 6.dp,
                vertical = if (includeNavigationBarsPadding) 10.dp else 4.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AnimatedVisibility(
            visible = tooltipLabel != null,
            enter = fadeIn(tween(120)) + slideInVertically { it / 3 },
            exit = fadeOut(tween(150)) + slideOutVertically { it / 3 }
        ) {
            tooltipLabel?.let { label ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 4.dp,
                    modifier = Modifier.testTag("toolbar_tooltip_pill")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp,
            modifier = Modifier.testTag("floating_bottom_toolbar")
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                val selectLabel = stringResource(R.string.tool_select)
                val wallLabel = stringResource(R.string.tool_wall)
                val roomLabel = stringResource(R.string.tool_room)
                val doorLabel = stringResource(R.string.tool_door)
                val windowLabel = stringResource(R.string.tool_window)
                val eraserLabel = stringResource(R.string.tool_eraser)
                val moreLabel = stringResource(R.string.tool_more)

                FloatingIconToolButton(
                    label = selectLabel,
                    icon = if (activeTool == EditorTool.SELECT && !isSecondaryToolActive) Icons.Rounded.NearMe else Icons.Outlined.NearMe,
                    selected = activeTool == EditorTool.SELECT && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.SELECT) },
                    onDoubleClick = { showTooltip(selectLabel) },
                    testTag = "tool_select"
                )
                FloatingIconToolButton(
                    label = wallLabel,
                    icon = if (activeTool == EditorTool.WALL && !isSecondaryToolActive) Icons.Rounded.LinearScale else Icons.Outlined.LinearScale,
                    selected = activeTool == EditorTool.WALL && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.WALL) },
                    onDoubleClick = { showTooltip(wallLabel) },
                    testTag = "tool_wall"
                )
                FloatingIconToolButton(
                    label = roomLabel,
                    icon = if (activeTool == EditorTool.ROOM && !isSecondaryToolActive) Icons.Rounded.GridView else Icons.Outlined.GridView,
                    selected = activeTool == EditorTool.ROOM && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.ROOM) },
                    onDoubleClick = { showTooltip(roomLabel) },
                    testTag = "tool_room"
                )
                FloatingIconToolButton(
                    label = doorLabel,
                    icon = if (activeTool == EditorTool.DOOR && !isSecondaryToolActive) Icons.Rounded.SensorDoor else Icons.Outlined.SensorDoor,
                    selected = activeTool == EditorTool.DOOR && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.DOOR) },
                    onDoubleClick = { showTooltip(doorLabel) },
                    testTag = "tool_door"
                )
                FloatingIconToolButton(
                    label = windowLabel,
                    icon = if (activeTool == EditorTool.WINDOW && !isSecondaryToolActive) Icons.Rounded.Window else Icons.Outlined.Window,
                    selected = activeTool == EditorTool.WINDOW && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.WINDOW) },
                    onDoubleClick = { showTooltip(windowLabel) },
                    testTag = "tool_window"
                )
                FloatingIconToolButton(
                    label = eraserLabel,
                    icon = if (activeTool == EditorTool.ERASER && !isSecondaryToolActive) Icons.Rounded.AutoFixNormal else Icons.Outlined.AutoFixNormal,
                    selected = activeTool == EditorTool.ERASER && !isSecondaryToolActive,
                    onClick = { onSelectTool(EditorTool.ERASER) },
                    onDoubleClick = { showTooltip(eraserLabel) },
                    testTag = "tool_eraser"
                )

                val colorLabel = stringResource(R.string.tool_color)
                FloatingColorToolButton(
                    label = colorLabel,
                    activeColorArgb = activeDrawColorArgb,
                    onClick = onOpenDrawingColorPicker,
                    onDoubleClick = { showTooltip(colorLabel) },
                    testTag = "tool_drawing_color"
                )

                FloatingIconToolButton(
                    label = moreLabel,
                    icon = if (showMoreSheet || isSecondaryToolActive) Icons.Rounded.MoreHoriz else Icons.Outlined.MoreHoriz,
                    selected = showMoreSheet || isSecondaryToolActive,
                    onClick = { showMoreSheet = true },
                    onDoubleClick = { showTooltip(moreLabel) },
                    testTag = "tool_more"
                )
            }
        }
    }

    if (showMoreSheet) {
        EditorMoreBottomSheet(
            activeTool = activeTool,
            isFurnitureLibraryOpen = isFurnitureLibraryOpen,
            syncStatus = syncStatus,
            themeMode = themeMode,
            onSelectTool = onSelectTool,
            onOpenFurnitureLibrary = onOpenFurnitureLibrary,
            onStartCalibration = onStartCalibration,
            onOpenSettings = onOpenSettings,
            onOpenBoardBackgroundPicker = onOpenBoardBackgroundPicker,
            onOpenSummary = onOpenSummary,
            onOpenHistory = onOpenHistory,
            onRecenterView = onRecenterView,
            onCycleTheme = onCycleTheme,
            onOpenHints = onOpenHints,
            onTriggerSync = onTriggerSync,
            onDismiss = { showMoreSheet = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingColorToolButton(
    label: String,
    activeColorArgb: Long?,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    testTag: String
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hasCustom = activeColorArgb != null
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (hasCustom) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                else Color.Transparent
            )
            .semantics {
                this.selected = hasCustom
                this.role = Role.Button
                this.contentDescription = label
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClickLabel = label,
                onClick = onClick,
                onDoubleClick = onDoubleClick
            )
            .testTag(testTag)
    ) {
        if (activeColorArgb != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(com.example.model.ArchitecturalPalette.opaqueOf(activeColorArgb)))
                    .border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(23.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingIconToolButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    onDoubleClick: () -> Unit,
    testTag: String
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(durationMillis = 160),
        label = "tool_btn_bg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 160),
        label = "tool_btn_tint"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
                this.contentDescription = label
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClickLabel = label,
                onClick = onClick,
                onDoubleClick = onDoubleClick
            )
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(23.dp)
        )
    }
}

@Composable
fun ActiveModeInstructionPill(
    text: String,
    actionLabel: String,
    isAccentWarm: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isAccentWarm) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
        contentColor = if (isAccentWarm) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(
            1.dp,
            if (isAccentWarm) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        ),
        shadowElevation = 4.dp,
        modifier = modifier
            .padding(horizontal = 16.dp)
            .testTag("active_mode_instruction_pill")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f, fill = false)
            )
            TextButton(
                onClick = onAction,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun WallUndoToastBanner(
    conversion: WallUndoConversion?,
    onUndoToFreehand: (WallUndoConversion) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(conversion?.id) {
        if (conversion != null) {
            delay(4800L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = conversion != null,
        enter = slideInVertically { it / 2 } + fadeIn(),
        exit = slideOutVertically { it / 2 } + fadeOut(),
        modifier = modifier
    ) {
        conversion?.let { item ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 420.dp)
                    .testTag("wall_undo_toast")
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.hint_wall_straightened, item.formattedLength),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TextButton(
                        onClick = { onUndoToFreehand(item) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("wall_undo_to_freehand_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_undo),
                            color = MaterialTheme.colorScheme.inversePrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FirstLaunchHintsCard(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by remember(visible) { mutableIntStateOf(0) }
    val hints = remember {
        listOf(
            Triple(
                "One Finger Draws, Two Fingers Navigate",
                "Use one finger (or pen) to draw, select, and drag with the active tool. Pinch or drag with two fingers in any tool to pan and zoom — adding a second finger cancels an accidental stroke cleanly.",
                "1 / 4"
            ),
            Triple(
                "Precision Selection & Double-Tap Options",
                "In Select, touch any element and drag immediately to move it, or tap the same spot to cycle overlapping objects. Double tap any element in any tool to open its options panel.",
                "2 / 4"
            ),
            Triple(
                "Rooms, 3D Walkthrough & Export",
                "Close a wall loop and tap inside with the Room tool to calculate area and floor color. Use the 2D / 3D switch below the top bar for an instant read-only walkthrough at 1.6m eye level, or export crisp HD PNG & PDF blueprints.",
                "3 / 4"
            ),
            Triple(
                "20-Version History & Layout",
                "PlanSketch autosaves up to 20 snapshots so you can restore earlier designs from the top menu or More. Configure haptics and one-handed phone ergonomics in Settings.",
                "4 / 4"
            )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it / 4 },
        exit = fadeOut() + slideOutVertically { -it / 4 },
        modifier = modifier
    ) {
        val (title, body, badge) = hints[step]
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f)
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 460.dp)
                .testTag("first_launch_hints_card")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "QUICK TIP $badge",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Skip")
                    }
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (step > 0) {
                        TextButton(
                            onClick = { step-- },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(stringResource(R.string.action_back))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    Button(
                        onClick = {
                            if (step < hints.lastIndex) step++ else onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("hints_next_button")
                    ) {
                        Text(
                            if (step < hints.lastIndex) stringResource(R.string.action_next)
                            else stringResource(R.string.action_got_it)
                        )
                    }
                }
            }
        }
    }
}
