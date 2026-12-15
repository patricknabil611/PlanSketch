package com.example.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.AutoFixNormal
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LinearScale
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SensorDoor
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.outlined.Window
import androidx.compose.material.icons.rounded.AutoFixNormal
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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.EditorTool
import com.example.model.HandednessMode
import com.example.model.ProjectVersion
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.DateFormat
import java.util.Date

/**
 * Vertical left-hand drafting tool rail used on tablets and landscape phones.
 * Keeps every tool, Undo/Redo, and Version History accessible with >= 48dp targets
 * while leaving maximum vertical drafting canvas unobstructed.
 */
@Composable
fun EditorLeftToolRail(
    activeTool: EditorTool,
    isFurnitureLibraryOpen: Boolean,
    isVersionHistoryOpen: Boolean,
    isStylusPanMode: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onSelectTool: (EditorTool) -> Unit,
    onOpenFurnitureLibrary: () -> Unit,
    onToggleVersionHistory: () -> Unit,
    onToggleStylusPanMode: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 4.dp,
        modifier = modifier
            .fillMaxHeight()
            .width(82.dp)
            .testTag("editor_left_tool_rail")
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            RailToolItem(
                label = stringResource(R.string.tool_select),
                icon = if (activeTool == EditorTool.SELECT) Icons.Rounded.NearMe else Icons.Outlined.NearMe,
                selected = activeTool == EditorTool.SELECT && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.SELECT) },
                testTag = "tool_select"
            )
            RailToolItem(
                label = stringResource(R.string.tool_wall),
                icon = if (activeTool == EditorTool.WALL) Icons.Rounded.LinearScale else Icons.Outlined.LinearScale,
                selected = activeTool == EditorTool.WALL && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.WALL) },
                testTag = "tool_wall"
            )
            RailToolItem(
                label = stringResource(R.string.tool_door),
                icon = if (activeTool == EditorTool.DOOR) Icons.Rounded.SensorDoor else Icons.Outlined.SensorDoor,
                selected = activeTool == EditorTool.DOOR && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.DOOR) },
                testTag = "tool_door"
            )
            RailToolItem(
                label = stringResource(R.string.tool_window),
                icon = if (activeTool == EditorTool.WINDOW) Icons.Rounded.Window else Icons.Outlined.Window,
                selected = activeTool == EditorTool.WINDOW && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.WINDOW) },
                testTag = "tool_window"
            )
            RailToolItem(
                label = stringResource(R.string.tool_furnish),
                icon = Icons.Outlined.Chair,
                selected = isFurnitureLibraryOpen,
                onClick = onOpenFurnitureLibrary,
                testTag = "tool_furnish"
            )
            RailToolItem(
                label = stringResource(R.string.tool_room),
                icon = if (activeTool == EditorTool.ROOM) Icons.Rounded.GridView else Icons.Outlined.GridView,
                selected = activeTool == EditorTool.ROOM && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.ROOM) },
                testTag = "tool_room"
            )
            RailToolItem(
                label = stringResource(R.string.tool_dimension),
                icon = if (activeTool == EditorTool.DIMENSION) Icons.Rounded.Straighten else Icons.Outlined.Straighten,
                selected = activeTool == EditorTool.DIMENSION && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.DIMENSION) },
                testTag = "tool_dimension"
            )
            RailToolItem(
                label = stringResource(R.string.tool_freehand),
                icon = if (activeTool == EditorTool.FREEHAND) Icons.Rounded.Draw else Icons.Outlined.Draw,
                selected = activeTool == EditorTool.FREEHAND && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.FREEHAND) },
                testTag = "tool_freehand"
            )
            RailToolItem(
                label = stringResource(R.string.tool_label),
                icon = if (activeTool == EditorTool.LABEL) Icons.Rounded.Title else Icons.Outlined.Title,
                selected = activeTool == EditorTool.LABEL && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.LABEL) },
                testTag = "tool_label"
            )
            RailToolItem(
                label = stringResource(R.string.tool_eraser),
                icon = if (activeTool == EditorTool.ERASER) Icons.Rounded.AutoFixNormal else Icons.Outlined.AutoFixNormal,
                selected = activeTool == EditorTool.ERASER && !isStylusPanMode,
                onClick = { onSelectTool(EditorTool.ERASER) },
                testTag = "tool_eraser"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            RailToolItem(
                label = "Pan",
                icon = Icons.Outlined.PanTool,
                selected = isStylusPanMode,
                onClick = onToggleStylusPanMode,
                testTag = "rail_stylus_pan_toggle"
            )
            RailToolItem(
                label = "History",
                icon = Icons.Outlined.History,
                selected = isVersionHistoryOpen,
                onClick = onToggleVersionHistory,
                testTag = "rail_version_history_button"
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            RailActionItem(
                label = stringResource(R.string.action_undo),
                icon = Icons.AutoMirrored.Rounded.Undo,
                enabled = canUndo,
                onClick = onUndo,
                testTag = "tool_undo"
            )
            RailActionItem(
                label = stringResource(R.string.action_redo),
                icon = Icons.AutoMirrored.Rounded.Redo,
                enabled = canRedo,
                onClick = onRedo,
                testTag = "tool_redo"
            )
        }
    }
}

@Composable
private fun RailToolItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .semantics {
                this.selected = selected
                this.role = Role.Tab
                this.contentDescription = label
            }
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RailActionItem(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val tint = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.34f)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp)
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

/**
 * Thumb-zone quick action pill bar for one-handed portrait phone use.
 * Anchors right or left based on the user's preferred handedness.
 */
@Composable
fun PhoneOneHandedQuickBar(
    handedness: HandednessMode,
    isStylusPanMode: Boolean,
    is3DMode: Boolean,
    totalAreaLabel: String?,
    onToggleStylusPan: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSummary: () -> Unit,
    onRecenter: () -> Unit,
    onToggle3D: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alignment = if (handedness == HandednessMode.RIGHT) Alignment.CenterEnd else Alignment.CenterStart
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        contentAlignment = alignment
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 4.dp,
            modifier = Modifier.testTag("one_handed_quick_bar")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onToggleStylusPan,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("one_handed_pan_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PanTool,
                        contentDescription = stringResource(R.string.cd_stylus_pan_toggle),
                        tint = if (isStylusPanMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRecenter,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("one_handed_recenter_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CenterFocusStrong,
                        contentDescription = stringResource(R.string.cd_reset_view),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("one_handed_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = stringResource(R.string.cd_version_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onOpenSummary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("one_handed_summary_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Analytics,
                        contentDescription = totalAreaLabel ?: stringResource(R.string.cd_summary_panel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggle3D,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("one_handed_3d_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ViewInAr,
                        contentDescription = stringResource(R.string.cd_toggle_3d),
                        tint = if (is3DMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Non-blocking center empty-state overlay shown only when a floor plan has zero geometry.
 * Automatically animates away as soon as the user draws their first wall or places an item.
 */
@Composable
fun EmptyCanvasGuideOverlay(
    visible: Boolean,
    onStartWallTool: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
        ),
        exit = fadeOut() + scaleOut(targetScale = 0.95f),
        modifier = modifier
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp)
                .testTag("empty_canvas_guide")
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Architecture,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.empty_canvas_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.empty_canvas_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                FilledTonalButton(
                    onClick = onStartWallTool,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.LinearScale, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sketch First Wall")
                }
            }
        }
    }
}

/**
 * Reusable Version History content for both tablet docked side panel and phone modal sheet.
 */
@Composable
fun VersionHistoryContent(
    versions: List<ProjectVersion>,
    isReadOnly: Boolean,
    isDockedSidePanel: Boolean,
    onRestoreVersion: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.version_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.version_history_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("close_version_history_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_inspector)
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (versions.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
                Text(
                    text = stringResource(R.string.version_history_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.version_history_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val listModifier = if (isDockedSidePanel) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true)
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                modifier = listModifier
            ) {
                itemsIndexed(versions, key = { _, item -> item.id }) { index, version ->
                    val formattedTime = remember(version.savedAt) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(version.savedAt))
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (index == 0) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            if (index == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("version_history_item_${version.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (index == 0) "Latest Snapshot" else "Snapshot #${versions.size - index}",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formattedTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = version.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isReadOnly) {
                                Button(
                                    onClick = { onRestoreVersion(version.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("restore_version_${version.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Restore,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.version_history_restore),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VersionHistorySheet(
    versions: List<ProjectVersion>,
    isReadOnly: Boolean,
    onRestoreVersion: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .testTag("version_history_sheet")
        ) {
            VersionHistoryContent(
                versions = versions,
                isReadOnly = isReadOnly,
                isDockedSidePanel = false,
                onRestoreVersion = onRestoreVersion,
                onDismiss = onDismiss
            )
        }
    }
}
