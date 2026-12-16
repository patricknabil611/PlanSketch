package com.example.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.geometry.GeometryEngine
import com.example.model.ArchitecturalPalette
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.model.TrashedProject
import com.example.model.ViewportCamera
import com.example.ui.common.CollaboratorAvatarStack
import com.example.ui.common.MemberAvatarCircle
import com.example.ui.common.PlanHaptic
import com.example.ui.common.PlanSketchSegmentedRow
import com.example.ui.common.SyncStatusPill
import com.example.ui.common.TealBlueprintBanner
import com.example.ui.common.rememberPlanHaptics
import com.example.ui.export.ExportScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalDraftingCanvasColors
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenProject: (String) -> Unit,
    onOpenShare: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    val myProjects by viewModel.myProjects.collectAsStateWithLifecycle()
    val sharedProjects by viewModel.sharedProjects.collectAsStateWithLifecycle()
    val trashedProjects by viewModel.trashedProjects.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val lastSyncError by viewModel.lastSyncError.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()

    val haptics = rememberPlanHaptics(enabled = hapticsEnabled)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = My plans, 1 = Shared with me, 2 = Trash
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var permanentDeleteTarget by remember { mutableStateOf<TrashedProject?>(null) }
    var showEmptyTrashConfirm by remember { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<Project?>(null) }

    exportTarget?.let { target ->
        ExportScreen(
            project = target,
            onBack = { exportTarget = null }
        )
        return
    }

    // Pressing Back from Trash returns to My plans
    BackHandler(enabled = selectedTab == 2) {
        selectedTab = 0
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 720.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            },
            topBar = {
                Column {
                    HomeTopHeader(
                        isTrashActive = selectedTab == 2,
                        trashedCount = trashedProjects.size,
                        syncStatus = syncStatus,
                        activeUser = activeUser,
                        themeMode = themeMode,
                        onTriggerSync = viewModel::triggerSync,
                        onToggleTrash = {
                            haptics(PlanHaptic.TICK)
                            selectedTab = if (selectedTab == 2) 0 else 2
                        },
                        onCycleTheme = {
                            haptics(PlanHaptic.TICK)
                            viewModel.cycleThemeMode()
                        },
                        onOpenSettings = onOpenSettings,
                        onSignOut = onSignOut
                    )

                    if (!useNavRail && selectedTab != 2) {
                        PlanSketchSegmentedRow(
                            items = listOf(
                                Triple(
                                    "${stringResource(R.string.home_tab_my_plans)} (${myProjects.size})",
                                    selectedTab == 0,
                                    "tab_my_plans"
                                ),
                                Triple(
                                    "${stringResource(R.string.home_tab_shared)} (${sharedProjects.size})",
                                    selectedTab == 1,
                                    "tab_shared_with_me"
                                )
                            ),
                            onSelect = { idx ->
                                haptics(PlanHaptic.TICK)
                                selectedTab = idx
                            },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    } else if (useNavRail) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    lastSyncError?.takeIf { it.isNotBlank() }?.let { errMsg ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .testTag("home_sync_error_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Sync paused: $errMsg",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        haptics(PlanHaptic.TICK)
                                        viewModel.triggerSync()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("home_sync_retry_button")
                                ) {
                                    Text(
                                        text = "Retry",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (selectedTab == 0) {
                    HomeBottomNewPlanBar(
                        onClick = {
                            haptics(PlanHaptic.TICK)
                            showCreateDialog = true
                        }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .navigationBarsPadding()
                            .testTag("home_navigation_rail")
                    ) {
                        Spacer(modifier = Modifier.height(12.dp))
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = {
                                haptics(PlanHaptic.TICK)
                                selectedTab = 0
                            },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (myProjects.isNotEmpty()) {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ) { Text(myProjects.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.FolderOpen, contentDescription = stringResource(R.string.home_tab_my_plans))
                                }
                            },
                            label = { Text(stringResource(R.string.home_tab_my_plans), maxLines = 1) },
                            modifier = Modifier.testTag("tab_my_plans")
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = {
                                haptics(PlanHaptic.TICK)
                                selectedTab = 1
                            },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (sharedProjects.isNotEmpty()) {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ) { Text(sharedProjects.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.PeopleOutline, contentDescription = stringResource(R.string.home_tab_shared))
                                }
                            },
                            label = { Text("Shared", maxLines = 1) },
                            modifier = Modifier.testTag("tab_shared_with_me")
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = {
                                haptics(PlanHaptic.TICK)
                                selectedTab = 2
                            },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (trashedProjects.isNotEmpty()) {
                                            Badge(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ) { Text(trashedProjects.size.toString()) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.home_tab_trash))
                                }
                            },
                            label = { Text(stringResource(R.string.home_tab_trash), maxLines = 1) },
                            modifier = Modifier.testTag("rail_tab_trash")
                        )
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "home_tab_content",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) { tab ->
                    when (tab) {
                        0, 1 -> {
                            val displayedProjects = if (tab == 0) myProjects else sharedProjects
                            if (displayedProjects.isEmpty()) {
                                if (tab == 0) {
                                    EmptyProjectsState(
                                        onCreateClick = {
                                            haptics(PlanHaptic.TICK)
                                            showCreateDialog = true
                                        }
                                    )
                                } else {
                                    EmptySharedProjectsState(
                                        userEmail = activeUser?.email.orEmpty()
                                    )
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 310.dp),
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 20.dp,
                                        end = 20.dp,
                                        top = 12.dp,
                                        bottom = 24.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    items(displayedProjects, key = { it.id }) { project ->
                                        val role = activeUser?.let { u -> project.roleFor(u.uid, u.emailLower) }
                                            ?: CollaboratorRole.OWNER
                                        ProjectCard(
                                            project = project,
                                            userRole = role,
                                            onClick = { onOpenProject(project.id) },
                                            onShare = { onOpenShare(project.id) },
                                            onExport = { exportTarget = project },
                                            onRename = { renameTarget = project },
                                            onDuplicate = {
                                                haptics(PlanHaptic.CONFIRM)
                                                viewModel.duplicateProject(project.id)
                                            },
                                            onMoveToTrash = {
                                                haptics(PlanHaptic.WARNING)
                                                viewModel.moveToTrash(project.id)
                                                coroutineScope.launch {
                                                    val res = snackbarHostState.showSnackbar(
                                                        message = context.getString(R.string.home_trash_moved_snackbar, project.name),
                                                        actionLabel = context.getString(R.string.action_undo),
                                                        duration = SnackbarDuration.Short
                                                    )
                                                    if (res == SnackbarResult.ActionPerformed) {
                                                        haptics(PlanHaptic.CONFIRM)
                                                        viewModel.restoreFromTrash(project.id)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            TrashProjectsSection(
                                trashedProjects = trashedProjects,
                                onRestore = { item ->
                                    haptics(PlanHaptic.CONFIRM)
                                    viewModel.restoreFromTrash(item.project.id)
                                },
                                onDeleteForever = { item -> permanentDeleteTarget = item },
                                onEmptyTrash = { showEmptyTrashConfirm = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        ProjectNameDialog(
            title = stringResource(R.string.dialog_new_project_title),
            initialName = "Apartment ${myProjects.size + 1}",
            confirmLabel = stringResource(R.string.action_create),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                haptics(PlanHaptic.CONFIRM)
                viewModel.createProject(name, onOpenProject)
            }
        )
    }

    renameTarget?.let { target ->
        ProjectNameDialog(
            title = stringResource(R.string.dialog_rename_project_title),
            initialName = target.name,
            confirmLabel = stringResource(R.string.action_save),
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                haptics(PlanHaptic.CONFIRM)
                viewModel.renameProject(target.id, newName)
                renameTarget = null
            }
        )
    }

    permanentDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { permanentDeleteTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.home_trash_delete_confirm_title)) },
            text = {
                Text(
                    text = stringResource(R.string.home_trash_delete_confirm_body, target.project.name),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(PlanHaptic.WARNING)
                        viewModel.permanentlyDelete(target.project.id)
                        permanentDeleteTarget = null
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_permanent_delete_button")
                ) {
                    Text(stringResource(R.string.home_trash_delete_forever))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { permanentDeleteTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showEmptyTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyTrashConfirm = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.home_trash_empty_confirm_title)) },
            text = {
                Text(
                    text = stringResource(R.string.home_trash_empty_confirm_body, trashedProjects.size),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        haptics(PlanHaptic.WARNING)
                        viewModel.emptyTrash()
                        showEmptyTrashConfirm = false
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_empty_trash_button")
                ) {
                    Text(stringResource(R.string.home_trash_empty_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEmptyTrashConfirm = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/**
 * Full-width "New plan" primary CTA docked at the bottom of My plans.
 */
@Composable
private fun HomeBottomNewPlanBar(
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 4.dp,
                    pressedElevation = 1.dp
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("fab_new_project")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_new_project),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun TrashProjectsSection(
    trashedProjects: List<TrashedProject>,
    onRestore: (TrashedProject) -> Unit,
    onDeleteForever: (TrashedProject) -> Unit,
    onEmptyTrash: () -> Unit
) {
    if (trashedProjects.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(24.dp)
                .testTag("empty_trash_state")
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.home_trash_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.home_trash_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Plans in Trash are automatically removed after 30 days.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                TextButton(
                    onClick = onEmptyTrash,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("empty_trash_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_trash_empty_action),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 310.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 4.dp,
                bottom = 36.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(trashedProjects, key = { it.project.id }) { item ->
                TrashedProjectCard(
                    item = item,
                    onRestore = { onRestore(item) },
                    onDeleteForever = { onDeleteForever(item) }
                )
            }
        }
    }
}

@Composable
private fun TrashedProjectCard(
    item: TrashedProject,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val project = item.project
    val daysRemaining = item.daysRemaining
    val deletedDate = remember(item.deletedAt) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.deletedAt))
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("trashed_project_card_${project.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(142.dp)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                FloorPlanThumbnail(
                    project = project,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "$daysRemaining ${if (daysRemaining == 1) "day" else "days"} left",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Deleted $deletedDate · ${project.rooms.size} ${if (project.rooms.size == 1) "room" else "rooms"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRestore,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("restore_trash_${project.id}")
                    ) {
                        Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.home_trash_restore), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onDeleteForever,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("delete_forever_${project.id}")
                    ) {
                        Icon(
                            Icons.Outlined.DeleteForever,
                            contentDescription = stringResource(R.string.home_trash_delete_forever),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Phase 4 Home Header:
 * "My plans" title with Sync status directly under it,
 * Trash and Settings buttons cleanly aligned at the top (plus compact account avatar menu).
 */
@Composable
private fun HomeTopHeader(
    isTrashActive: Boolean,
    trashedCount: Int,
    syncStatus: SyncIndicatorState,
    activeUser: AuthUserInfo?,
    themeMode: ThemeMode,
    onTriggerSync: () -> Unit,
    onToggleTrash: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    var accountMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isTrashActive) {
                IconButton(
                    onClick = onToggleTrash,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("trash_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isTrashActive) {
                        stringResource(R.string.home_tab_trash)
                    } else {
                        stringResource(R.string.home_title_my_plans)
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("home_screen_title")
                )
                if (isTrashActive) {
                    Text(
                        text = "30-day recovery",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    SyncStatusPill(
                        status = syncStatus,
                        onClick = onTriggerSync
                    )
                }
            }

            // Trash button at top
            IconButton(
                onClick = onToggleTrash,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tab_trash")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (isTrashActive) MaterialTheme.colorScheme.primary
                            else LocalPlanSketchColors.current.segmentedBackground
                        )
                ) {
                    BadgedBox(
                        badge = {
                            if (trashedCount > 0 && !isTrashActive) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Text(trashedCount.toString())
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.home_tab_trash),
                            tint = if (isTrashActive) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onBackground
                            },
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Settings button at top
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("home_settings_gear_button")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LocalPlanSketchColors.current.segmentedBackground)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_canvas_settings),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            // Compact Google account avatar menu (theme toggle + sign out)
            activeUser?.let { user ->
                Box {
                    IconButton(
                        onClick = { accountMenuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("account_avatar_button")
                    ) {
                        MemberAvatarCircle(
                            displayName = user.displayName,
                            email = user.email,
                            size = 36.dp
                        )
                    }
                    DropdownMenu(
                        expanded = accountMenuExpanded,
                        onDismissRequest = { accountMenuExpanded = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = user.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = user.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when (themeMode) {
                                        ThemeMode.LIGHT -> "Theme: Light"
                                        ThemeMode.DARK -> "Theme: Dark"
                                        ThemeMode.SYSTEM -> "Theme: System"
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (themeMode) {
                                        ThemeMode.LIGHT -> Icons.Outlined.LightMode
                                        ThemeMode.DARK -> Icons.Outlined.DarkMode
                                        ThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                accountMenuExpanded = false
                                onCycleTheme()
                            },
                            modifier = Modifier.testTag("theme_toggle_button")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.auth_sign_out),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Logout,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                accountMenuExpanded = false
                                onSignOut()
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyProjectsState(
    onCreateClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            onClick = onCreateClick,
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .testTag("empty_create_project_button")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                TealBlueprintBanner(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Smart Wall Snap", "Instant 3D", "Offline Sync").forEach { tip ->
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = tip,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.home_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.home_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptySharedProjectsState(
    userEmail: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(24.dp)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.PeopleOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.home_shared_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.home_shared_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (userEmail.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = LocalPlanSketchColors.current.inputBackground,
                        border = BorderStroke(1.dp, LocalPlanSketchColors.current.inputBorder)
                    ) {
                        Text(
                            text = "Signed in as $userEmail",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    project: Project,
    userRole: CollaboratorRole,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveToTrash: () -> Unit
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
    val collaborators = remember(project.memberProfiles, project.pendingRoles, project.ownerEmail, project.ownerName) {
        project.collaboratorProfiles()
    }
    val isEmptyProject = remember(project.walls.size, project.rooms.size, project.freehandNotes.size) {
        project.walls.isEmpty() && project.rooms.isEmpty() && project.freehandNotes.isEmpty()
    }
    val isOwner = userRole == CollaboratorRole.OWNER
    val canEdit = userRole == CollaboratorRole.OWNER || userRole == CollaboratorRole.EDITOR
    val roomsLabel = if (project.rooms.size == 1) "1 room" else "${project.rooms.size} rooms"

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Open ${project.name}", onClick = onClick)
            .testTag("project_card_${project.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Plan thumbnail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                FloorPlanThumbnail(
                    project = project,
                    modifier = Modifier.fillMaxSize()
                )

                // Empty project shows "Sketch the first wall"
                if (isEmptyProject) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, LocalPlanSketchColors.current.inputBorder),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 12.dp)
                            .testTag("empty_project_thumbnail_prompt_${project.id}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Draw,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.empty_project_sketch_first_wall),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!isOwner) {
                    Surface(
                        color = if (userRole == CollaboratorRole.EDITOR) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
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
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Card details: name, room count, area, last edit date, collaborator avatars & menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 2.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = roomsLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formattedArea,
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Edited $formattedDate",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (collaborators.isNotEmpty()) {
                            CollaboratorAvatarStack(
                                profiles = collaborators,
                                maxVisible = 4,
                                avatarSize = 24.dp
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_project_share)) },
                            leadingIcon = { Icon(Icons.Outlined.GroupAdd, null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_project_export)) },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                menuExpanded = false
                                onExport()
                            }
                        )
                        if (canEdit) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.home_project_rename)) },
                                leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_project_duplicate)) },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                            onClick = {
                                menuExpanded = false
                                onDuplicate()
                            }
                        )
                        if (isOwner) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.home_move_to_trash),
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
                                    menuExpanded = false
                                    onMoveToTrash()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloorPlanThumbnail(
    project: Project,
    modifier: Modifier = Modifier
) {
    val canvasColors = LocalDraftingCanvasColors.current

    Canvas(
        modifier = modifier.background(canvasColors.canvasBackground)
    ) {
        val w = size.width
        val h = size.height
        val step = 28f
        var gx = step
        while (gx < w) {
            drawLine(canvasColors.gridMinor, Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += step
        }
        var gy = step
        while (gy < h) {
            drawLine(canvasColors.gridMinor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += step
        }

        if (project.walls.isEmpty() && project.rooms.isEmpty() && project.freehandNotes.isEmpty()) {
            return@Canvas
        }

        val camera = ViewportCamera.fitProject(project, w, h, paddingFraction = 0.16f)

        for (room in project.rooms) {
            if (room.polygonMm.size < 3) continue
            val path = Path()
            room.polygonMm.forEachIndexed { idx, pt ->
                val scr = camera.worldToScreen(pt, w, h)
                if (idx == 0) path.moveTo(scr.x, scr.y) else path.lineTo(scr.x, scr.y)
            }
            path.close()
            drawPath(path, Color(room.colorArgb))
        }

        for (note in project.freehandNotes) {
            if (note.pointsMm.size < 2) continue
            val path = Path()
            note.pointsMm.forEachIndexed { idx, pt ->
                val scr = camera.worldToScreen(pt.toPointMm(), w, h)
                if (idx == 0) path.moveTo(scr.x, scr.y) else path.lineTo(scr.x, scr.y)
            }
            drawPath(
                path = path,
                color = Color(note.colorArgb).copy(alpha = 0.8f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
            )
        }

        for (wall in project.walls) {
            val s = camera.worldToScreen(wall.startMm, w, h)
            val e = camera.worldToScreen(wall.endMm, w, h)
            val wallColor = if (wall.colorArgb == ArchitecturalPalette.WALL_SLATE) {
                canvasColors.defaultWallOnCanvas
            } else {
                Color(wall.colorArgb)
            }
            val strokePx = max(2.5f, camera.mmToPx(wall.thicknessMm))
            drawLine(
                color = wallColor,
                start = s,
                end = e,
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun ProjectNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.dialog_project_name_label)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = planSketchInputColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text.trim().ifEmpty { initialName }) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("project_dialog_confirm_button")
            ) {
                Text(confirmLabel)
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
