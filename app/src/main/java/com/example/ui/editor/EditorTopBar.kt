package com.example.ui.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.ui.common.SyncStatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors

/**
 * Clean Phase 2 editor top bar:
 * Back · Project name with room count & total area · Undo · Redo · Share/Export · Overflow menu.
 * Every interactive target is at least 48dp.
 */
@Composable
fun EditorTopBar(
    projectName: String,
    roomCount: Int,
    totalAreaLabel: String,
    saveStatus: SaveStatus,
    syncStatus: SyncIndicatorState,
    isReadOnly: Boolean,
    is3DMode: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    themeMode: ThemeMode,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onTriggerSync: () -> Unit,
    onOpenShare: () -> Unit,
    onOpenSummary: () -> Unit,
    onOpenHistory: () -> Unit,
    onRecenterView: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBoardBackground: () -> Unit = {},
    onCycleTheme: () -> Unit,
    onOpenHints: () -> Unit,
    isLocalOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    var showShareExportMenu by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }

    val effectiveSyncState = when {
        isLocalOnly -> SyncIndicatorState.SAVED_ON_DEVICE
        saveStatus == SaveStatus.SAVING && syncStatus == SyncIndicatorState.SYNCED -> SyncIndicatorState.SYNCING
        else -> syncStatus
    }
    val syncDotColor = when (effectiveSyncState) {
        SyncIndicatorState.SYNCED -> MaterialTheme.colorScheme.primary
        SyncIndicatorState.SYNCING -> MaterialTheme.colorScheme.tertiary
        SyncIndicatorState.SAVED_ON_DEVICE -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
        SyncIndicatorState.SYNC_FAILED -> MaterialTheme.colorScheme.error
    }
    val statusText = when (effectiveSyncState) {
        SyncIndicatorState.SAVED_ON_DEVICE -> stringResource(R.string.sync_saved_on_device)
        SyncIndicatorState.SYNCING -> stringResource(R.string.sync_syncing)
        SyncIndicatorState.SYNCED -> stringResource(R.string.sync_synced)
        SyncIndicatorState.SYNC_FAILED -> stringResource(R.string.sync_failed)
    }
    val roomsText = if (roomCount == 1) "1 room" else "$roomCount rooms"

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("editor_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("editor_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_home),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Project name + live save/sync status & room/area summary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = stringResource(R.string.cd_summary_panel)) {
                            if (effectiveSyncState == SyncIndicatorState.SYNC_FAILED) {
                                onTriggerSync()
                            } else {
                                onOpenSummary()
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("editor_title_summary_area")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = projectName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isReadOnly) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_view_only),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.testTag("editor_save_sync_status")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(syncDotColor)
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (effectiveSyncState == SyncIndicatorState.SYNC_FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "· $roomsText · $totalAreaLabel",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Undo / Redo (hidden for read-only viewers; works in both 2D and 3D)
                if (!isReadOnly) {
                    val undoEnabled = canUndo
                    val redoEnabled = canRedo
                    IconButton(
                        onClick = onUndo,
                        enabled = undoEnabled,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tool_undo")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = stringResource(R.string.action_undo),
                            tint = if (undoEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                            }
                        )
                    }

                    IconButton(
                        onClick = onRedo,
                        enabled = redoEnabled,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("tool_redo")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = stringResource(R.string.action_redo),
                            tint = if (redoEnabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                            }
                        )
                    }
                }

                // Share / Export quick menu
                Box {
                    IconButton(
                        onClick = { showShareExportMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_share_export_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = stringResource(R.string.cd_share_or_export),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DropdownMenu(
                        expanded = showShareExportMenu,
                        onDismissRequest = { showShareExportMenu = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_export_plan)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                showShareExportMenu = false
                                onOpenExport()
                            },
                            modifier = Modifier.testTag("editor_export_button")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.menu_share_collaborators)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.GroupAdd,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                showShareExportMenu = false
                                onOpenShare()
                            },
                            modifier = Modifier.testTag("editor_share_button")
                        )
                    }
                }

                // Top bar overflow menu (sync status, version history, settings, theme, tips)
                Box {
                    IconButton(
                        onClick = { showTopMenu = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("editor_top_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    DropdownMenu(
                        expanded = showTopMenu,
                        onDismissRequest = { showTopMenu = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        // Save & Sync status header row
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SyncStatusPill(
                                        status = effectiveSyncState,
                                        onClick = {
                                            showTopMenu = false
                                            onTriggerSync()
                                        }
                                    )
                                    Text(
                                        text = if (saveStatus == SaveStatus.SAVING) {
                                            stringResource(R.string.status_saving)
                                        } else {
                                            stringResource(R.string.status_saved)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                showTopMenu = false
                                onTriggerSync()
                            },
                            modifier = Modifier.testTag("editor_menu_sync_status")
                        )

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.summary_title)) },
                            leadingIcon = { Icon(Icons.Outlined.Analytics, contentDescription = null) },
                            trailingIcon = {
                                Text(
                                    text = totalAreaLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                showTopMenu = false
                                onOpenSummary()
                            },
                            modifier = Modifier.testTag("editor_summary_button")
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.version_history_title)) },
                            leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) },
                            onClick = {
                                showTopMenu = false
                                onOpenHistory()
                            },
                            modifier = Modifier.testTag("editor_history_button")
                        )

                        if (!isReadOnly && !is3DMode) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.menu_board_background)) },
                                leadingIcon = { Icon(Icons.Outlined.Wallpaper, contentDescription = null) },
                                onClick = {
                                    showTopMenu = false
                                    onOpenBoardBackground()
                                },
                                modifier = Modifier.testTag("editor_board_background_button")
                            )
                        }

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_title_project)) },
                            leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                            onClick = {
                                showTopMenu = false
                                onOpenSettings()
                            },
                            modifier = Modifier.testTag("editor_settings_gear_button")
                        )

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        if (!is3DMode) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.cd_reset_view)) },
                                leadingIcon = { Icon(Icons.Outlined.CenterFocusStrong, contentDescription = null) },
                                onClick = {
                                    showTopMenu = false
                                    onRecenterView()
                                },
                                modifier = Modifier.testTag("recenter_view_button")
                            )
                        }

                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (themeMode == ThemeMode.DARK) "Switch to Light Theme" else "Switch to Dark Theme"
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (themeMode == ThemeMode.DARK) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showTopMenu = false
                                onCycleTheme()
                            },
                            modifier = Modifier.testTag("editor_theme_button")
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.cd_help_hints)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null) },
                            onClick = {
                                showTopMenu = false
                                onOpenHints()
                            },
                            modifier = Modifier.testTag("editor_hints_button")
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        }
    }
}

/**
 * Centered 2D / 3D segmented switch positioned directly below the top bar.
 * Both segments reserve at least 48dp touch targets.
 */
@Composable
fun EditorViewModeSegmentedSwitch(
    is3DMode: Boolean,
    onSelect3D: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalPlanSketchColors.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = extColors.segmentedBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
        modifier = modifier.testTag("editor_2d_3d_switch")
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ViewModeSegmentItem(
                label = stringResource(R.string.mode_2d),
                icon = Icons.Outlined.GridView,
                selected = !is3DMode,
                onClick = { if (is3DMode) onSelect3D(false) },
                testTag = "segment_2d_button"
            )
            ViewModeSegmentItem(
                label = stringResource(R.string.mode_3d),
                icon = Icons.Outlined.ViewInAr,
                selected = is3DMode,
                onClick = { if (!is3DMode) onSelect3D(true) },
                testTag = "toggle_2d_3d_button"
            )
        }
    }
}

@Composable
private fun ViewModeSegmentItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "segment_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 180),
        label = "segment_fg"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        shadowElevation = if (selected) 2.dp else 0.dp,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .widthIn(min = 84.dp)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
                this.contentDescription = "$label view"
            }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
