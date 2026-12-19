package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.Architecture
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EditorTool
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.ui.common.SyncStatusPill
import com.example.ui.theme.LocalPlanSketchColors

private data class MoreGridAction(
    val label: String,
    val icon: ImageVector,
    val isActive: Boolean,
    val testTag: String,
    val onClick: () -> Unit
)

/**
 * Phase 4 "More" modal bottom sheet featuring a clean 3-column grid:
 * Row 1: Freehand, Dimension, Label
 * Row 2: Furniture, Calibrate, Settings
 * Row 3: Summary, History, Fit View
 * Row 4: Theme
 * Plus header sync status & quick tips access.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorMoreBottomSheet(
    activeTool: EditorTool,
    isFurnitureLibraryOpen: Boolean,
    syncStatus: SyncIndicatorState,
    themeMode: ThemeMode,
    onSelectTool: (EditorTool) -> Unit,
    onOpenFurnitureLibrary: () -> Unit,
    onStartCalibration: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBoardBackgroundPicker: () -> Unit = {},
    onOpenSummary: () -> Unit,
    onOpenHistory: () -> Unit,
    onRecenterView: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenHints: () -> Unit,
    onTriggerSync: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val actions = listOf(
        // Primary 6 actions requested in exact order
        MoreGridAction(
            label = stringResource(R.string.tool_freehand),
            icon = Icons.Outlined.Draw,
            isActive = activeTool == EditorTool.FREEHAND,
            testTag = "tool_freehand",
            onClick = {
                onDismiss()
                onSelectTool(EditorTool.FREEHAND)
            }
        ),
        MoreGridAction(
            label = stringResource(R.string.tool_dimension),
            icon = Icons.Outlined.Straighten,
            isActive = activeTool == EditorTool.DIMENSION,
            testTag = "tool_dimension",
            onClick = {
                onDismiss()
                onSelectTool(EditorTool.DIMENSION)
            }
        ),
        MoreGridAction(
            label = stringResource(R.string.tool_label),
            icon = Icons.Outlined.Title,
            isActive = activeTool == EditorTool.LABEL,
            testTag = "tool_label",
            onClick = {
                onDismiss()
                onSelectTool(EditorTool.LABEL)
            }
        ),
        MoreGridAction(
            label = stringResource(R.string.tool_furnish),
            icon = Icons.Outlined.Chair,
            isActive = isFurnitureLibraryOpen,
            testTag = "tool_furnish",
            onClick = {
                onDismiss()
                onOpenFurnitureLibrary()
            }
        ),
        MoreGridAction(
            label = stringResource(R.string.tool_calibrate),
            icon = Icons.Outlined.Architecture,
            isActive = activeTool == EditorTool.CALIBRATE,
            testTag = "tool_calibrate",
            onClick = {
                onDismiss()
                onStartCalibration()
            }
        ),
        MoreGridAction(
            label = stringResource(R.string.tool_settings),
            icon = Icons.Outlined.Settings,
            isActive = false,
            testTag = "more_settings_button",
            onClick = {
                onDismiss()
                onOpenSettings()
            }
        ),
        // Secondary actions moved out of the editor
        MoreGridAction(
            label = "Summary",
            icon = Icons.Outlined.Analytics,
            isActive = false,
            testTag = "more_summary_button",
            onClick = {
                onDismiss()
                onOpenSummary()
            }
        ),
        MoreGridAction(
            label = "History",
            icon = Icons.Outlined.History,
            isActive = false,
            testTag = "more_history_button",
            onClick = {
                onDismiss()
                onOpenHistory()
            }
        ),
        MoreGridAction(
            label = "Fit View",
            icon = Icons.Outlined.CenterFocusStrong,
            isActive = false,
            testTag = "more_recenter_button",
            onClick = {
                onDismiss()
                onRecenterView()
            }
        ),
        MoreGridAction(
            label = "Board",
            icon = Icons.Outlined.Wallpaper,
            isActive = false,
            testTag = "more_board_background_button",
            onClick = {
                onDismiss()
                onOpenBoardBackgroundPicker()
            }
        ),
        MoreGridAction(
            label = if (themeMode == ThemeMode.DARK) "Light Mode" else "Dark Mode",
            icon = if (themeMode == ThemeMode.DARK) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
            isActive = false,
            testTag = "more_theme_button",
            onClick = {
                onDismiss()
                onCycleTheme()
            }
        )
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 20.dp)
                .testTag("editor_more_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.tool_more_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    SyncStatusPill(
                        status = syncStatus,
                        onClick = {
                            onDismiss()
                            onTriggerSync()
                        }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onDismiss()
                            onOpenHints()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("more_hints_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.cd_help_hints),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_more_sheet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cd_close_inspector),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // 3-column grid (chunked into rows of 3)
            val rows = actions.chunked(3)
            rows.forEachIndexed { rowIdx, rowItems ->
                if (rowIdx == 2) {
                    Spacer(modifier = Modifier.height(2.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { item ->
                        MoreGridActionTile(
                            action = item,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreGridActionTile(
    action: MoreGridAction,
    modifier: Modifier = Modifier
) {
    val extColors = LocalPlanSketchColors.current
    val cs = MaterialTheme.colorScheme

    val containerColor = if (action.isActive) cs.primary else extColors.inputBackground
    val contentColor = if (action.isActive) cs.onPrimary else cs.onSurface
    val borderColor = if (action.isActive) cs.primary else extColors.inputBorder
    val iconPillBg = if (action.isActive) {
        cs.onPrimary.copy(alpha = 0.16f)
    } else {
        extColors.segmentedBackground
    }
    val iconTint = if (action.isActive) cs.onPrimary else cs.primary

    Surface(
        onClick = action.onClick,
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (action.isActive) 2.dp else 0.dp,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 86.dp)
            .semantics {
                this.selected = action.isActive
                this.role = Role.Button
            }
            .testTag(action.testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconPillBg)
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (action.isActive) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
