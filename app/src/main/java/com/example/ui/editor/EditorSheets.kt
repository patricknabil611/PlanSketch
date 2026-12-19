package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bathtub
import androidx.compose.material.icons.outlined.Bed
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.ChairAlt
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Countertops
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.TableRestaurant
import androidx.compose.material.icons.outlined.Wash
import androidx.compose.material.icons.outlined.Wc
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.FurnitureCategory
import com.example.model.FurnitureLibraryTab
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun FurnitureLibrarySheet(
    settings: ProjectSettings,
    selectedTab: FurnitureLibraryTab = FurnitureLibraryTab.BEDROOM,
    onSelectTab: (FurnitureLibraryTab) -> Unit = {},
    onSelectCategory: (FurnitureCategory) -> Unit,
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
                .testTag("furniture_library_sheet")
        ) {
            FurnitureLibraryContent(
                settings = settings,
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                isDockedSidePanel = false,
                onSelectCategory = onSelectCategory,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun FurnitureLibraryContent(
    settings: ProjectSettings,
    selectedTab: FurnitureLibraryTab = FurnitureLibraryTab.BEDROOM,
    onSelectTab: (FurnitureLibraryTab) -> Unit = {},
    isDockedSidePanel: Boolean,
    onSelectCategory: (FurnitureCategory) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Tap an item to place at the center of your plan",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("close_furniture_library_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_inspector)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        FurnitureCategoryTabRow(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab
        )

        Spacer(modifier = Modifier.height(12.dp))

        val gridModifier = if (isDockedSidePanel) {
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
        } else {
            Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = if (isDockedSidePanel) 136.dp else 148.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = gridModifier
        ) {
            items(selectedTab.items, key = { "${selectedTab.name}_${it.name}" }) { category ->
                FurnitureLibraryItemCard(
                    category = category,
                    settings = settings,
                    onClick = { onSelectCategory(category) }
                )
            }
        }
    }
}

@Composable
private fun FurnitureCategoryTabRow(
    selectedTab: FurnitureLibraryTab,
    onSelectTab: (FurnitureLibraryTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .testTag("furniture_category_tabs"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FurnitureLibraryTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val label = stringResource(furnitureTabLabelRes(tab))
            Surface(
                onClick = { onSelectTab(tab) },
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = if (isSelected) {
                    null
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics {
                        role = Role.Tab
                        selected = isSelected
                    }
                    .testTag("furniture_tab_${tab.name.lowercase()}")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private fun furnitureTabLabelRes(tab: FurnitureLibraryTab): Int = when (tab) {
    FurnitureLibraryTab.BEDROOM -> R.string.furniture_tab_bedroom
    FurnitureLibraryTab.LIVING -> R.string.furniture_tab_living
    FurnitureLibraryTab.KITCHEN -> R.string.furniture_tab_kitchen
    FurnitureLibraryTab.DINING -> R.string.furniture_tab_dining
    FurnitureLibraryTab.BATHROOM -> R.string.furniture_tab_bathroom
}

@Composable
private fun FurnitureLibraryItemCard(
    category: FurnitureCategory,
    settings: ProjectSettings,
    onClick: () -> Unit
) {
    val widthText = GeometryEngine.formatLength(
        category.defaultWidthMm,
        settings.unitSystem,
        settings.dimensionDecimals
    )
    val depthText = GeometryEngine.formatLength(
        category.defaultDepthMm,
        settings.unitSystem,
        settings.dimensionDecimals
    )
    val accent = Color(category.defaultColorArgb)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("furniture_item_${category.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.16f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        imageVector = furnitureCategoryIcon(category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = category.defaultName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$widthText × $depthText",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1
                    )
                }
            }
            val hText = GeometryEngine.formatLength(
                settings.defaultHeights.heightFor(category),
                settings.unitSystem,
                settings.dimensionDecimals
            )
            val elevMm = settings.defaultHeights.elevationFor(category)
            val heightMeta = if (elevMm > 0.5) {
                "H $hText · Elev ${GeometryEngine.formatLength(elevMm, settings.unitSystem, settings.dimensionDecimals)}"
            } else {
                "H $hText"
            }
            Text(
                text = heightMeta,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun furnitureCategoryIcon(category: FurnitureCategory): ImageVector = when (category) {
    FurnitureCategory.BED -> Icons.Outlined.Bed
    FurnitureCategory.SOFA -> Icons.Outlined.Chair
    FurnitureCategory.DINING_TABLE -> Icons.Outlined.TableRestaurant
    FurnitureCategory.CHAIR -> Icons.Outlined.ChairAlt
    FurnitureCategory.KITCHEN_UNIT -> Icons.Outlined.Countertops
    FurnitureCategory.WALL_CABINET -> Icons.Outlined.Kitchen
    FurnitureCategory.TOILET -> Icons.Outlined.Wc
    FurnitureCategory.SINK -> Icons.Outlined.Wash
    FurnitureCategory.BATH -> Icons.Outlined.Bathtub
    FurnitureCategory.WARDROBE -> Icons.Outlined.Checkroom
}

@Composable
fun RoomSummarySheet(
    project: Project,
    onSelectRoom: (String) -> Unit,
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
                .testTag("room_summary_sheet")
        ) {
            RoomSummaryContent(
                project = project,
                isDockedSidePanel = false,
                onSelectRoom = onSelectRoom,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
fun RoomSummaryContent(
    project: Project,
    isDockedSidePanel: Boolean,
    onSelectRoom: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val roomStats = remember(project.rooms) {
        project.rooms.map { room ->
            Triple(
                room,
                GeometryEngine.polygonAreaSqM(room.polygonMm),
                GeometryEngine.polygonPerimeterMm(room.polygonMm)
            )
        }
    }
    val totalAreaSqM = remember(roomStats) { roomStats.sumOf { it.second } }
    val totalPerimeterMm = remember(roomStats) { roomStats.sumOf { it.third } }
    val settings = project.settings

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
                    text = stringResource(R.string.summary_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("close_summary_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_inspector)
                )
            }
        }

        // Total apartment area hero card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "TOTAL APARTMENT AREA",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = GeometryEngine.formatArea(
                            totalAreaSqM,
                            settings.unitSystem,
                            settings.dimensionDecimals
                        ),
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("summary_total_area")
                    )
                    if (roomStats.isNotEmpty()) {
                        Text(
                            text = "Perimeter ${GeometryEngine.formatLength(totalPerimeterMm, settings.unitSystem, settings.dimensionDecimals)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SummaryCountBadge("${project.rooms.size} rooms")
                    SummaryCountBadge("${project.walls.size} walls · ${project.openings.size} open")
                    SummaryCountBadge("${project.furniture.size} items")
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (roomStats.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp, horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.GridView,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = "No rooms measured yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Close a wall loop and tap inside it using the Room tool to calculate room area and perimeter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                    .heightIn(max = 360.dp)
            }
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = listModifier
            ) {
                items(roomStats, key = { it.first.id }) { (room, areaSqM, perimeterMm) ->
                    val sharePct = if (totalAreaSqM > 0.001) (areaSqM / totalAreaSqM * 100.0).toInt() else 0
                    Surface(
                        onClick = { onSelectRoom(room.id) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("summary_room_row_${room.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(Color(room.colorArgb).copy(alpha = 0.82f))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = room.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Perimeter ${GeometryEngine.formatLength(perimeterMm, settings.unitSystem, settings.dimensionDecimals)} · $sharePct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = GeometryEngine.formatArea(
                                    areaSqM,
                                    settings.unitSystem,
                                    settings.dimensionDecimals
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCountBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
