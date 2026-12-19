package com.example.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.PlansViewMode
import com.example.model.Project
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.model.TrashedProject
import com.example.ui.common.MemberAvatarCircle
import com.example.ui.common.PlanHaptic
import com.example.ui.common.PlanSketchSegmentedRow
import com.example.ui.common.SyncStatusPill
import com.example.ui.common.TealBlueprintBanner
import com.example.ui.common.rememberPlanHaptics
import com.example.ui.export.ExportScreen
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalPlanSketchColors
import com.example.ui.theme.planSketchInputColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenProject: (String) -> Unit,
    onOpenShare: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit,
    onRequestSignIn: () -> Unit = {}
) {
    val myProjects by viewModel.myProjects.collectAsStateWithLifecycle()
    val sharedProjects by viewModel.sharedProjects.collectAsStateWithLifecycle()
    val filteredMyProjects by viewModel.filteredMyProjects.collectAsStateWithLifecycle()
    val filteredSharedProjects by viewModel.filteredSharedProjects.collectAsStateWithLifecycle()
    val trashedProjects by viewModel.trashedProjects.collectAsStateWithLifecycle()
    val activeUser by viewModel.activeUser.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val lastSyncError by viewModel.lastSyncError.collectAsStateWithLifecycle()
    val conflictNotice by viewModel.conflictNotice.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()

    val haptics = rememberPlanHaptics(enabled = hapticsEnabled)
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(conflictNotice) {
        val message = conflictNotice
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Long
            )
            viewModel.consumeConflictNotice()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = My plans, 1 = Shared with me, 2 = Trash
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Project?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<Project?>(null) }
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
                        viewMode = viewMode,
                        onToggleViewMode = {
                            haptics(PlanHaptic.TICK)
                            viewModel.toggleViewMode()
                        },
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
                        onSignOut = onSignOut,
                        onRequestSignIn = onRequestSignIn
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
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    } else if (useNavRail) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    if (selectedTab != 2) {
                        val hasAnyInActiveTab = if (selectedTab == 0) myProjects.isNotEmpty() else sharedProjects.isNotEmpty()
                        if (hasAnyInActiveTab || searchQuery.isNotBlank()) {
                            PlansSearchAndSortBar(
                                searchQuery = searchQuery,
                                sortOrder = sortOrder,
                                onSearchQueryChange = viewModel::setSearchQuery,
                                onSelectSortOrder = { order ->
                                    haptics(PlanHaptic.TICK)
                                    viewModel.setSortOrder(order)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (activeUser == null && selectedTab != 2) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("home_guest_mode_banner")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.guest_banner_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        haptics(PlanHaptic.TICK)
                                        onRequestSignIn()
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("guest_banner_sign_in_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.guest_sign_in_cta),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    lastSyncError?.takeIf { it.isNotBlank() }?.let { errMsg ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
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
                            val rawProjects = if (tab == 0) myProjects else sharedProjects
                            val displayedProjects = if (tab == 0) filteredMyProjects else filteredSharedProjects

                            if (rawProjects.isEmpty()) {
                                if (tab == 0) {
                                    EmptyProjectsState(
                                        onCreateClick = {
                                            haptics(PlanHaptic.TICK)
                                            showCreateDialog = true
                                        }
                                    )
                                } else {
                                    EmptySharedProjectsState(
                                        userEmail = activeUser?.email.orEmpty(),
                                        isGuest = activeUser == null,
                                        onRequestSignIn = onRequestSignIn
                                    )
                                }
                            } else if (displayedProjects.isEmpty()) {
                                SearchNoResultsState(
                                    query = searchQuery.trim(),
                                    onClearSearch = { viewModel.setSearchQuery("") }
                                )
                            } else {
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val gridColumns = when {
                                        maxWidth < 600.dp -> 2
                                        maxWidth < 840.dp -> 3
                                        maxWidth < 1200.dp -> 4
                                        else -> 5
                                    }
                                    if (viewMode == PlansViewMode.GRID) {
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(gridColumns),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("plans_grid_view"),
                                            contentPadding = PaddingValues(
                                                start = 12.dp,
                                                end = 12.dp,
                                                top = 6.dp,
                                                bottom = 16.dp
                                            ),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(displayedProjects, key = { it.id }) { project ->
                                                val role = if (project.isLocalOnly) {
                                                    CollaboratorRole.OWNER
                                                } else {
                                                    activeUser?.let { u -> project.roleFor(u.uid, u.emailLower) }
                                                        ?: CollaboratorRole.OWNER
                                                }
                                                val isShared = project.isSharedPlan(activeUser?.uid)
                                                PlanGridCard(
                                                    project = project,
                                                    userRole = role,
                                                    isShared = isShared,
                                                    showLocalOnlyBadge = project.isLocalOnly && activeUser != null,
                                                    onOpen = { onOpenProject(project.id) },
                                                    onRename = { renameTarget = project },
                                                    onDuplicate = {
                                                        haptics(PlanHaptic.CONFIRM)
                                                        viewModel.duplicateProject(project.id)
                                                    },
                                                    onShare = { onOpenShare(project.id) },
                                                    onExport = { exportTarget = project },
                                                    onRequestDelete = { deleteConfirmTarget = project }
                                                )
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("plans_list_view"),
                                            contentPadding = PaddingValues(
                                                start = 12.dp,
                                                end = 12.dp,
                                                top = 6.dp,
                                                bottom = 16.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(displayedProjects, key = { it.id }) { project ->
                                                val role = if (project.isLocalOnly) {
                                                    CollaboratorRole.OWNER
                                                } else {
                                                    activeUser?.let { u -> project.roleFor(u.uid, u.emailLower) }
                                                        ?: CollaboratorRole.OWNER
                                                }
                                                val isShared = project.isSharedPlan(activeUser?.uid)
                                                PlanListRow(
                                                    project = project,
                                                    userRole = role,
                                                    isShared = isShared,
                                                    showLocalOnlyBadge = project.isLocalOnly && activeUser != null,
                                                    onOpen = { onOpenProject(project.id) },
                                                    onRename = { renameTarget = project },
                                                    onDuplicate = {
                                                        haptics(PlanHaptic.CONFIRM)
                                                        viewModel.duplicateProject(project.id)
                                                    },
                                                    onShare = { onOpenShare(project.id) },
                                                    onExport = { exportTarget = project },
                                                    onRequestDelete = { deleteConfirmTarget = project }
                                                )
                                            }
                                        }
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

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.home_delete_confirm_title)) },
            text = {
                Text(
                    text = if (activeUser != null && !target.isLocalOnly) {
                        stringResource(R.string.home_delete_confirm_body_synced, target.name)
                    } else {
                        stringResource(R.string.home_delete_confirm_body, target.name)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteConfirmTarget = null
                        haptics(PlanHaptic.WARNING)
                        viewModel.moveToTrash(target.id)
                        coroutineScope.launch {
                            val res = snackbarHostState.showSnackbar(
                                message = context.getString(R.string.home_trash_moved_snackbar, target.name),
                                actionLabel = context.getString(R.string.action_undo),
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                haptics(PlanHaptic.CONFIRM)
                                viewModel.restoreFromTrash(target.id)
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_delete_plan_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteConfirmTarget = null },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            modifier = Modifier.testTag("delete_plan_confirm_dialog")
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
                        PlanThumbnailCache.invalidateProject(context, target.project.id)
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
                        trashedProjects.forEach { PlanThumbnailCache.invalidateProject(context, it.project.id) }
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
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Button(
                onClick = onClick,
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                elevation = ButtonDefaults.buttonElevation(
                    defaultElevation = 3.dp,
                    pressedElevation = 1.dp
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("fab_new_project")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(21.dp)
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
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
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
            columns = GridCells.Adaptive(minSize = 280.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 32.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
        shape = RoundedCornerShape(18.dp),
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
                    .height(118.dp)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            ) {
                PlanThumbnailPreview(
                    project = project,
                    compact = false,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = "$daysRemaining ${if (daysRemaining == 1) "day" else "days"} left",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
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
                        .padding(top = 4.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRestore,
                        shape = RoundedCornerShape(14.dp),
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
                        shape = RoundedCornerShape(14.dp),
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
 * Top bar: "My plans" title + Sync status pill, plus Grid/List toggle, Trash, Settings, and Account menu.
 */
@Composable
private fun HomeTopHeader(
    isTrashActive: Boolean,
    trashedCount: Int,
    syncStatus: SyncIndicatorState,
    activeUser: AuthUserInfo?,
    themeMode: ThemeMode,
    viewMode: PlansViewMode,
    onToggleViewMode: () -> Unit,
    onTriggerSync: () -> Unit,
    onToggleTrash: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit,
    onRequestSignIn: () -> Unit = {}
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
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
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
                Spacer(modifier = Modifier.width(2.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (isTrashActive) {
                        stringResource(R.string.home_tab_trash)
                    } else {
                        stringResource(R.string.home_title_my_plans)
                    },
                    style = MaterialTheme.typography.headlineSmall,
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
                        status = if (activeUser == null) SyncIndicatorState.SAVED_ON_DEVICE else syncStatus,
                        onClick = if (activeUser != null) onTriggerSync else null
                    )
                }
            }

            // Grid / List toggle button in top bar
            if (!isTrashActive) {
                IconButton(
                    onClick = onToggleViewMode,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_view_mode_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(LocalPlanSketchColors.current.segmentedBackground)
                    ) {
                        Icon(
                            imageVector = if (viewMode == PlansViewMode.GRID) {
                                Icons.AutoMirrored.Outlined.ViewList
                            } else {
                                Icons.Outlined.GridView
                            },
                            contentDescription = if (viewMode == PlansViewMode.GRID) {
                                stringResource(R.string.cd_switch_to_list_view)
                            } else {
                                stringResource(R.string.cd_switch_to_grid_view)
                            },
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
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
                            modifier = Modifier.size(20.dp)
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
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(LocalPlanSketchColors.current.segmentedBackground)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_canvas_settings),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Compact Google account avatar menu or Guest sign-in menu
            if (activeUser != null) {
                Box {
                    IconButton(
                        onClick = { accountMenuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("account_avatar_button")
                    ) {
                        MemberAvatarCircle(
                            displayName = activeUser.displayName,
                            email = activeUser.email,
                            size = 34.dp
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
                                text = activeUser.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = activeUser.email,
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
                            },
                            modifier = Modifier.testTag("account_menu_sign_out_button")
                        )
                    }
                }
            } else {
                Box {
                    IconButton(
                        onClick = { accountMenuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("guest_account_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PersonOutline,
                                contentDescription = stringResource(R.string.cd_account_menu),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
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
                                text = "Guest mode",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.sync_saved_on_device),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    text = stringResource(R.string.auth_google_button),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Login,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                accountMenuExpanded = false
                                onRequestSignIn()
                            },
                            modifier = Modifier.testTag("guest_menu_sign_in_button")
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
    userEmail: String,
    isGuest: Boolean = false,
    onRequestSignIn: () -> Unit = {}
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
                    text = if (isGuest) {
                        stringResource(R.string.share_requires_signin_title)
                    } else {
                        stringResource(R.string.home_shared_empty_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (isGuest) {
                        stringResource(R.string.share_requires_signin_body)
                    } else {
                        stringResource(R.string.home_shared_empty_body)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (isGuest) {
                    Button(
                        onClick = onRequestSignIn,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shared_tab_sign_in_button")
                    ) {
                        Text(stringResource(R.string.auth_google_button))
                    }
                } else if (userEmail.isNotBlank()) {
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
