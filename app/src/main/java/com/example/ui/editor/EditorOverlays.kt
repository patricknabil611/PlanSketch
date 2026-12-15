package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AlignHorizontalCenter
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ControlPointDuplicate
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.SensorDoor
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.ViewStream
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.SensorDoor
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Window
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AlignOption
import com.example.model.DistributeOption
import com.example.model.EditorTool
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.ui.common.SyncStatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

@Composable
fun EditorTopHud(
    projectName: String,
    saveStatus: SaveStatus,
    syncStatus: SyncIndicatorState,
    isReadOnly: Boolean,
    is3DMode: Boolean,
    totalAreaLabel: String?,
    sPenOnlyMode: Boolean,
    isStylusPanMode: Boolean,
    isPalmRejectionActive: Boolean,
    themeMode: ThemeMode,
    onBack: () -> Unit,
    onTriggerSync: () -> Unit,
    onToggle3DMode: () -> Unit,
    onOpenShare: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenHistory: () -> Unit,
    onToggleSPenOnly: () -> Unit,
    onToggleStylusPan: () -> Unit,
    onRecenterView: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenHints: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 3.dp,
            modifier = Modifier.weight(1f, fill = false)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 12.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_home)
                    )
                }
                Column(modifier = Modifier.widthIn(max = 156.dp)) {
                    Text(
                        text = projectName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SyncStatusPill(
                            status = if (saveStatus == SaveStatus.SAVING && syncStatus == SyncIndicatorState.SYNCED) {
                                SyncIndicatorState.SYNCING
                            } else {
                                syncStatus
                            },
                            onClick = onTriggerSync
                        )
                        if (isReadOnly) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_view_only),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onToggle3DMode,
                    shape = RoundedCornerShape(14.dp),
                    color = if (is3DMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 4.dp, bottom = 4.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_2d_3d_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ViewInAr,
                            contentDescription = stringResource(R.string.cd_toggle_3d),
                            tint = if (is3DMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (is3DMode) stringResource(R.string.mode_2d) else stringResource(R.string.mode_3d),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (is3DMode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
                IconButton(
                    onClick = onOpenShare,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.GroupAdd,
                        contentDescription = stringResource(R.string.cd_share_project)
                    )
                }
                Surface(
                    onClick = onOpenSummary,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 4.dp, bottom = 4.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("editor_summary_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Analytics,
                            contentDescription = stringResource(R.string.cd_summary_panel),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = totalAreaLabel ?: "Area",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = if (totalAreaLabel != null) JetBrainsMonoFontFamily else null,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1
                        )
                    }
                }

                Surface(
                    onClick = onToggleSPenOnly,
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isPalmRejectionActive -> MaterialTheme.colorScheme.tertiaryContainer
                        sPenOnlyMode -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_spen_mode_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (sPenOnlyMode) Icons.Outlined.Edit else Icons.Outlined.PanTool,
                            contentDescription = null,
                            tint = when {
                                isPalmRejectionActive -> MaterialTheme.colorScheme.onTertiaryContainer
                                sPenOnlyMode -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                isPalmRejectionActive -> "S Pen"
                                sPenOnlyMode -> stringResource(R.string.mode_spen_only)
                                else -> stringResource(R.string.mode_touch_draw)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                isPalmRejectionActive -> MaterialTheme.colorScheme.onTertiaryContainer
                                sPenOnlyMode -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1
                        )
                    }
                }

                if (isStylusPanMode) {
                    Surface(
                        onClick = onToggleStylusPan,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .padding(start = 4.dp, top = 4.dp, bottom = 4.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("stylus_pan_active_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PanTool,
                                contentDescription = stringResource(R.string.cd_stylus_pan_toggle),
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Pan",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.cd_version_history)
                    )
                }

                IconButton(
                    onClick = onRecenterView,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("recenter_view_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(R.string.cd_reset_view)
                    )
                }

                IconButton(
                    onClick = onOpenExport,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_export_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.cd_open_export)
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_settings_gear_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_canvas_settings)
                    )
                }

                IconButton(
                    onClick = onCycleTheme,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_theme_button")
                ) {
                    Icon(
                        imageVector = if (themeMode == ThemeMode.DARK) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = stringResource(R.string.cd_theme_toggle)
                    )
                }

                IconButton(
                    onClick = onOpenHints,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_hints_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                        contentDescription = stringResource(R.string.cd_help_hints)
                    )
                }
            }
        }
    }
}

@Composable
fun SelectActionBar(
    selectedCount: Int,
    isMultiSelectMode: Boolean,
    isSelectionLocked: Boolean,
    hasClipboard: Boolean,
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
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 5.dp,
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
                        onDismissRequest = { showAlignMenu = false }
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

            if (selectedCount > 0) {
                CompactActionChip(
                    label = "Delete",
                    icon = Icons.Outlined.Delete,
                    highlighted = false,
                    isDestructive = true,
                    onClick = onDelete,
                    testTag = "action_delete_button"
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
        highlighted -> MaterialTheme.colorScheme.primaryContainer
        isDestructive -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fg = when {
        highlighted -> MaterialTheme.colorScheme.onPrimaryContainer
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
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

@Composable
fun FloatingBottomToolbar(
    activeTool: EditorTool,
    isFurnitureLibraryOpen: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onSelectTool: (EditorTool) -> Unit,
    onOpenFurnitureLibrary: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ToolDockButton(
                    label = stringResource(R.string.tool_select),
                    icon = if (activeTool == EditorTool.SELECT) Icons.Rounded.NearMe else Icons.Outlined.NearMe,
                    selected = activeTool == EditorTool.SELECT,
                    onClick = { onSelectTool(EditorTool.SELECT) },
                    testTag = "tool_select"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_wall),
                    icon = if (activeTool == EditorTool.WALL) Icons.Rounded.LinearScale else Icons.Outlined.LinearScale,
                    selected = activeTool == EditorTool.WALL,
                    onClick = { onSelectTool(EditorTool.WALL) },
                    testTag = "tool_wall"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_door),
                    icon = if (activeTool == EditorTool.DOOR) Icons.Rounded.SensorDoor else Icons.Outlined.SensorDoor,
                    selected = activeTool == EditorTool.DOOR,
                    onClick = { onSelectTool(EditorTool.DOOR) },
                    testTag = "tool_door"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_window),
                    icon = if (activeTool == EditorTool.WINDOW) Icons.Rounded.Window else Icons.Outlined.Window,
                    selected = activeTool == EditorTool.WINDOW,
                    onClick = { onSelectTool(EditorTool.WINDOW) },
                    testTag = "tool_window"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_furnish),
                    icon = Icons.Outlined.Chair,
                    selected = isFurnitureLibraryOpen,
                    onClick = onOpenFurnitureLibrary,
                    testTag = "tool_furnish"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_room),
                    icon = if (activeTool == EditorTool.ROOM) Icons.Rounded.GridView else Icons.Outlined.GridView,
                    selected = activeTool == EditorTool.ROOM,
                    onClick = { onSelectTool(EditorTool.ROOM) },
                    testTag = "tool_room"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_dimension),
                    icon = if (activeTool == EditorTool.DIMENSION) Icons.Rounded.Straighten else Icons.Outlined.Straighten,
                    selected = activeTool == EditorTool.DIMENSION,
                    onClick = { onSelectTool(EditorTool.DIMENSION) },
                    testTag = "tool_dimension"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_freehand),
                    icon = if (activeTool == EditorTool.FREEHAND) Icons.Rounded.Draw else Icons.Outlined.Draw,
                    selected = activeTool == EditorTool.FREEHAND,
                    onClick = { onSelectTool(EditorTool.FREEHAND) },
                    testTag = "tool_freehand"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_label),
                    icon = if (activeTool == EditorTool.LABEL) Icons.Rounded.Title else Icons.Outlined.Title,
                    selected = activeTool == EditorTool.LABEL,
                    onClick = { onSelectTool(EditorTool.LABEL) },
                    testTag = "tool_label"
                )
                ToolDockButton(
                    label = stringResource(R.string.tool_eraser),
                    icon = if (activeTool == EditorTool.ERASER) Icons.Rounded.AutoFixNormal else Icons.Outlined.AutoFixNormal,
                    selected = activeTool == EditorTool.ERASER,
                    onClick = { onSelectTool(EditorTool.ERASER) },
                    testTag = "tool_eraser"
                )

                VerticalDivider(
                    modifier = Modifier
                        .height(34.dp)
                        .padding(horizontal = 4.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ActionDockButton(
                    label = stringResource(R.string.action_undo),
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    enabled = canUndo,
                    onClick = onUndo,
                    testTag = "tool_undo"
                )
                ActionDockButton(
                    label = stringResource(R.string.action_redo),
                    icon = Icons.AutoMirrored.Rounded.Redo,
                    enabled = canRedo,
                    onClick = onRedo,
                    testTag = "tool_redo"
                )
            }
        }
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
        shape = RoundedCornerShape(16.dp),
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
private fun ToolDockButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 52.dp)
                .padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActionDockButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 48.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1
            )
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
                shape = RoundedCornerShape(16.dp),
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
                "S Pen Hover Snap & Shortcuts",
                "Hover your S Pen over corners, walls, or furniture to preview live snap magnets before touching down. Press the barrel button to toggle Pan/Draw (or Undo), and double-tap the pen to jump between your last two tools.",
                "1 / 4"
            ),
            Triple(
                "Walls, Doors, Windows & Furniture",
                "Sketch walls freely — they straighten automatically with live millimetre lengths. Tap any wall with Door or Window to place and slide openings, or open Furnish to drop beds, sofas, kitchen units, and bath fixtures.",
                "2 / 4"
            ),
            Triple(
                "Rooms, 3D Walkthrough & Export",
                "Close a wall loop and tap inside with the Room tool to calculate area and floor color. Tap 3D in the top bar anytime for an instant read-only walkthrough at 1.6m eye level, or export crisp HD PNG & PDF blueprints.",
                "3 / 4"
            ),
            Triple(
                "20-Version History & Layout",
                "PlanSketch autosaves up to 20 snapshots so you can restore earlier designs from the History icon. Configure S Pen shortcuts, haptics, and one-handed phone ergonomics in Settings.",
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
            shape = RoundedCornerShape(22.dp),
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
                modifier = Modifier.padding(18.dp),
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
                    TextButton(onClick = onDismiss) {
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
                        shape = RoundedCornerShape(12.dp),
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
