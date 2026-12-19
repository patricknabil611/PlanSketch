package com.example

import android.content.Context
import android.graphics.Color
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.firebase.FirestoreProjectMapper
import com.example.data.local.PlanSketchDatabase
import com.example.data.local.ProjectStorageScope
import com.example.data.local.SyncAction
import com.example.data.local.SyncQueueEntity
import com.example.data.sync.CloudSyncManager
import com.example.export.ExportBackgroundStyle
import com.example.export.ExportOptions
import com.example.export.ExportResolutionPreset
import com.example.export.FloorPlanExportRenderer
import com.example.geometry.HeightValidationEngine
import com.example.model.ArchitecturalPalette
import com.example.model.AuthUserInfo
import com.example.model.BoardBackgroundPreset
import com.example.model.DefaultHeightsMm
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PlansSortOrder
import com.example.model.PlansViewMode
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room as PlanRoom
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.SyncIndicatorState
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.EditorViewModel
import com.example.ui.home.HomeViewModel
import com.example.ui.home.PlanThumbnailCache
import com.example.ui.home.PlanThumbnailRenderer
import com.example.ui.theme.BoardBackgroundEngine
import com.example.viewer3d.FloorPlan3DSceneGenerator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

/**
 * Comprehensive QA & Stability Audit suite across the last 4 PlanSketch updates:
 * (1) Room and item heights in 3D
 * (2) Board and figure colours
 * (3) Plans list redesign with real previews & Grid/List toggle
 * (4) Auto-save, Google sync, and guest mode
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class FullQaAuditTest {

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var db: PlanSketchDatabase
    private lateinit var syncManager: CloudSyncManager
    private lateinit var repository: ProjectRepository
    private lateinit var prefs: AppPreferencesRepository
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private val userA = AuthUserInfo(uid = "qa-uid-alice", email = "alice@example.com", displayName = "Alice")
    private val userB = AuthUserInfo(uid = "qa-uid-bob", email = "bob@example.com", displayName = "Bob")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:plansketchqa")
                    .setApiKey("AIzaSyTestKeyForRobolectricQaAudit000")
                    .setProjectId("plansketch-qa-test")
                    .build()
            )
        }
        dbFile = File(context.cacheDir, "qa_audit_${UUID.randomUUID()}.db")
        db = Room.databaseBuilder(context, PlanSketchDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                PlanSketchDatabase.MIGRATION_1_2,
                PlanSketchDatabase.MIGRATION_2_3,
                PlanSketchDatabase.MIGRATION_3_4
            )
            .allowMainThreadQueries()
            .build()
        syncManager = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = db.projectVersionDao()
        )
        repository = ProjectRepository(
            projectDao = db.projectDao(),
            projectVersionDao = db.projectVersionDao(),
            syncManager = syncManager,
            moshi = moshi
        )
        prefs = AppPreferencesRepository(context, moshi)
        PlanThumbnailCache.clearMemory()
    }

    @After
    fun tearDown() {
        syncManager.close()
        db.close()
        dbFile.delete()
    }

    private fun drainMain() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun buildSampleApartmentProject(id: String = UUID.randomUUID().toString()): Project {
        val wTop = Wall(id = "w-top", startMm = PointMm(0.0, 0.0), endMm = PointMm(5000.0, 0.0), thicknessMm = 150.0)
        val wRight = Wall(id = "w-right", startMm = PointMm(5000.0, 0.0), endMm = PointMm(5000.0, 4000.0), thicknessMm = 150.0)
        val wBottom = Wall(id = "w-bottom", startMm = PointMm(5000.0, 4000.0), endMm = PointMm(0.0, 4000.0), thicknessMm = 150.0)
        val wLeft = Wall(id = "w-left", startMm = PointMm(0.0, 4000.0), endMm = PointMm(0.0, 0.0), thicknessMm = 150.0)
        val door = WallOpening(id = "op-door", wallId = "w-bottom", kind = OpeningKind.DOOR, offsetAlongWallMm = 1000.0, widthMm = 900.0, heightMm = 2100.0, sillHeightMm = 0.0)
        val window = WallOpening(id = "op-win", wallId = "w-top", kind = OpeningKind.WINDOW, offsetAlongWallMm = 1500.0, widthMm = 1200.0, heightMm = 1200.0, sillHeightMm = 900.0)
        val room = PlanRoom(
            id = "room-1",
            name = "Living Room",
            polygonMm = listOf(PointMm(0.0, 0.0), PointMm(5000.0, 0.0), PointMm(5000.0, 4000.0), PointMm(0.0, 4000.0)),
            ceilingHeightMm = 2800.0,
            colorArgb = ArchitecturalPalette.FLOOR_OAK
        )
        val sofa = FurnitureItem(
            id = "furn-sofa",
            category = FurnitureCategory.SOFA,
            name = "Sofa",
            centerMm = PointMm(2500.0, 2000.0),
            widthMm = 2100.0,
            depthMm = 900.0,
            heightMm = 850.0,
            elevationMm = 0.0
        )
        val wallCab = FurnitureItem(
            id = "furn-wcab",
            category = FurnitureCategory.WALL_CABINET,
            name = "Wall Cabinet",
            centerMm = PointMm(1200.0, 800.0),
            widthMm = 900.0,
            depthMm = 350.0,
            heightMm = 700.0,
            elevationMm = 1450.0
        )
        val label = PlanLabel(id = "lbl-1", text = "Entry", positionMm = PointMm(2500.0, 3500.0))
        val dim = DimensionLine(id = "dim-1", startMm = PointMm(0.0, -400.0), endMm = PointMm(5000.0, -400.0))
        val note = FreehandNote(
            id = "note-1",
            pointsMm = listOf(StrokePointMm(600.0, 600.0), StrokePointMm(900.0, 900.0))
        )
        return Project(
            id = id,
            name = "QA Audit Apartment",
            walls = listOf(wTop, wRight, wBottom, wLeft),
            openings = listOf(door, window),
            rooms = listOf(room),
            furniture = listOf(sofa, wallCab),
            labels = listOf(label),
            dimensions = listOf(dim),
            freehandNotes = listOf(note)
        )
    }

    // =========================================================================
    // 1. HEIGHTS & 3D AUDIT TESTS
    // =========================================================================

    @Test
    fun heights_oldProjectOpensWithDefaults_andLegacyCloudCeilingPreserved() {
        // Legacy local JSON without defaultHeights, room.ceilingHeightMm, item.heightMm/elevationMm
        val legacyJson = """
            {
              "id": "legacy-1",
              "name": "Old Plan",
              "walls": [{"id": "w1", "startMm": {"x": 0.0, "y": 0.0}, "endMm": {"x": 3000.0, "y": 0.0}}],
              "rooms": [{"id": "r1", "name": "Bedroom", "polygonMm": [{"x":0,"y":0},{"x":3000,"y":0},{"x":3000,"y":3000},{"x":0,"y":3000}]}],
              "furniture": [{"id": "f1", "category": "BED", "name": "Bed", "centerMm": {"x": 1500.0, "y": 1500.0}, "widthMm": 1600.0, "depthMm": 2000.0}]
            }
        """.trimIndent()
        val parsed = moshi.adapter(Project::class.java).fromJson(legacyJson)
        assertNotNull(parsed)
        assertEquals(2800.0, parsed!!.settings.defaultHeights.ceilingHeightMm, 0.01)
        assertEquals(2800.0, parsed.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(550.0, parsed.settings.defaultHeights.bedHeightMm, 0.01)
        assertEquals(2100.0, parsed.settings.defaultHeights.doorHeightMm, 0.01)
        assertEquals(1200.0, parsed.settings.defaultHeights.windowHeightMm, 0.01)
        assertEquals(900.0, parsed.settings.defaultHeights.windowElevationMm, 0.01)
        assertEquals(700.0, parsed.settings.defaultHeights.wallCabinetHeightMm, 0.01)
        assertEquals(1450.0, parsed.settings.defaultHeights.wallCabinetElevationMm, 0.01)

        // Legacy Firestore doc with custom defaultWallHeightMm=3200.0 and no defaultHeights map (BUG-SYNC-5)
        val legacyFirestoreMap = mapOf<String, Any?>(
            "ownerId" to userA.uid,
            "name" to "Legacy Cloud Loft",
            "settings" to mapOf(
                "unitSystem" to "CM",
                "defaultWallHeightMm" to 3200.0
            ),
            "walls" to emptyList<Any>(),
            "openings" to emptyList<Any>(),
            "furniture" to emptyList<Any>(),
            "rooms" to emptyList<Any>(),
            "labels" to emptyList<Any>(),
            "freehandNotes" to emptyList<Any>(),
            "dimensions" to emptyList<Any>(),
            "deletedObjectIds" to emptyMap<String, Any>()
        )
        val fromCloud = FirestoreProjectMapper.fromMap("legacy-cloud", legacyFirestoreMap)
        assertEquals(
            "Legacy cloud defaultWallHeightMm (3200) must be preserved in defaultHeights.ceilingHeightMm",
            3200.0,
            fromCloud.settings.defaultHeights.ceilingHeightMm,
            0.01
        )
    }

    @Test
    fun heights_ceilingChange_openingCeilingValidation_windowCustomElevation_undoRedo_and3DMatch() = runBlocking {
        val project = buildSampleApartmentProject()
        repository.saveProject(project)
        val vm = EditorViewModel(project.id, repository, prefs)
        delay(80)
        drainMain()

        // 1. Change room ceiling to 310 cm -> 3D wall height updates to 3.1m
        val okErr = vm.updateRoomProperties("room-1", "Living Room", ArchitecturalPalette.FLOOR_OAK, 3100.0)
        assertNull(okErr)
        assertEquals(3100.0, vm.uiState.value.project!!.rooms.first().ceilingHeightMm, 0.01)
        val scene310 = FloorPlan3DSceneGenerator.generatePayload(vm.uiState.value.project!!)
        val fullWallBlock = scene310.wallBlocks.first { it.wallId == "w-right" }
        assertEquals(3.10, fullWallBlock.heightM, 0.01)

        // 2. Lowering room ceiling below hosted door (210 cm) on auto-height wall must be rejected (BUG-HEIGHT-1)
        val tooLowForDoorErr = vm.updateRoomProperties("room-1", "Living Room", ArchitecturalPalette.FLOOR_OAK, 1900.0)
        assertNotNull("Lowering ceiling to 190 cm below 210 cm door must be rejected", tooLowForDoorErr)

        // 3. Lowering room ceiling below wall cabinet top (145 + 70 = 215 cm) must be rejected
        val tooLowForCabErr = vm.updateRoomProperties("room-1", "Living Room", ArchitecturalPalette.FLOOR_OAK, 2120.0)
        assertNotNull(tooLowForCabErr)

        // 4. Window with custom elevation (105 cm) + height (130 cm) succeeds & matches 3D
        val winOk = vm.updateOpeningProperties("op-win", widthMm = 1200.0, heightMm = 1300.0, sillHeightMm = 1050.0)
        assertNull(winOk)
        val winAfter = vm.uiState.value.project!!.openings.first { it.id == "op-win" }
        assertEquals(1300.0, winAfter.heightMm, 0.01)
        assertEquals(1050.0, winAfter.sillHeightMm, 0.01)
        val sceneWin = FloorPlan3DSceneGenerator.generatePayload(vm.uiState.value.project!!)
        val win3D = sceneWin.windows.first { it.id == "op-win" }
        assertEquals(1.30, win3D.heightM, 0.01)
        assertEquals(1.05, win3D.sillM, 0.01)

        // 5. Zero, negative, and too-tall values rejected
        assertNotNull(vm.updateOpeningProperties("op-win", 1200.0, 0.0, 900.0))
        assertNotNull(vm.updateOpeningProperties("op-win", 1200.0, -200.0, 900.0))
        assertNotNull(vm.updateOpeningProperties("op-win", 1200.0, 1200.0, -50.0))
        assertNotNull(vm.updateOpeningProperties("op-win", 1200.0, 2500.0, 900.0)) // 3400 > 3100 wall

        // 6. Undo & Redo restores window elevation & height cleanly
        vm.undo()
        assertEquals(900.0, vm.uiState.value.project!!.openings.first { it.id == "op-win" }.sillHeightMm, 0.01)
        vm.redo()
        assertEquals(1050.0, vm.uiState.value.project!!.openings.first { it.id == "op-win" }.sillHeightMm, 0.01)
    }

    @Test
    fun heights_applyDefaultHeightsToExisting_updatesAllItemTypesAndSupportsUndo() = runBlocking {
        val project = buildSampleApartmentProject()
        repository.saveProject(project)
        val vm = EditorViewModel(project.id, repository, prefs)
        delay(80)
        drainMain()

        vm.updateProjectSettings { settings ->
            settings.copy(
                defaultHeights = DefaultHeightsMm(
                    ceilingHeightMm = 3000.0,
                    doorHeightMm = 2200.0,
                    windowHeightMm = 1400.0,
                    windowElevationMm = 850.0,
                    sofaHeightMm = 920.0,
                    labelHeightMm = 120.0,
                    labelElevationMm = 1500.0,
                    dimensionHeightMm = 80.0,
                    dimensionElevationMm = 50.0,
                    freehandHeightMm = 60.0,
                    freehandElevationMm = 40.0
                )
            )
        }
        vm.applyDefaultHeightsToExisting()

        val p = vm.uiState.value.project!!
        assertEquals(3000.0, p.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(2200.0, p.openings.first { it.kind == OpeningKind.DOOR }.heightMm, 0.01)
        assertEquals(1400.0, p.openings.first { it.kind == OpeningKind.WINDOW }.heightMm, 0.01)
        assertEquals(920.0, p.furniture.first { it.category == FurnitureCategory.SOFA }.heightMm, 0.01)
        // BUG-EDITOR-3: labels, dimensions, and freehand notes must also update!
        assertEquals(1500.0, p.labels.first().elevationMm, 0.01)
        assertEquals(80.0, p.dimensions.first().heightMm, 0.01)
        assertEquals(60.0, p.freehandNotes.first().heightMm, 0.01)

        // Single undo reverts all of them
        vm.undo()
        assertEquals(2800.0, vm.uiState.value.project!!.rooms.first().ceilingHeightMm, 0.01)
    }

    // =========================================================================
    // 2. BOARD & FIGURE COLOURS AUDIT TESTS
    // =========================================================================

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun colors_allBoardBackgrounds_singleAndMultiRecolor_applyAll_reset_3D_export_shared_undoRedo() = runBlocking {
        val project = buildSampleApartmentProject()
        repository.saveProject(project)
        val vm = EditorViewModel(project.id, repository, prefs)
        delay(80)
        drainMain()

        // Every board background preset + Custom resolves valid contrasting grid/text/wall colors
        for (preset in BoardBackgroundPreset.entries) {
            val customCol = if (preset == BoardBackgroundPreset.CUSTOM) 0xFF1F2937L else null
            vm.setBoardBackground(preset, customCol)
            val settings = vm.uiState.value.project!!.settings
            val colors = BoardBackgroundEngine.resolveCanvasColors(settings)
            assertNotEquals(colors.canvasBackground, colors.roomLabelText)
            assertNotEquals(colors.canvasBackground, colors.defaultWallOnCanvas)
            assertNotEquals(colors.canvasBackground, colors.gridMajor)
        }
        // Undo board background change
        vm.undo()
        assertEquals(BoardBackgroundPreset.BLUEPRINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)

        // Single figure recolour (wall)
        val customWallColor = 0xFFDC2626L
        val err = vm.updateWallProperties("w-top", "Feature Wall", 5000.0, 150.0, customWallColor)
        assertNull(err)
        assertEquals(customWallColor, vm.uiState.value.project!!.walls.first { it.id == "w-top" }.colorArgb)

        // Multi-select recolour (sofa + room at once with custom opacity)
        vm.selectSingleTarget(SelectionTarget.FurnitureTarget("furn-sofa"))
        vm.toggleMultiSelectMode()
        vm.selectAt(PointMm(2500.0, 3000.0), 100.0) // toggles room into selection
        // Select explicitly via marquee covering whole plan
        vm.selectMarquee(com.example.geometry.RectMm(-100.0, -100.0, 5100.0, 4100.0))
        val multiColor = 0xFF7C3AEDL
        vm.recolorSelectedTargets(multiColor, fillOpacity = 0.65f)
        val afterMulti = vm.uiState.value.project!!
        assertEquals(multiColor, afterMulti.furniture.first { it.id == "furn-sofa" }.colorArgb)
        assertEquals(0.65f, afterMulti.furniture.first { it.id == "furn-sofa" }.fillOpacity, 0.02f)
        assertEquals(ArchitecturalPalette.withOpacity(multiColor, 0.65f), afterMulti.rooms.first().colorArgb)

        // Undo/Redo multi-select recolour
        vm.undo()
        assertNotEquals(multiColor, vm.uiState.value.project!!.furniture.first { it.id == "furn-sofa" }.colorArgb)
        vm.redo()
        assertEquals(multiColor, vm.uiState.value.project!!.furniture.first { it.id == "furn-sofa" }.colorArgb)

        // Apply to all of this type (walls)
        val allWallsColor = 0xFF0F766EL
        vm.applyColorToAllOfType(SelectionTarget.WallTarget("w-top"), allWallsColor)
        assertTrue(vm.uiState.value.project!!.walls.all { it.colorArgb == allWallsColor })

        // Reset to default colour
        vm.selectSingleTarget(SelectionTarget.WallTarget("w-top"))
        vm.resetSelectedColorsToDefault()
        assertEquals(ArchitecturalPalette.WALL_SLATE, vm.uiState.value.project!!.walls.first { it.id == "w-top" }.colorArgb)

        // Recolour a door and verify 3D, Export, and Firestore round-trip match!
        val doorColor = 0xFFB45309L
        assertNull(vm.updateOpeningProperties("op-door", 900.0, 2100.0, 0.0, colorArgb = doorColor, updateColor = true))
        val finalProject = vm.uiState.value.project!!

        // 3D scene payload carries custom wall, room, door, furniture colors
        val scene3D = FloorPlan3DSceneGenerator.generatePayload(finalProject)
        val door3D = scene3D.doors.first { it.id == "op-door" }
        assertEquals("#B45309", door3D.colorHex)

        // Export PNG renders cleanly with plan's board background & figure colours
        val exportBmp = FloorPlanExportRenderer.renderPngBitmap(
            project = finalProject,
            options = ExportOptions(
                resolutionPreset = ExportResolutionPreset.CUSTOM,
                customWidthPx = 600,
                backgroundStyle = ExportBackgroundStyle.BOARD,
                showTitleBlock = false
            )
        )
        assertEquals(600, exportBmp.width)
        assertTrue(exportBmp.height > 0)
        // Corner pixel matches Blueprint board color (dark blue)
        val cornerPixel = exportBmp.getPixel(4, 4)
        assertTrue("Export corner should reflect Blueprint dark blue", Color.blue(cornerPixel) > Color.red(cornerPixel))

        // Shared plan Firestore mapper round-trip preserves board background + figure colours
        val cloudMap = FirestoreProjectMapper.toCreateMap(finalProject)
        val restored = FirestoreProjectMapper.fromMap(finalProject.id, cloudMap)
        assertEquals(BoardBackgroundPreset.BLUEPRINT, restored.settings.boardBackgroundPreset)
        assertEquals(doorColor, restored.openings.first { it.id == "op-door" }.colorArgb)
        assertEquals(allWallsColor, restored.walls.first { it.id == "w-right" }.colorArgb)
    }

    // =========================================================================
    // 3. PLANS LIST REDESIGN & THUMBNAILS AUDIT TESTS
    // =========================================================================

    @Test
    fun plansList_gridListPersistence_searchSort_actions_andThumbnailIntegrity() = runBlocking {
        // View mode toggle remembered
        prefs.setPlansViewMode(PlansViewMode.LIST)
        assertEquals(PlansViewMode.LIST, prefs.plansViewMode.first())
        prefs.setPlansViewMode(PlansViewMode.GRID)
        assertEquals(PlansViewMode.GRID, prefs.plansViewMode.first())

        // Create empty plan, normal plan, and large plan (120 walls)
        val emptyPlan = repository.createProject("Empty Studio", ProjectSettings())
        val normalPlan = buildSampleApartmentProject("plan-normal").copy(
            name = "Alpha Apartment",
            settings = ProjectSettings(
                boardBackgroundPreset = BoardBackgroundPreset.BLUEPRINT,
                boardBackgroundColorArgb = BoardBackgroundPreset.BLUEPRINT.defaultColorArgb
            )
        )
        repository.saveProject(normalPlan)

        val largeWalls = (0 until 120).map { i ->
            val x = (i % 12) * 1000.0
            val y = (i / 12) * 1000.0
            Wall(id = "lw-$i", startMm = PointMm(x, y), endMm = PointMm(x + 900.0, y))
        }
        val largePlan = Project(id = "plan-large", name = "Zebra Mega Office", walls = largeWalls)
        repository.saveProject(largePlan)

        // Thumbnails: empty plan vs real drawing vs large plan
        assertTrue(PlanThumbnailRenderer.isProjectEmpty(emptyPlan))
        assertFalse(PlanThumbnailRenderer.isProjectEmpty(normalPlan))
        assertFalse(PlanThumbnailRenderer.isProjectEmpty(largePlan))

        // BUG-THUMB-1: Rendering Grid size AND List size for same plan must NOT delete each other's disk files!
        val gridBmp = PlanThumbnailCache.getOrRender(context, normalPlan, 320, 220)
        val listBmp = PlanThumbnailCache.getOrRender(context, normalPlan, 128, 128)
        assertNotNull(gridBmp)
        assertNotNull(listBmp)
        val thumbDir = File(context.cacheDir, "plan_thumbnails")
        val filesForPlan = thumbDir.listFiles { f -> f.name.startsWith("plan-normal_") }.orEmpty()
        assertEquals(
            "Both Grid and List thumbnails for the same plan fingerprint should coexist on disk",
            2,
            filesForPlan.size
        )

        // Large plan thumbnail renders cleanly without crashing
        val largeBmp = PlanThumbnailCache.getOrRender(context, largePlan, 320, 220)
        assertNotNull(largeBmp)
        assertEquals(320, largeBmp.width)

        // HomeViewModel search, sort, rename, duplicate, trash, restore, permanent delete
        val homeVm = HomeViewModel(repository, prefs)
        val collectorJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            homeVm.filteredMyProjects.collect {}
        }
        try {
            suspend fun waitUntil(predicate: suspend () -> Boolean) {
                val deadline = System.currentTimeMillis() + 5_000L
                while (System.currentTimeMillis() < deadline) {
                    drainMain()
                    if (predicate()) return
                    delay(25)
                }
                drainMain()
            }

            waitUntil { homeVm.filteredMyProjects.value.size == 3 }

            homeVm.setSearchQuery("Alpha")
            waitUntil { homeVm.filteredMyProjects.value.size == 1 }
            assertEquals(1, homeVm.filteredMyProjects.value.size)

            homeVm.setSearchQuery("")
            homeVm.setSortOrder(PlansSortOrder.NAME)
            waitUntil {
                homeVm.filteredMyProjects.value.size == 3 &&
                    homeVm.filteredMyProjects.value.first().name == "Alpha Apartment"
            }
            assertEquals("Alpha Apartment", homeVm.filteredMyProjects.value.first().name)

            // Rename
            homeVm.renameProject(normalPlan.id, "Beta Apartment")
            waitUntil { repository.getProject(normalPlan.id)?.name == "Beta Apartment" }
            assertEquals("Beta Apartment", repository.getProject(normalPlan.id)?.name)

            // Duplicate
            homeVm.duplicateProject(normalPlan.id)
            waitUntil { repository.projects.first().size == 4 }
            assertEquals(4, repository.projects.first().size)

            // Move to Trash -> Restore -> Permanent Delete
            homeVm.moveToTrash(emptyPlan.id)
            waitUntil { repository.getProject(emptyPlan.id) == null }
            assertNull(repository.getProject(emptyPlan.id))
            homeVm.restoreFromTrash(emptyPlan.id)
            waitUntil { repository.getProject(emptyPlan.id) != null }
            assertNotNull(repository.getProject(emptyPlan.id))
            homeVm.moveToTrash(emptyPlan.id)
            waitUntil { repository.getProject(emptyPlan.id) == null }
            homeVm.permanentlyDelete(emptyPlan.id)
            waitUntil { db.projectDao().getProjectById(emptyPlan.id) == null }
            assertTrue(db.projectDao().getProjectById(emptyPlan.id) == null)
        } finally {
            collectorJob.cancel()
        }
    }

    // =========================================================================
    // 4. SAVING, SYNC, ACCOUNTS & STABILITY AUDIT TESTS
    // =========================================================================

    @Test
    fun saving_viewingPlanWithoutEdits_doesNotBumpUpdatedAtOrEnqueueSync() = runBlocking {
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(userA)
        val created = repository.createProject("Read Without Edit", ProjectSettings())
        val initialUpdatedAt = created.updatedAt
        db.syncQueueDao().clearAll()

        delay(20)
        val vm = EditorViewModel(created.id, repository, prefs)
        delay(80)
        drainMain()

        // User opens plan and leaves/pauses without making ANY edit (BUG-EDITOR-1)
        vm.flushSave()
        delay(100)

        val reloaded = repository.getProject(created.id)!!
        assertEquals(
            "Opening and closing a plan without edits must NOT bump updatedAt",
            initialUpdatedAt,
            reloaded.updatedAt
        )
        assertEquals(
            "Opening and closing a plan without edits must NOT enqueue a cloud sync write",
            0,
            db.syncQueueDao().getPendingCountForAccount(userA.uid)
        )
    }

    @Test
    fun saving_pendingCountIsScopedToActiveAccount_notOtherAccounts() = runBlocking {
        syncManager.reportConnectivityChanged(false)
        // Leftover queue item belonging to userB
        db.syncQueueDao().enqueue(
            SyncQueueEntity(
                projectId = "bobs-plan",
                action = SyncAction.UPSERT,
                accountUid = userB.uid
            )
        )
        syncManager.startForUser(userA)
        syncManager.reportConnectivityChanged(true)
        delay(120)

        // BUG-SYNC-4: userA has 0 pending items, so userA must show SYNCED, NOT SYNCING!
        assertEquals(
            "Active account should not be stuck in SYNCING due to another account's queue item",
            SyncIndicatorState.SYNCED,
            syncManager.syncStatus.value
        )
    }

    @Test
    fun saving_cachedEmptySnapshot_neverPrunesSyncedLocalAccountPlans() = runBlocking {
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(userA)
        val plan = repository.createProject("Synced Account Plan", ProjectSettings())
        // Simulate already synced (queue empty)
        db.syncQueueDao().clearAll()

        // Simulate a stale/cached empty snapshot arriving while offline or from local Firestore cache (BUG-SYNC-2)
        syncManager.handleRemoteSnapshotForTest(
            isOwnedStream = true,
            remoteProjects = emptyList(),
            isFromCache = true,
            user = userA
        )
        syncManager.handleRemoteSnapshotForTest(
            isOwnedStream = false,
            remoteProjects = emptyList(),
            isFromCache = true,
            user = userA
        )

        val stillThere = repository.getProject(plan.id)
        assertNotNull(
            "Cached empty snapshot must NEVER delete synced local account plans!",
            stillThere
        )
    }

    @Test
    fun saving_permanentFirestoreFailure_keepsSyncFailedState() = runBlocking {
        syncManager.reportConnectivityChanged(true)
        syncManager.startForUser(userA)
        syncManager.recordPermanentSyncFailureForTest("PERMISSION_DENIED: access denied")
        delay(60)
        assertEquals(
            "Permanent Firestore write failure must stay in SYNC_FAILED state",
            SyncIndicatorState.SYNC_FAILED,
            syncManager.syncStatus.value
        )
    }

    @Test
    fun saving_guestCreateReopen_mergeOnSignIn_twoDeviceConflict_switchAccountIsolation_killMidEdit() = runBlocking {
        // 1. Guest creates plan offline -> no sync queue entries
        val guestPlan = repository.createProject("Guest Sketch", ProjectSettings())
        assertEquals(ProjectStorageScope.GUEST, db.projectDao().getProjectById(guestPlan.id)?.storageScope)
        assertEquals(0, db.syncQueueDao().getAllOnce().size)

        // 2. Guest signs in as userA and merges plans without duplicates
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(userA)
        val migrated = repository.migrateGuestPlansToAccount(userA)
        assertEquals(1, migrated)
        val allUserA = repository.projects.first()
        assertEquals(1, allUserA.size)
        assertEquals(guestPlan.id, allUserA.first().id)

        // 3. Kill app mid-edit: edit wall -> immediately call onCleared before 450ms debounce finishes
        val vm = EditorViewModel(guestPlan.id, repository, prefs)
        delay(80)
        drainMain()
        vm.commitWallStroke(
            listOf(StrokePointMm(0.0, 0.0), StrokePointMm(3200.0, 0.0)),
            endpointSnapToleranceMm = 120.0
        )
        // Simulate process/activity teardown mid-debounce
        val onClearedMethod = androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared")
        onClearedMethod.isAccessible = true
        onClearedMethod.invoke(vm)
        delay(180)
        val recovered = repository.getProject(guestPlan.id)!!
        assertEquals("Killing editor mid-edit must not lose the drawn wall", 1, recovered.walls.size)

        // 4. Two devices editing the same plan -> conflict copy created instead of overwriting
        db.projectDao().updateLastSyncedRemoteUpdatedAt(guestPlan.id, 1000L)
        val remoteVersion = recovered.copy(
            updatedAt = 5000L,
            walls = listOf(Wall(id = "remote-wall", startMm = PointMm(0.0, 1000.0), endMm = PointMm(4000.0, 1000.0)))
        )
        syncManager.reconcileRemoteProjects(listOf(remoteVersion), userA)
        val afterConflict = repository.projects.first()
        assertEquals("Both remote version and local conflict copy must exist", 2, afterConflict.size)
        assertTrue(afterConflict.any { it.name.contains("conflict copy", ignoreCase = true) })

        // 5. Sign out userA and switch to userB -> userA's plans NEVER appear
        syncManager.stopForSignOut(clearAccountData = true)
        syncManager.startForUser(userB)
        val userBPlans = repository.projects.first()
        assertTrue("Previous account's plans must NEVER appear for the new account", userBPlans.isEmpty())
    }
}
