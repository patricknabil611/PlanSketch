package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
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
import com.example.model.EditorTool
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.SelectionTarget
import com.example.model.ThemeMode
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.AngleLabelLineCountKey
import com.example.ui.editor.DOUBLE_TAP_TIMEOUT_MS
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.FirstLaunchHintsCard
import com.example.ui.editor.FloatingBottomToolbar
import com.example.ui.editor.FloorPlanCanvas
import com.example.ui.editor.OptionsDuplicateIconTintKey
import com.example.ui.editor.OptionsTitleColorKey
import com.example.ui.editor.SaveStatus
import com.example.ui.editor.computeCameraToRevealSelection
import com.example.ui.theme.PlanSketchTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import com.example.model.Room as PlanRoom

/**
 * Full verification suite for the updated element gestures, compact <=20% bottom options panel,
 * camera reveal on panel & keyboard, dark mode text/icon contrast, and single-line "Angle °" label
 * tested at the user's exact 1440x2992 screen size (w411dp x h855dp @ 560dpi = 3.5x)
 * in both Light and Dark mode with a Wall, Door, Window, and Furniture (Wardrobe).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h855dp-560dpi")
class ElementOptionsPanelCheckupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PlanSketchDatabase
    private lateinit var repository: ProjectRepository
    private lateinit var prefsRepository: AppPreferencesRepository
    private lateinit var syncManager: CloudSyncManager
    private lateinit var viewModelStore: ViewModelStore
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val createdViewModels = mutableListOf<EditorViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("AIzaSyTestFakeKeyForRobolectric123456")
                    .setProjectId("plansketch-options-test")
                    .build()
            )
        }
        db = Room.inMemoryDatabaseBuilder(context, PlanSketchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val firestore = FirebaseFirestore.getInstance()
        syncManager = CloudSyncManager(
            context = context,
            firestore = firestore,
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
        prefsRepository = AppPreferencesRepository(context, moshi)
        runBlocking { prefsRepository.setHintsDismissed(true) }
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() = runBlocking {
        createdViewModels.forEach { vm ->
            withTimeout(5_000L) {
                while (vm.uiState.value.saveStatus != SaveStatus.SAVED) {
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    delay(15)
                }
            }
        }
        createdViewModels.clear()
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        syncManager.close()
        db.close()
    }

    private fun createEditorVm(projectId: String): EditorViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return EditorViewModel(projectId, repository, prefsRepository) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["vm_$projectId", EditorViewModel::class.java]
            .also { createdViewModels.add(it) }
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    private fun buildBedroomTestProject(id: String): Project {
        val walls = listOf(
            Wall(id = "w_top", name = "North Wall", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0), thicknessMm = 150.0),
            Wall(id = "w_right", startMm = PointMm(4000.0, 0.0), endMm = PointMm(4000.0, 3200.0), thicknessMm = 150.0),
            Wall(id = "w_bottom", startMm = PointMm(4000.0, 3200.0), endMm = PointMm(0.0, 3200.0), thicknessMm = 150.0),
            Wall(id = "w_left", startMm = PointMm(0.0, 3200.0), endMm = PointMm(0.0, 0.0), thicknessMm = 150.0)
        )
        val openings = listOf(
            WallOpening(id = "door_1", wallId = "w_top", kind = OpeningKind.DOOR, offsetAlongWallMm = 1000.0, widthMm = 900.0, heightMm = 2100.0),
            WallOpening(id = "win_1", wallId = "w_bottom", kind = OpeningKind.WINDOW, offsetAlongWallMm = 2000.0, widthMm = 1200.0, heightMm = 1200.0, sillHeightMm = 900.0)
        )
        val furniture = listOf(
            FurnitureItem(
                id = "wardrobe_1",
                category = FurnitureCategory.WARDROBE,
                name = "dressing 1",
                centerMm = PointMm(1400.0, 2500.0),
                widthMm = 2200.0,
                depthMm = 600.0,
                rotationDeg = 0f
            ),
            FurnitureItem(
                id = "bed_1",
                category = FurnitureCategory.BED,
                name = "Double Bed",
                centerMm = PointMm(2900.0, 1000.0),
                widthMm = 1600.0,
                depthMm = 1400.0,
                rotationDeg = 0f
            )
        )
        val rooms = listOf(
            PlanRoom(
                id = "room_1",
                name = "Bedroom",
                polygonMm = listOf(
                    PointMm(0.0, 0.0),
                    PointMm(4000.0, 0.0),
                    PointMm(4000.0, 3200.0),
                    PointMm(0.0, 3200.0)
                )
            )
        )
        return Project(
            id = id,
            name = "bedroom",
            walls = walls,
            openings = openings,
            furniture = furniture,
            rooms = rooms,
            settings = ProjectSettings(unitSystem = UnitSystem.CM, dimensionDecimals = 0)
        )
    }

    // =========================================================================
    // 1. 1440x2992 Light & Dark Mode: Compact Options Panel (<= 20% height),
    //    Toolbar Hidden, Top Row Actions, Pinned Apply, Readable Dark Contrast,
    //    Single-Line "Angle °", for Wall, Door, Window, and Furniture (Wardrobe)
    // =========================================================================

    @Test
    fun compactOptionsPanel_1440x2992_darkMode_wallDoorWindowAndWardrobe(): Unit = runBlocking {
        verifyCompactOptionsPanelAt1440x2992(themeMode = ThemeMode.DARK)
    }

    @Test
    fun compactOptionsPanel_1440x2992_lightMode_wallDoorWindowAndWardrobe(): Unit = runBlocking {
        verifyCompactOptionsPanelAt1440x2992(themeMode = ThemeMode.LIGHT)
    }

    private suspend fun verifyCompactOptionsPanelAt1440x2992(themeMode: ThemeMode) {
        val project = buildBedroomTestProject(id = "panel-1440-${themeMode.name}")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        val screenWidthDp = 411.dp
        val screenHeightDp = 855.dp // 855dp * 3.5 (560dpi) = 2992.5px (~1440x2992)
        val maxAllowedPanelHeightDp = screenHeightDp * 0.20f // 171dp

        composeRule.setContent {
            PlanSketchTheme(themeMode = themeMode) {
                Box(modifier = Modifier.size(screenWidthDp, screenHeightDp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Verify Tap-select on wall, door, window, wardrobe opens NO panel or bar
        val allTargets = listOf(
            SelectionTarget.WallTarget("w_top"),
            SelectionTarget.OpeningTarget("door_1"),
            SelectionTarget.OpeningTarget("win_1"),
            SelectionTarget.FurnitureTarget("wardrobe_1")
        )
        for (target in allTargets) {
            vm.selectSingleTarget(target)
            composeRule.waitForIdle()
            assertEquals(setOf(target), vm.uiState.value.selectedTargets)
            assertFalse("Tap selection must not open options panel", vm.uiState.value.showOptionsPanel)
            composeRule.onNodeWithTag("element_options_panel").assertDoesNotExist()
            composeRule.onNodeWithTag("select_action_bar").assertDoesNotExist()
            composeRule.onNodeWithTag("tool_wall").assertIsDisplayed()
        }

        fun assertPanelCommonConstraints(expectedTitle: String) {
            composeRule.onNodeWithTag("element_options_panel").assertIsDisplayed()
            // Main toolbar must be hidden while options panel is open
            composeRule.onNodeWithTag("tool_wall").assertDoesNotExist()
            composeRule.onNodeWithTag("select_action_bar").assertDoesNotExist()

            // Height must be <= 20% of screen height
            val bounds = composeRule.onNodeWithTag("element_options_panel").getUnclippedBoundsInRoot()
            val panelHeightDp = bounds.bottom - bounds.top
            assertTrue(
                "[$themeMode][$expectedTitle] Panel height ($panelHeightDp) must be <= 20% of screen height ($maxAllowedPanelHeightDp)",
                panelHeightDp <= maxAllowedPanelHeightDp + 1.dp
            )

            // Top row contains element name + Duplicate, Copy, Multi-select, Lock, Delete, Close
            composeRule.onNodeWithTag("options_panel_top_row").assertIsDisplayed()
            composeRule.onNodeWithTag("options_panel_title").assertIsDisplayed().assertTextEquals(expectedTitle)
            composeRule.onNodeWithTag("options_duplicate_button").assertIsDisplayed()
            composeRule.onNodeWithTag("options_copy_button").assertIsDisplayed()
            composeRule.onNodeWithTag("options_multiselect_button").assertIsDisplayed()
            composeRule.onNodeWithTag("options_lock_button").assertIsDisplayed()
            composeRule.onNodeWithTag("options_delete_button").assertIsDisplayed()
            composeRule.onNodeWithTag("options_close_button").assertIsDisplayed()

            // Dark/Light contrast verification: title and duplicate icon must NEVER be black on dark
            val titleColor = composeRule.onNodeWithTag("options_panel_title")
                .fetchSemanticsNode().config[OptionsTitleColorKey]
            val dupTint = composeRule.onNodeWithTag("options_duplicate_button")
                .fetchSemanticsNode().config[OptionsDuplicateIconTintKey]
            if (themeMode == ThemeMode.DARK) {
                assertTrue(
                    "Dark mode title color luminance (${titleColor.luminance()}) must be light (> 0.65)",
                    titleColor.luminance() > 0.65f
                )
                assertTrue(
                    "Dark mode Duplicate icon luminance (${dupTint.luminance()}) must be light (> 0.65)",
                    dupTint.luminance() > 0.65f
                )
            } else {
                assertTrue(
                    "Light mode title color luminance (${titleColor.luminance()}) must be dark (< 0.25)",
                    titleColor.luminance() < 0.25f
                )
                assertTrue(
                    "Light mode Duplicate icon luminance (${dupTint.luminance()}) must be dark (< 0.25)",
                    dupTint.luminance() < 0.25f
                )
            }

            // Apply button must remain visible
            composeRule.onNodeWithTag("options_apply_button").assertIsDisplayed()
        }

        // --- A. WALL ---
        vm.openOptionsPanelForTarget(SelectionTarget.WallTarget("w_top"))
        composeRule.waitForIdle()
        assertPanelCommonConstraints("North Wall")
        composeRule.onNodeWithTag("wall_thickness_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("wall_thickness_input").performTextInput("20") // 20 cm = 200 mm
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(200.0, vm.uiState.value.project!!.walls.first { it.id == "w_top" }.thicknessMm, 0.1)

        // --- B. DOOR ---
        vm.openOptionsPanelForTarget(SelectionTarget.OpeningTarget("door_1"))
        composeRule.waitForIdle()
        assertPanelCommonConstraints("Door")
        composeRule.onNodeWithTag("opening_width_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("opening_width_input").performTextInput("100") // 100 cm = 1000 mm
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1000.0, vm.uiState.value.project!!.openings.first { it.id == "door_1" }.widthMm, 0.1)
        composeRule.onNodeWithTag("door_flip_swing_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("options_apply_button").assertIsDisplayed() // stays visible after scrolling!
        composeRule.waitForIdle()
        assertEquals(-1, vm.uiState.value.project!!.openings.first { it.id == "door_1" }.swingSide)

        // --- C. WINDOW ---
        vm.openOptionsPanelForTarget(SelectionTarget.OpeningTarget("win_1"))
        composeRule.waitForIdle()
        assertPanelCommonConstraints("Window")
        composeRule.onNodeWithTag("opening_sill_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("opening_sill_input").performTextInput("80") // 80 cm = 800 mm
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(800.0, vm.uiState.value.project!!.openings.first { it.id == "win_1" }.sillHeightMm, 0.1)

        // --- D. FURNITURE (Wardrobe) + "Angle °" single-line verification ---
        vm.openOptionsPanelForTarget(SelectionTarget.FurnitureTarget("wardrobe_1"))
        composeRule.waitForIdle()
        assertPanelCommonConstraints("Wardrobe")

        // Scroll to Angle ° row -> Apply stays visible AND "Angle °" stays on ONE line
        composeRule.onNodeWithTag("furniture_angle_input").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("options_apply_button").assertIsDisplayed()
        val angleLineCount = composeRule.onNodeWithTag("furniture_angle_input")
            .fetchSemanticsNode().config[AngleLabelLineCountKey]
        assertEquals("[$themeMode] 'Angle °' label must stay on one line", 1, angleLineCount)

        composeRule.onNodeWithTag("furniture_angle_input").performTextClearance()
        composeRule.onNodeWithTag("furniture_angle_input").performTextInput("90")
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(90f, vm.uiState.value.project!!.furniture.first { it.id == "wardrobe_1" }.rotationDeg, 0.1f)

        // Close button dismisses panel and restores the main toolbar
        composeRule.onNodeWithTag("options_close_button").performClick()
        composeRule.waitForIdle()
        assertFalse(vm.uiState.value.showOptionsPanel)
        composeRule.onNodeWithTag("element_options_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("tool_wall").assertIsDisplayed()
    }

    // =========================================================================
    // 2. Gestures on Canvas at 1440x2992:
    //    - Tap only selects (no panel)
    //    - Progress ring appears after 0.5s, opens panel only at 3.0s
    //    - Moving > 8dp cancels ring & timer for the whole touch
    //    - Canvas pan/zoom & dragging selected element work while panel is open
    //    - Dragging another element closes the panel
    // =========================================================================

    @Test
    fun gestures_doubleTapOpensOptionsWithoutSingleTapOrDrawingAndLongPressRemoved(): Unit = runBlocking {
        val project = buildBedroomTestProject(id = "gestures-1440")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        var camera by mutableStateOf(ViewportCamera(centerMmX = 2000.0, centerMmY = 1600.0, scalePxPerMm = 0.22f))
        var measuredCanvasSize = IntSize.Zero
        var densityPx = 3.5f

        composeRule.setContent {
            densityPx = LocalDensity.current.density
            val state by vm.uiState.collectAsState()
            val proj = state.project ?: return@setContent
            PlanSketchTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.size(411.dp, 855.dp)) {
                    FloorPlanCanvas(
                        project = proj,
                        camera = camera,
                        activeTool = state.activeTool,
                        selectedTargets = state.selectedTargets,
                        isMultiSelectMode = state.isMultiSelectMode,
                        isReadOnly = state.isReadOnly,
                        activeGuides = state.activeGuides,
                        dimensionAnchorMm = state.dimensionAnchorMm,
                        calibrationPoint1Mm = state.calibrationPoint1Mm,
                        pendingCalibrationPrompt = state.pendingCalibrationPrompt,
                        wallMorphAnimation = state.wallMorphAnimation,
                        onCameraChange = { camera = it },
                        onCanvasSizeMeasured = { measuredCanvasSize = it },
                        onWallStrokeFinished = { pts, tol -> vm.commitWallStroke(pts, tol) },
                        onFreehandStrokeFinished = { pts -> vm.commitFreehandNote(pts) },
                        onDoorTap = { pt, tol -> vm.placeOpeningOnWallAt(OpeningKind.DOOR, pt, tol) },
                        onWindowTap = { pt, tol -> vm.placeOpeningOnWallAt(OpeningKind.WINDOW, pt, tol) },
                        onRoomTap = { pt -> vm.onRoomToolTap(pt) },
                        onDimensionTap = { pt, tol -> vm.onDimensionToolTap(pt, tol) },
                        onCalibrationTap = { pt, tol -> vm.onCalibrationTap(pt, tol) },
                        onLabelTap = { pt -> vm.onLabelToolTap(pt) },
                        onEraseAt = { pt, tol -> vm.eraseAt(pt, tol) },
                        onEraseGestureEnd = vm::resetEraserGesture,
                        onSelectAt = { pt, tol -> vm.selectAt(pt, tol) },
                        onCycleSelectionAt = { pt, tol -> vm.cycleSelectionAt(pt, tol) },
                        onSelectMarquee = { rect -> vm.selectMarquee(rect) },
                        onBeginDrag = vm::beginDragMutation,
                        onDragWallEndpoint = vm::dragWallEndpoint,
                        onDragDimensionEndpoint = vm::dragDimensionEndpoint,
                        onDragDimensionBody = vm::dragDimensionBody,
                        onDragWallBody = vm::dragWallBody,
                        onSlideOpening = vm::slideOpeningAlongWall,
                        onDragFurnitureTo = vm::dragFurnitureTo,
                        onResizeFurniture = vm::resizeFurnitureWithHandle,
                        onRotateFurniture = vm::rotateFurnitureWithHandle,
                        onDragLabel = vm::dragLabel,
                        onDragFreehandNote = vm::dragFreehandNote,
                        onDragRoom = vm::dragRoom,
                        onDragSelectedGroup = vm::dragSelectedGroup,
                        onEndDrag = vm::endDragMutation,
                        onCancelDrag = vm::cancelDragMutation,
                        onDoubleTapObject = { target, _ -> vm.openOptionsPanelForTarget(target) },
                        isOptionsPanelOpen = state.showOptionsPanel,
                        onDragDifferentElement = { vm.closeOptionsPanel() }
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(measuredCanvasSize.width > 1000 && measuredCanvasSize.height > 2000)

        fun toScreen(pt: PointMm): Offset = camera.worldToScreen(
            pt,
            measuredCanvasSize.width.toFloat(),
            measuredCanvasSize.height.toFloat()
        )
        val canvas = composeRule.onNodeWithTag("floor_plan_canvas")
        val dragStepPx = 24f * densityPx // clearly > 8dp

        fun performDoubleTap(pt: Offset) {
            canvas.performTouchInput {
                down(pt)
                up()
            }
            composeRule.mainClock.advanceTimeBy(80L)
            canvas.performTouchInput {
                down(pt)
                up()
            }
            composeRule.waitForIdle()
        }

        // 1. Single tap wardrobe in SELECT tool -> selects AND opens properties panel
        vm.selectTool(EditorTool.SELECT)
        composeRule.waitForIdle()
        val wardrobePt = toScreen(vm.uiState.value.project!!.furniture.first { it.id == "wardrobe_1" }.centerMm)
        canvas.performTouchInput {
            down(wardrobePt)
            up()
        }
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertEquals(setOf(SelectionTarget.FurnitureTarget("wardrobe_1")), vm.uiState.value.selectedTargets)
        assertTrue("Tapping an element in SELECT tool must open properties panel", vm.uiState.value.showOptionsPanel)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 2. Holding still (long-press for 3.5s) in WALL tool does NOTHING (long-press removed completely)
        vm.selectTool(EditorTool.WALL)
        composeRule.waitForIdle()
        val wallCountBefore = vm.uiState.value.project!!.walls.size
        val noteCountBefore = vm.uiState.value.project!!.freehandNotes.size

        composeRule.mainClock.autoAdvance = false
        canvas.performTouchInput { down(wardrobePt) }
        composeRule.mainClock.advanceTimeBy(3500L)
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse("Long-press must NEVER open options panel", vm.uiState.value.showOptionsPanel)
        canvas.performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertFalse("Releasing after hold must not open panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Hold in WALL tool must draw nothing", wallCountBefore, vm.uiState.value.project!!.walls.size)
        assertEquals("Hold must leave no freehand dot", noteCountBefore, vm.uiState.value.project!!.freehandNotes.size)

        // 3. Double tap in WALL, FREEHAND, DOOR, WINDOW, ERASER, LABEL, DIMENSION opens options panel
        //    WITHOUT running the single-tap action, drawing a line, or leaving a dot!
        // 3a. WALL tool double tap on wardrobe
        performDoubleTap(wardrobePt)
        assertTrue("Double tap in WALL tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals(setOf(SelectionTarget.FurnitureTarget("wardrobe_1")), vm.uiState.value.selectedTargets)
        assertEquals("Double tap in WALL tool must draw zero walls", wallCountBefore, vm.uiState.value.project!!.walls.size)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 3b. FREEHAND tool double tap on wardrobe -> zero freehand strokes/dots
        vm.selectTool(EditorTool.FREEHAND)
        composeRule.waitForIdle()
        performDoubleTap(wardrobePt)
        assertTrue("Double tap in FREEHAND tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in FREEHAND tool must leave no dot or stroke", noteCountBefore, vm.uiState.value.project!!.freehandNotes.size)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 3c. DOOR tool double tap on left wall -> opens options panel WITHOUT placing a new door
        vm.selectTool(EditorTool.DOOR)
        composeRule.waitForIdle()
        val openingsBefore = vm.uiState.value.project!!.openings.size
        val leftWallPt = toScreen(PointMm(0.0, 1000.0))
        performDoubleTap(leftWallPt)
        assertTrue("Double tap in DOOR tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals(setOf(SelectionTarget.WallTarget("w_left")), vm.uiState.value.selectedTargets)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertEquals("Double tap in DOOR tool must NOT place a door", openingsBefore, vm.uiState.value.project!!.openings.size)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 3d. WINDOW, ROOM, LABEL, DIMENSION tools double tap -> opens options panel WITHOUT running single-tap action
        vm.selectTool(EditorTool.WINDOW)
        composeRule.waitForIdle()
        performDoubleTap(leftWallPt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in WINDOW tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in WINDOW tool must NOT place a window", openingsBefore, vm.uiState.value.project!!.openings.size)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        vm.selectTool(EditorTool.ROOM)
        composeRule.waitForIdle()
        performDoubleTap(wardrobePt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in ROOM tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in ROOM tool must NOT open room prompt", null, vm.uiState.value.pendingRoomPrompt)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        vm.selectTool(EditorTool.LABEL)
        composeRule.waitForIdle()
        performDoubleTap(wardrobePt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in LABEL tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in LABEL tool must NOT open new-label prompt", null, vm.uiState.value.pendingLabelPrompt)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        vm.selectTool(EditorTool.DIMENSION)
        composeRule.waitForIdle()
        performDoubleTap(wardrobePt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in DIMENSION tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in DIMENSION tool must NOT set dimension anchor", null, vm.uiState.value.dimensionAnchorMm)
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 3e. SELECT tool double tap on an already-selected overlapping object opens options WITHOUT cycling to the next overlapping object
        vm.selectTool(EditorTool.SELECT)
        vm.selectSingleTarget(SelectionTarget.FurnitureTarget("wardrobe_1"))
        composeRule.waitForIdle()
        performDoubleTap(wardrobePt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in SELECT tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals(
            "Double tap in SELECT must NOT cycle overlapping element",
            setOf(SelectionTarget.FurnitureTarget("wardrobe_1")),
            vm.uiState.value.selectedTargets
        )
        vm.closeOptionsPanel()
        composeRule.waitForIdle()

        // 3f. ERASER tool double tap on wardrobe -> opens options panel WITHOUT erasing wardrobe!
        vm.selectTool(EditorTool.ERASER)
        composeRule.waitForIdle()
        val furnBefore = vm.uiState.value.project!!.furniture.size
        performDoubleTap(wardrobePt)
        composeRule.mainClock.advanceTimeBy(DOUBLE_TAP_TIMEOUT_MS + 60L)
        composeRule.waitForIdle()
        assertTrue("Double tap in ERASER tool must open options panel", vm.uiState.value.showOptionsPanel)
        assertEquals("Double tap in ERASER tool must NOT erase the element", furnBefore, vm.uiState.value.project!!.furniture.size)

        // 4. While panel is open: two-finger pan/zoom works & dragging the SELECTED wardrobe keeps panel open
        val camBeforePan = camera
        canvas.performTouchInput {
            down(0, Offset(300f, 400f))
            down(1, Offset(700f, 400f))
            moveBy(0, Offset(60f, 40f))
            moveBy(1, Offset(120f, 40f))
            up(0)
            up(1)
        }
        composeRule.waitForIdle()
        assertNotEquals("Two-finger pan/zoom must work while options panel is open", camBeforePan, camera)
        assertTrue("Pan/zoom must keep options panel open", vm.uiState.value.showOptionsPanel)

        val wardrobeAfterPanPt = toScreen(vm.uiState.value.project!!.furniture.first { it.id == "wardrobe_1" }.centerMm)
        val wardrobeOrigX = vm.uiState.value.project!!.furniture.first { it.id == "wardrobe_1" }.centerMm.x
        canvas.performTouchInput {
            down(wardrobeAfterPanPt)
            moveBy(Offset(dragStepPx, 0f))
            up()
        }
        composeRule.waitForIdle()
        val wardrobeAfterDragX = vm.uiState.value.project!!.furniture.first { it.id == "wardrobe_1" }.centerMm.x
        assertTrue(
            "Selected element must be draggable while panel is open (origX=$wardrobeOrigX, afterX=$wardrobeAfterDragX)",
            wardrobeAfterDragX > wardrobeOrigX + 50.0
        )
        assertTrue("Dragging the currently inspected element keeps panel open", vm.uiState.value.showOptionsPanel)

        // 5. Dragging ANOTHER element (bed_1) while panel is open for wardrobe_1 CLOSES the panel
        val bedPt = toScreen(vm.uiState.value.project!!.furniture.first { it.id == "bed_1" }.centerMm)
        val bedOrigY = vm.uiState.value.project!!.furniture.first { it.id == "bed_1" }.centerMm.y
        canvas.performTouchInput {
            down(bedPt)
            moveBy(Offset(0f, dragStepPx))
            up()
        }
        composeRule.waitForIdle()
        assertFalse("Dragging another element must close the options panel", vm.uiState.value.showOptionsPanel)
        assertTrue(
            "The other element moved cleanly on drag",
            vm.uiState.value.project!!.furniture.first { it.id == "bed_1" }.centerMm.y > bedOrigY + 50.0
        )
    }

    @Test
    fun toolbarTooltipsAndHelpHintsUseDoubleTapInsteadOfLongPress() {
        var selectedTool by mutableStateOf(EditorTool.SELECT)
        var doubleTapHapticCount = 0

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.DARK) {
                Box(modifier = Modifier.size(411.dp, 855.dp)) {
                    FirstLaunchHintsCard(
                        visible = true,
                        onDismiss = {}
                    )
                    FloatingBottomToolbar(
                        activeTool = selectedTool,
                        isFurnitureLibraryOpen = false,
                        syncStatus = com.example.model.SyncIndicatorState.SYNCED,
                        themeMode = ThemeMode.DARK,
                        onSelectTool = { selectedTool = it },
                        onOpenFurnitureLibrary = {},
                        onStartCalibration = {},
                        onOpenSummary = {},
                        onOpenHistory = {},
                        onRecenterView = {},
                        onOpenSettings = {},
                        onCycleTheme = {},
                        onOpenHints = {},
                        onTriggerSync = {},
                        onDoubleTapHaptic = { doubleTapHapticCount++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Hints card Step 2 must mention "Double tap" and NEVER "long-press" / "long press"
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Double-Tap", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Double tap any element", substring = true, ignoreCase = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("long-press", substring = true, ignoreCase = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("long press", substring = true, ignoreCase = true).fetchSemanticsNodes().size)

        // 2. Long-pressing a toolbar icon does NOT show tooltip or double-tap haptic
        composeRule.onNodeWithTag("tool_wall").performTouchInput {
            down(center)
            advanceEventTime(900L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_tooltip_pill").assertDoesNotExist()
        assertEquals(0, doubleTapHapticCount)
        // Single-tap (with no second tap) still selects the tool cleanly
        assertEquals(EditorTool.WALL, selectedTool)

        // 3. Double-tapping a toolbar icon shows the tooltip pill WITHOUT triggering single-tap tool selection
        selectedTool = EditorTool.SELECT
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tool_door").performTouchInput {
            down(center)
            up()
            advanceEventTime(80L)
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_tooltip_pill").assertIsDisplayed()
        composeRule.onNodeWithText("Door").assertIsDisplayed()
        assertEquals(1, doubleTapHapticCount)
        assertEquals("Double tap on toolbar icon must NOT run single-tap tool switch", EditorTool.SELECT, selectedTool)

        // 4. Double-tapping More shows "More" tooltip WITHOUT opening the More bottom sheet
        composeRule.onNodeWithTag("tool_more").performTouchInput {
            down(center)
            up()
            advanceEventTime(80L)
            down(center)
            up()
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toolbar_tooltip_pill").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_more_bottom_sheet").assertDoesNotExist()
    }

    // =========================================================================
    // 3. Camera Auto-Shift Visibility Guard on 1440x2992 (Panel + Keyboard)
    // =========================================================================

    @Test
    fun autoPanRevealsObscuredElementAbovePanelAndKeyboardAt1440x2992() {
        val project = buildBedroomTestProject(id = "autopan-1440")
        val canvasW = 1440f
        val canvasH = 2760f // 2992px minus top bar
        val panelHeightPx = 2992f * 0.20f // ~598px
        val topSafePx = 224f
        val marginPx = 84f

        // Place camera so bottom window (y = 3200mm) sits at screen y = 2500px (hidden behind the 598px bottom panel!)
        val initialCam = ViewportCamera(centerMmX = 2000.0, centerMmY = 600.0, scalePxPerMm = 0.43f)
        val winCenterBefore = initialCam.worldToScreen(PointMm(2000.0, 3200.0), canvasW, canvasH)
        assertTrue("Window starts hidden behind bottom panel (y=${winCenterBefore.y})", winCenterBefore.y > canvasH - panelHeightPx)

        // 1. Options panel opens -> camera shifts so window sits clearly above the 20% panel
        val shiftedForPanel = computeCameraToRevealSelection(
            project = project,
            selectedTargets = setOf(SelectionTarget.OpeningTarget("win_1")),
            camera = initialCam,
            canvasWidthPx = canvasW,
            canvasHeightPx = canvasH,
            bottomObstructedPx = panelHeightPx,
            topSafePx = topSafePx,
            marginPx = marginPx
        )
        assertNotNull("Camera must shift when element is hidden behind panel", shiftedForPanel)
        val winCenterAfterPanel = shiftedForPanel!!.worldToScreen(PointMm(2000.0, 3200.0), canvasW, canvasH)
        assertTrue(
            "Window must be visible above panel (y=${winCenterAfterPanel.y} <= ${canvasH - panelHeightPx})",
            winCenterAfterPanel.y <= canvasH - panelHeightPx - marginPx * 0.5f
        )

        // 2. Soft keyboard opens (+1020px IME) -> camera shifts further so window stays clearly visible above panel + keyboard
        val imeHeightPx = 1020f
        val shiftedForKeyboard = computeCameraToRevealSelection(
            project = project,
            selectedTargets = setOf(SelectionTarget.OpeningTarget("win_1")),
            camera = shiftedForPanel,
            canvasWidthPx = canvasW,
            canvasHeightPx = canvasH,
            bottomObstructedPx = panelHeightPx + imeHeightPx,
            topSafePx = topSafePx,
            marginPx = marginPx
        )
        assertNotNull("Camera must shift further when keyboard opens", shiftedForKeyboard)
        val winCenterAfterKeyboard = shiftedForKeyboard!!.worldToScreen(PointMm(2000.0, 3200.0), canvasW, canvasH)
        assertTrue(
            "Window must stay visible above keyboard + panel (y=${winCenterAfterKeyboard.y} <= ${canvasH - panelHeightPx - imeHeightPx})",
            winCenterAfterKeyboard.y <= canvasH - panelHeightPx - imeHeightPx
        )
        assertTrue(
            "Window must stay below top safe bar (y=${winCenterAfterKeyboard.y} >= $topSafePx)",
            winCenterAfterKeyboard.y >= topSafePx
        )
    }
}
