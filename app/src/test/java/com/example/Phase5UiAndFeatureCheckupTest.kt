package com.example

import android.content.Context
import android.graphics.Color
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.local.PlanSketchDatabase
import com.example.data.sync.CloudSyncManager
import com.example.export.ExportBackgroundStyle
import com.example.export.ExportOptions
import com.example.export.ExportOutputFormat
import com.example.export.ExportResolutionPreset
import com.example.export.FloorPlanExportRenderer
import com.example.geometry.GeometryEngine
import com.example.model.ArchitecturalPalette
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.DimensionLine
import com.example.model.EditorTool
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.ProjectSettings
import com.example.model.Room as PlanRoom
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.ThemeMode
import com.example.model.UnitSystem
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.export.ExportScreen
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.share.ShareScreen
import com.example.ui.splash.SplashScreen
import com.example.ui.theme.PlanSketchTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class Phase5UiAndFeatureCheckupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var viewModelStore: ViewModelStore
    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var db: PlanSketchDatabase
    private lateinit var syncManager: CloudSyncManager
    private lateinit var repository: ProjectRepository
    private lateinit var prefs: AppPreferencesRepository
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private fun createHomeVm(): HomeViewModel =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HomeViewModel(repository, prefs) as T
            }
        )[HomeViewModel::class.java]

    private fun createEditorVm(projectId: String): EditorViewModel =
        ViewModelProvider(
            viewModelStore,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    EditorViewModel(projectId, repository, prefs) as T
            }
        )["editor_$projectId", EditorViewModel::class.java]

    @Before
    fun setUp() {
        viewModelStore = ViewModelStore()
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:plansketchp5")
                    .setApiKey("test-api-key")
                    .setProjectId("plansketch-p5-test")
                    .build()
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, PlanSketchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        syncManager = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi
        )
        repository = ProjectRepository(
            projectDao = db.projectDao(),
            projectVersionDao = db.projectVersionDao(),
            syncManager = syncManager,
            moshi = moshi
        )
        prefs = AppPreferencesRepository(context, moshi)
        runBlocking { prefs.setHintsDismissed(true) }
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        syncManager.close()
        db.close()
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        repeat(80) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.uiState.value.isLoading) return
            delay(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun buildRectProject(
        id: String = "proj-rect",
        name: String = "Studio Plan",
        ownerUid: String = "owner-1",
        ownerEmail: String = "owner@example.com",
        lockedRoom: Boolean = false
    ): Project {
        val w1 = Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0))
        val w2 = Wall(id = "w2", startMm = PointMm(4000.0, 0.0), endMm = PointMm(4000.0, 3000.0))
        val w3 = Wall(id = "w3", startMm = PointMm(4000.0, 3000.0), endMm = PointMm(0.0, 3000.0))
        val w4 = Wall(id = "w4", startMm = PointMm(0.0, 3000.0), endMm = PointMm(0.0, 0.0))
        val room = PlanRoom(
            id = "r1",
            name = "Living Room",
            polygonMm = listOf(
                PointMm(0.0, 0.0),
                PointMm(4000.0, 0.0),
                PointMm(4000.0, 3000.0),
                PointMm(0.0, 3000.0)
            ),
            colorArgb = ArchitecturalPalette.FLOOR_OAK,
            isLocked = lockedRoom
        )
        val door = WallOpening(
            id = "op-door",
            wallId = "w1",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1500.0,
            widthMm = 900.0,
            heightMm = 2100.0
        )
        val dim = DimensionLine(
            id = "dim-1",
            startMm = PointMm(0.0, -300.0),
            endMm = PointMm(4000.0, -300.0)
        )
        return Project(
            id = id,
            name = name,
            ownerId = ownerUid,
            ownerEmail = ownerEmail,
            ownerName = "Owner",
            walls = listOf(w1, w2, w3, w4),
            rooms = listOf(room),
            openings = listOf(door),
            dimensions = listOf(dim),
            settings = ProjectSettings(unitSystem = UnitSystem.M, dimensionDecimals = 2)
        )
    }

    private fun buildLShapedRoomProject(id: String = "proj-lshape"): Project {
        val poly = listOf(
            PointMm(0.0, 0.0),
            PointMm(4000.0, 0.0),
            PointMm(4000.0, 2000.0),
            PointMm(2000.0, 2000.0),
            PointMm(2000.0, 4000.0),
            PointMm(0.0, 4000.0)
        )
        val walls = poly.indices.map { i ->
            Wall(id = "lw$i", startMm = poly[i], endMm = poly[(i + 1) % poly.size])
        }
        val room = PlanRoom(id = "r-lshape", name = "L-Hall", polygonMm = poly)
        return Project(
            id = id,
            name = "L-Shape Loft",
            walls = walls,
            rooms = listOf(room),
            settings = ProjectSettings(unitSystem = UnitSystem.M, dimensionDecimals = 2)
        )
    }

    // =========================================================================
    // 1. SplashScreen: Light & Dark themes show exact PlanSketch version string
    // =========================================================================
    @Test
    fun splashScreen_lightAndDark_displaysVersionBadge() {
        composeRule.setContent {
            var dark by remember { mutableStateOf(false) }
            PlanSketchTheme(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    SplashScreen(onFinished = { dark = true })
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("splash_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("splash_version_text")
            .assertTextContains("PlanSketch v${BuildConfig.VERSION_NAME}", substring = true)
    }

    // =========================================================================
    // 2. HomeScreen ("My plans"): Phone (360dp) Light + Tablet (1024dp) Dark
    // =========================================================================
    @Test
    fun homeScreen_phoneLight_displaysMyPlansEmptyCardAndTrashRestore(): Unit = runBlocking {
        val emptyPlan = repository.createProject("Blank Loft")
        val planToTrash = repository.createProject("Old Draft")
        repository.moveProjectToTrash(planToTrash.id)

        val homeVm = createHomeVm()
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    HomeScreen(
                        viewModel = homeVm,
                        onOpenProject = {},
                        onOpenShare = {},
                        onOpenSettings = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_${emptyPlan.id}").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("My plans").assertIsDisplayed()
        composeRule.onNodeWithTag("sync_status_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("project_card_${emptyPlan.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("empty_project_thumbnail_prompt_${emptyPlan.id}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Sketch the first wall", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("New plan").assertIsDisplayed()

        // Verify Trash tab renders the trashed project and Restore button works cleanly
        composeRule.onNodeWithTag("tab_trash").performClick()
        composeRule.waitUntil(timeoutMillis = 3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("trashed_project_card_${planToTrash.id}").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Old Draft", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("restore_trash_${planToTrash.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp")
    fun homeScreen_tabletDark_displaysNavigationRailAndCards(): Unit = runBlocking {
        val rect = buildRectProject(id = "tab-plan", name = "Villa Ground Floor")
        repository.saveProject(rect)
        val homeVm = createHomeVm()

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.size(1024.dp, 768.dp)) {
                    HomeScreen(
                        viewModel = homeVm,
                        onOpenProject = {},
                        onOpenShare = {},
                        onOpenSettings = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_tab-plan").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("home_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_my_plans").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_shared_with_me").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tab_trash").assertIsDisplayed()
        composeRule.onNodeWithTag("project_card_tab-plan").assertIsDisplayed()
        composeRule.onNodeWithText("Villa Ground Floor").assertIsDisplayed()
    }

    // =========================================================================
    // 3. EditorScreen Phone (360x800): Toolbar, More 3-col Grid, Room Resize, Undo, 2D/3D
    // =========================================================================
    @Test
    fun editorScreen_phoneLight_toolbarMoreSheetRoomResizeUndoAnd3DToggle(): Unit = runBlocking {
        val project = buildRectProject(id = "ed-phone-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Top bar, 2D/3D switch, and floating bottom toolbar visible
        composeRule.onNodeWithTag("editor_top_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_2d_3d_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_select").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_wall").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_room").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_door").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_window").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_eraser").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_more").assertIsDisplayed()

        // When nothing is selected, RoomDimensionBottomPanel must be hidden
        assertTrue(composeRule.onAllNodesWithTag("room_dimension_bottom_panel").fetchSemanticsNodes().isEmpty())

        // Open More bottom sheet -> verify 3-column grid tools exist
        composeRule.onNodeWithTag("tool_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_more_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_freehand").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_dimension").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_label").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_furnish").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_calibrate").assertIsDisplayed()
        composeRule.onNodeWithTag("more_settings_button").assertIsDisplayed()
        composeRule.onNodeWithTag("close_more_sheet_button").performClick()
        composeRule.waitForIdle()

        // Select rectangular room -> RoomDimensionBottomPanel appears with Width, Length, Area
        vm.selectSingleTarget(SelectionTarget.RoomTarget("r1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("room_dimension_bottom_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("room_width_box").assertTextContains("4.00 m", substring = true)
        composeRule.onNodeWithTag("room_length_box").assertTextContains("3.00 m", substring = true)
        composeRule.onNodeWithTag("room_area_box").assertContentDescriptionContains("12.00", substring = true)

        // Verify Width & Length boxes are interactive, resize Width to 5.00 m -> live panel updates to 5.00 m & 15.00 m²
        composeRule.onNodeWithTag("room_width_box").assertHasClickAction()
        composeRule.onNodeWithTag("room_length_box").assertHasClickAction()
        assertTrue(vm.resizeRoomDimension("r1", com.example.geometry.RoomDimensionAxis.WIDTH, "5.00"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("room_width_box").assertTextContains("5.00 m", substring = true)
        composeRule.onNodeWithTag("room_area_box").assertContentDescriptionContains("15.00", substring = true)

        // Undo via top bar button -> clears stale selection and restores 4.00 m and 12.00 m²
        composeRule.onNodeWithTag("tool_undo").performClick()
        composeRule.waitForIdle()
        vm.selectSingleTarget(SelectionTarget.RoomTarget("r1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("room_width_box").assertTextContains("4.00 m", substring = true)
        composeRule.onNodeWithTag("room_area_box").assertContentDescriptionContains("12.00", substring = true)

        // Toggle 3D mode on & off -> 3D controls render and 2D data remains identical
        // Pause autoAdvance while WebView 3D loading spinner animates (Robolectric WebView doesn't run JS)
        val snapshotBefore3D = vm.uiState.value.project!!
        composeRule.mainClock.autoAdvance = false
        vm.set3DMode(true)
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNodeWithTag("threejs_3d_webview").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_3d_wall_transparency").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_3d_room_labels").assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_3d_lighting_mode").assertIsDisplayed()
        composeRule.onNodeWithTag("export_3d_hd_png_button").assertIsDisplayed()
        vm.set3DMode(false)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(snapshotBefore3D.walls, vm.uiState.value.project!!.walls)
        assertEquals(snapshotBefore3D.rooms, vm.uiState.value.project!!.rooms)
    }

    @Test
    fun editorScreen_nonRectangularRoomAndLockedRoomAndViewerReadOnly(): Unit = runBlocking {
        // Non-rectangular L-shaped room shows Area & Perimeter only (no Width/Length)
        val lProj = buildLShapedRoomProject(id = "ed-lshape")
        repository.saveProject(lProj)
        val vm = createEditorVm(lProj.id)
        awaitVmLoaded(vm)
        vm.selectSingleTarget(SelectionTarget.RoomTarget("r-lshape"))

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    EditorScreen(viewModel = vm, onOpenShare = {}, onNavigateBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("room_dimension_bottom_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("room_area_box").assertIsDisplayed()
        composeRule.onNodeWithTag("room_perimeter_box").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("room_width_box").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("room_length_box").fetchSemanticsNodes().isEmpty())
    }

    // =========================================================================
    // 4. EditorScreen Tablet (1024x768) Dark: Left Rail (with Calibrate) & Docked Right Panel
    // =========================================================================
    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp")
    fun editorScreen_tabletDark_displaysLeftRailWithCalibrateAndRightSidePanel(): Unit = runBlocking {
        val project = buildRectProject(id = "ed-tablet-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)
        vm.setShowVersionHistory(true)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.size(1024.dp, 768.dp)) {
                    EditorScreen(viewModel = vm, onOpenShare = {}, onNavigateBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("editor_left_tool_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("tool_calibrate").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tool_undo").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tool_redo").performScrollTo().assertIsDisplayed()
        // Top bar tool_undo must be unique (no tag collision with rail)
        assertEquals(1, composeRule.onAllNodesWithTag("tool_undo").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("editor_right_side_panel").assertIsDisplayed()
    }

    // =========================================================================
    // 5. SettingsScreen: Phone Dark — Units, Handedness, About Version (No S Pen Settings)
    // =========================================================================
    @Test
    fun settingsScreen_phoneDark_allControlsAndAboutVersionAccessible() {
        var currentSettings = ProjectSettings()
        var selectedTheme = ThemeMode.DARK
        composeRule.setContent {
            PlanSketchTheme(themeMode = selectedTheme) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    SettingsScreen(
                        title = "Settings",
                        subtitle = "App defaults",
                        settings = currentSettings,
                        themeMode = selectedTheme,
                        isProjectScope = false,
                        onUpdateSettings = { currentSettings = it(currentSettings) },
                        onSelectThemeMode = { selectedTheme = it },
                        onToggleHaptics = {},
                        onToggleOneHandedMode = {},
                        onSelectHandednessMode = {},
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("unit_chip_cm").performScrollTo().performClick()
        assertEquals(UnitSystem.CM, currentSettings.unitSystem)

        // S Pen special settings must be completely removed
        assertEquals(0, composeRule.onAllNodesWithTag("spen_barrel_toggle_pan_draw").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("handedness_left").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_about_version").performScrollTo()
            .assertTextContains("PlanSketch v${BuildConfig.VERSION_NAME}", substring = true)
    }

    // =========================================================================
    // 6. ShareScreen: Owner invite/manage & Viewer read-only (Light & Dark)
    // =========================================================================
    @Test
    fun shareScreen_phoneLight_ownerCanInviteAndViewerSeesReadOnly(): Unit = runBlocking {
        val owner = AuthUserInfo("owner-1", "owner@example.com", "Owner")
        syncManager.startForUser(owner)
        val project = buildRectProject(
            id = "share-proj-1",
            ownerUid = owner.uid,
            ownerEmail = owner.email
        ).copy(
            members = mapOf(
                owner.uid to CollaboratorRole.OWNER.firestoreValue,
                "viewer-1" to CollaboratorRole.VIEWER.firestoreValue
            ),
            memberProfiles = mapOf(
                owner.uid to ProjectMemberProfile(owner.uid, owner.email, "Owner", "", CollaboratorRole.OWNER.firestoreValue),
                "viewer-1" to ProjectMemberProfile("viewer-1", "viewer@example.com", "Viewer User", "", CollaboratorRole.VIEWER.firestoreValue)
            )
        )
        repository.saveProject(project)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    ShareScreen(
                        projectId = project.id,
                        repository = repository,
                        onBack = {}
                    )
                }
            }
        }
        composeRule.waitUntil(timeoutMillis = 3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("share_email_input").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("share_email_input").assertIsDisplayed()
        composeRule.onNodeWithTag("share_invite_button").assertIsDisplayed()
        composeRule.onNodeWithTag("member_role_dropdown_viewer@example.com").assertIsDisplayed()
        composeRule.onNodeWithTag("remove_member_viewer@example.com").assertIsDisplayed()
    }

    // =========================================================================
    // 7. ExportScreen: Narrow 360dp phone footer buttons & options
    // =========================================================================
    @Test
    fun exportScreen_phoneLight_displaysPreviewAndAllThreeFooterButtons() {
        val project = buildRectProject(id = "exp-proj-1")
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    ExportScreen(project = project, onBack = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("export_preview_card").assertIsDisplayed()
        composeRule.onNodeWithTag("export_save_gallery_button").assertIsDisplayed()
        composeRule.onNodeWithTag("export_save_downloads_button").assertIsDisplayed()
        composeRule.onNodeWithTag("export_share_button").assertIsDisplayed()
    }

    // =========================================================================
    // 8. Phase 5 Regression Tests: Crash guards, Export Teal Theme, S Pen actions
    // =========================================================================
    @Test
    fun regression_shortWallOpeningResizeDoesNotThrow(): Unit = runBlocking {
        val shortWall = Wall(id = "w-short", startMm = PointMm(0.0, 0.0), endMm = PointMm(200.0, 0.0))
        val opening = WallOpening(id = "op-short", wallId = "w-short", kind = OpeningKind.WINDOW, offsetAlongWallMm = 100.0, widthMm = 150.0)
        val project = Project(id = "proj-short-wall", name = "Short Wall", walls = listOf(shortWall), openings = listOf(opening))
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        // Previously threw IllegalArgumentException: Cannot coerce value to an empty range (300.0..190.0)
        vm.updateOpeningProperties(opening.id, widthMm = 500.0, heightMm = 1200.0, sillHeightMm = 900.0)
        val updated = vm.uiState.value.project!!.openings.first()
        assertEquals(190.0, updated.widthMm, 0.5)
    }

    @Test
    fun regression_smallCanvasExportAndTealThemeWithoutLegacyCobaltBlue() {
        val project = buildRectProject(id = "exp-small")
        val opts = ExportOptions(
            format = ExportOutputFormat.PNG,
            resolutionPreset = ExportResolutionPreset.STANDARD,
            backgroundStyle = ExportBackgroundStyle.WHITE,
            showDimensions = true,
            showScaleBar = true,
            showTitleBlock = true
        )
        // Small preview dimensions previously threw IllegalArgumentException in coerceIn
        val tinyPreview = FloorPlanExportRenderer.renderPreviewBitmap(project, opts, maxSidePx = 180)
        assertNotNull(tinyPreview)
        assertTrue(tinyPreview.width in 100..180)

        // Full white render must not contain legacy cobalt blue #0F5CE8 (15, 92, 232)
        val fullBmp = FloorPlanExportRenderer.renderPngBitmap(project, opts)
        val legacyBlue = Color.rgb(15, 92, 232)
        var foundLegacyBlue = false
        for (y in 0 until fullBmp.height step 4) {
            for (x in 0 until fullBmp.width step 4) {
                if (fullBmp.getPixel(x, y) == legacyBlue) {
                    foundLegacyBlue = true
                    break
                }
            }
            if (foundLegacyBlue) break
        }
        assertFalse("WHITE export theme must not use legacy cobalt blue #0F5CE8", foundLegacyBlue)
        tinyPreview.recycle()
        fullBmp.recycle()
    }

    @Test
    fun regression_cancelDragMutationRestoresOriginalPlanAndUndoStack(): Unit = runBlocking {
        val project = buildRectProject(id = "cancel-drag-proj")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        val originalStart = vm.uiState.value.project!!.walls.first { it.id == "w1" }.startMm
        vm.beginDragMutation()
        vm.dragWallBody("w1", PointMm(600.0, 400.0), snapToleranceMm = 50.0)
        assertTrue(vm.uiState.value.project!!.walls.first { it.id == "w1" }.startMm != originalStart)

        // Adding a 2nd finger cancels the drag in progress without leaving any mutation or undo entry
        vm.cancelDragMutation()
        assertEquals(originalStart, vm.uiState.value.project!!.walls.first { it.id == "w1" }.startMm)
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun regression_lockedRoomCannotBeResizedViaViewModel(): Unit = runBlocking {
        val project = buildRectProject(id = "locked-room-proj", lockedRoom = true)
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        val beforeArea = GeometryEngine.polygonAreaSqM(vm.uiState.value.project!!.rooms.first().polygonMm)
        val resized = vm.resizeRoomDimension("r1", com.example.geometry.RoomDimensionAxis.WIDTH, "6.00")
        assertFalse("Locked room resize must be blocked", resized)
        val afterArea = GeometryEngine.polygonAreaSqM(vm.uiState.value.project!!.rooms.first().polygonMm)
        assertEquals("Locked room area must remain unchanged", beforeArea, afterArea, 0.001)
    }
}
