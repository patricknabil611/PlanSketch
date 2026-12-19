package com.example.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.CollaboratorRole
import com.example.model.PlansSortOrder
import com.example.model.Project
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.planSketchInputColors
import java.text.DateFormat
import java.util.Date

@Composable
fun PlansSearchAndSortBar(
    searchQuery: String,
    sortOrder: PlansSortOrder,
    onSearchQueryChange: (String) -> Unit,
    onSelectSortOrder: (PlansSortOrder) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.home_search_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("plans_search_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.home_search_clear),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = planSketchInputColors(),
            textStyle = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("plans_search_input")
        )

        Box {
            Surface(
                onClick = { sortMenuExpanded = true },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 48.dp)
                    .testTag("plans_sort_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Sort,
                        contentDescription = stringResource(R.string.home_sort_by),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = sortOrder.shortLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                SortOptionMenuItem(
                    label = stringResource(R.string.home_sort_last_edited),
                    selected = sortOrder == PlansSortOrder.LAST_EDITED,
                    testTag = "sort_option_last_edited",
                    onClick = {
                        sortMenuExpanded = false
                        onSelectSortOrder(PlansSortOrder.LAST_EDITED)
                    }
                )
                SortOptionMenuItem(
                    label = stringResource(R.string.home_sort_name),
                    selected = sortOrder == PlansSortOrder.NAME,
                    testTag = "sort_option_name",
                    onClick = {
                        sortMenuExpanded = false
                        onSelectSortOrder(PlansSortOrder.NAME)
                    }
                )
                SortOptionMenuItem(
                    label = stringResource(R.string.home_sort_date_created),
                    selected = sortOrder == PlansSortOrder.DATE_CREATED,
                    testTag = "sort_option_date_created",
                    onClick = {
                        sortMenuExpanded = false
                        onSelectSortOrder(PlansSortOrder.DATE_CREATED)
                    }
                )
            }
        }
    }
}

@Composable
private fun SortOptionMenuItem(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        },
        trailingIcon = {
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        onClick = onClick,
        modifier = Modifier.testTag(testTag)
    )
}

/**
 * Compact Grid Card: 2 cards per row on portrait phones, 3–5 on wider screens.
 * Shows: real auto-fit preview, plan name (1 line), last edited date, shared icon if shared, and ⋮ menu.
 */
@Composable
fun PlanGridCard(
    project: Project,
    userRole: CollaboratorRole,
    isShared: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRequestDelete: () -> Unit,
    showLocalOnlyBadge: Boolean = false
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val formattedDate = remember(project.updatedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(project.updatedAt))
    }
    val isOwner = userRole == CollaboratorRole.OWNER
    val canEdit = userRole == CollaboratorRole.OWNER || userRole == CollaboratorRole.EDITOR

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${project.name}", onClick = onOpen)
            .testTag("project_card_${project.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact real preview area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            ) {
                PlanThumbnailPreview(
                    project = project,
                    compact = false,
                    modifier = Modifier.fillMaxSize()
                )

                if (!isOwner) {
                    Surface(
                        color = if (userRole == CollaboratorRole.EDITOR) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            text = userRole.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (userRole == CollaboratorRole.EDITOR) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else if (showLocalOnlyBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .testTag("plan_local_only_badge_${project.id}")
                    ) {
                        Text(
                            text = stringResource(R.string.guest_badge_on_device),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // Compact footer: 1-line plan name, date + shared icon, and ⋮ menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = formattedDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isShared) {
                            Icon(
                                imageVector = Icons.Outlined.PeopleOutline,
                                contentDescription = stringResource(R.string.cd_shared_plan),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .testTag("plan_shared_icon_${project.id}")
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("project_menu_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.cd_project_options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    PlanActionsDropdownMenu(
                        projectId = project.id,
                        expanded = menuExpanded,
                        isOwner = isOwner,
                        canEdit = canEdit,
                        onDismiss = { menuExpanded = false },
                        onOpen = onOpen,
                        onRename = onRename,
                        onDuplicate = onDuplicate,
                        onShare = onShare,
                        onExport = onExport,
                        onRequestDelete = onRequestDelete
                    )
                }
            }
        }
    }
}

/**
 * Compact List Row: small square preview, name, room count, total area, last edited date, shared icon, and ⋮ menu.
 */
@Composable
fun PlanListRow(
    project: Project,
    userRole: CollaboratorRole,
    isShared: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRequestDelete: () -> Unit,
    showLocalOnlyBadge: Boolean = false
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val totalAreaSqM = remember(project.rooms) {
        project.rooms.sumOf { GeometryEngine.polygonAreaSqM(it.polygonMm) }
    }
    val formattedArea = remember(totalAreaSqM, project.settings.unitSystem, project.settings.dimensionDecimals) {
        GeometryEngine.formatArea(
            totalAreaSqM,
            project.settings.unitSystem,
            project.settings.dimensionDecimals
        )
    }
    val formattedDate = remember(project.updatedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(project.updatedAt))
    }
    val isOwner = userRole == CollaboratorRole.OWNER
    val canEdit = userRole == CollaboratorRole.OWNER || userRole == CollaboratorRole.EDITOR
    val roomsLabel = if (project.rooms.size == 1) "1 room" else "${project.rooms.size} rooms"

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${project.name}", onClick = onOpen)
            .testTag("project_row_${project.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Small square real preview
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            ) {
                PlanThumbnailPreview(
                    project = project,
                    compact = true,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Plan metadata: name, room count + total area, last edited date
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isShared) {
                        Icon(
                            imageVector = Icons.Outlined.PeopleOutline,
                            contentDescription = stringResource(R.string.cd_shared_plan),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(15.dp)
                                .testTag("plan_shared_icon_${project.id}")
                        )
                    }
                    if (!isOwner) {
                        Surface(
                            color = if (userRole == CollaboratorRole.EDITOR) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = userRole.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (userRole == CollaboratorRole.EDITOR) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    } else if (showLocalOnlyBadge) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("plan_local_only_badge_${project.id}")
                        ) {
                            Text(
                                text = stringResource(R.string.guest_badge_on_device),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = roomsLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formattedArea,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("project_menu_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_project_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                PlanActionsDropdownMenu(
                    projectId = project.id,
                    expanded = menuExpanded,
                    isOwner = isOwner,
                    canEdit = canEdit,
                    onDismiss = { menuExpanded = false },
                    onOpen = onOpen,
                    onRename = onRename,
                    onDuplicate = onDuplicate,
                    onShare = onShare,
                    onExport = onExport,
                    onRequestDelete = onRequestDelete
                )
            }
        }
    }
}

@Composable
private fun PlanActionsDropdownMenu(
    projectId: String,
    expanded: Boolean,
    isOwner: Boolean,
    canEdit: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRequestDelete: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.home_project_open)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) },
            onClick = {
                onDismiss()
                onOpen()
            },
            modifier = Modifier.testTag("menu_action_open_$projectId")
        )
        if (canEdit) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.home_project_rename)) },
                leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                onClick = {
                    onDismiss()
                    onRename()
                },
                modifier = Modifier.testTag("menu_action_rename_$projectId")
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.home_project_duplicate)) },
            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
            onClick = {
                onDismiss()
                onDuplicate()
            },
            modifier = Modifier.testTag("menu_action_duplicate_$projectId")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.home_project_share)) },
            leadingIcon = { Icon(Icons.Outlined.GroupAdd, null) },
            onClick = {
                onDismiss()
                onShare()
            },
            modifier = Modifier.testTag("menu_action_share_$projectId")
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.home_project_export)) },
            leadingIcon = { Icon(Icons.Outlined.Share, null) },
            onClick = {
                onDismiss()
                onExport()
            },
            modifier = Modifier.testTag("menu_action_export_$projectId")
        )
        if (isOwner) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.home_project_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Delete,
                        null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                onClick = {
                    onDismiss()
                    onRequestDelete()
                },
                modifier = Modifier.testTag("menu_action_delete_$projectId")
            )
        }
    }
}

@Composable
fun SearchNoResultsState(
    query: String,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("plans_search_empty_state")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = stringResource(R.string.home_search_no_results, query),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            OutlinedButton(
                onClick = onClearSearch,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("plans_search_empty_clear_button")
            ) {
                Text(stringResource(R.string.home_search_clear))
            }
        }
    }
}
