package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.firebase.FirestoreProjectMapper
import com.example.data.local.PlanSketchDatabase
import com.example.data.local.ProjectEntity
import com.example.data.sync.CloudSyncManager
import com.example.data.sync.ObjectConflictMerger
import com.example.export.ExportFileManager
import com.example.export.ExportOptions
import com.example.export.FloorPlanExportRenderer
import com.example.geometry.HeightValidationEngine
import com.example.model.DefaultHeightsMm
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.ThemeMode
import com.example.model.UnitSystem
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.theme.PlanSketchTheme
import com.example.ui.viewer3d.map3DHitToSelectionTarget
import com.example.viewer3d.FloorPlan3DSceneGenerator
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * Full check-up suite for real 3D heights, elevations, defaults, validation,
 * undo/redo, 3D scene cutouts/shapes/controls, legacy project migration, Firebase sync, and export.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h855dp")
class HeightsAnd3DCheckupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PlanSketchDatabase
    private lateinit var repository: ProjectRepository
    private lateinit var prefsRepository: AppPreferencesRepository
    private lateinit var syncManager: CloudSyncManager
    private lateinit var viewModelStore: ViewModelStore
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("AIzaSyTestFakeKeyForRobolectric123456")
                    .setProjectId("plansketch-heights-test")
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
        runBlocking {
            prefsRepository.setHintsDismissed(true)
        }
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        syncManager.close()
        db.close()
    }

    private fun createEditorVm(projectId: String, keySuffix: String = ""): EditorViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return EditorViewModel(projectId, repository, prefsRepository) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["vm_${projectId}_$keySuffix", EditorViewModel::class.java]
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    private suspend fun drainAutosave(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.saveStatus != com.example.ui.editor.SaveStatus.SAVED) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    private fun buildClosedRoomProject(id: String = "heights-room-plan"): Project {
        val poly = listOf(
            PointMm(0.0, 0.0),
            PointMm(4000.0, 0.0),
            PointMm(4000.0, 3500.0),
            PointMm(0.0, 3500.0)
        )
        return Project(
            id = id,
            name = "Heights Studio",
            settings = ProjectSettings(unitSystem = UnitSystem.CM, dimensionDecimals = 0),
            walls = listOf(
                Wall(id = "w_n", startMm = poly[0], endMm = poly[1], thicknessMm = 150.0, name = "North"),
                Wall(id = "w_e", startMm = poly[1], endMm = poly[2], thicknessMm = 150.0, name = "East"),
                Wall(id = "w_s", startMm = poly[2], endMm = poly[3], thicknessMm = 150.0, name = "South"),
                Wall(id = "w_w", startMm = poly[3], endMm = poly[0], thicknessMm = 150.0, name = "West")
            ),
            openings = listOf(
                WallOpening(id = "door_1", wallId = "w_s", kind = OpeningKind.DOOR, offsetAlongWallMm = 2000.0, widthMm = 900.0, heightMm = 2100.0, sillHeightMm = 0.0),
                WallOpening(id = "win_1", wallId = "w_n", kind = OpeningKind.WINDOW, offsetAlongWallMm = 2000.0, widthMm = 1200.0, heightMm = 1200.0, sillHeightMm = 900.0)
            ),
            rooms = listOf(
                PlanRoom(id = "room_1", name = "Living", polygonMm = poly, ceilingHeightMm = 2800.0)
            ),
            furniture = listOf(
                FurnitureItem(id = "bed_1", category = FurnitureCategory.BED, name = "Double Bed", centerMm = PointMm(1200.0, 1200.0)),
                FurnitureItem(id = "wall_cab_1", category = FurnitureCategory.WALL_CABINET, name = "Wall Cabinet", centerMm = PointMm(3000.0, 500.0)),
                FurnitureItem(id = "chair_1", category = FurnitureCategory.CHAIR, name = "Chair", centerMm = PointMm(2200.0, 2200.0))
            ),
            labels = listOf(PlanLabel(id = "lbl_1", text = "Entry", positionMm = PointMm(2000.0, 3000.0))),
            dimensions = listOf(DimensionLine(id = "dim_1", startMm = PointMm(0.0, 3800.0), endMm = PointMm(4000.0, 3800.0))),
            freehandNotes = listOf(FreehandNote(id = "note_1", pointsMm = listOf(StrokePointMm(500.0, 500.0), StrokePointMm(900.0, 700.0))))
        )
    }

    // 1. Old project opens without data loss and missing heights receive exact defaults
    @Test
    fun oldProjectJsonAndLegacyFirestoreDocOpenWithExactDefaultHeights(): Unit = runBlocking {
        // Raw pre-height JSON (missing ceilingHeightMm, wall heightMm, furniture heightMm/elevationMm, defaultHeights)
        val legacyJson = """
            {
              "id": "legacy-old-plan",
              "name": "Old Apartment 2024",
              "createdAt": 1700000000000,
              "updatedAt": 1700000001000,
              "settings": {
                "unitSystem": "CM",
                "dimensionDecimals": 0,
                "defaultWallThicknessMm": 150.0,
                "defaultWallHeightMm": 2700.0
              },
              "walls": [
                {"id": "lw1", "startMm": {"x": 0.0, "y": 0.0}, "endMm": {"x": 4000.0, "y": 0.0}, "thicknessMm": 150.0}
              ],
              "openings": [
                {"id": "ld1", "wallId": "lw1", "kind": "DOOR", "offsetAlongWallMm": 1000.0, "widthMm": 900.0, "heightMm": 2100.0, "sillHeightMm": 0.0},
                {"id": "lw_win", "wallId": "lw1", "kind": "WINDOW", "offsetAlongWallMm": 2800.0, "widthMm": 1200.0, "heightMm": 1200.0, "sillHeightMm": 900.0}
              ],
              "rooms": [
                {"id": "lr1", "name": "Old Living", "polygonMm": [{"x":0.0,"y":0.0},{"x":4000.0,"y":0.0},{"x":4000.0,"y":3000.0},{"x":0.0,"y":3000.0}]}
              ],
              "furniture": [
                {"id": "lf_bed", "category": "BED", "name": "Old Bed", "centerMm": {"x": 1000.0, "y": 1000.0}},
                {"id": "lf_sofa", "category": "SOFA", "name": "Old Sofa", "centerMm": {"x": 2000.0, "y": 1500.0}},
                {"id": "lf_ward", "category": "WARDROBE", "name": "Old Wardrobe", "centerMm": {"x": 3200.0, "y": 800.0}},
                {"id": "lf_kit", "category": "KITCHEN_UNIT", "name": "Old Counter", "centerMm": {"x": 800.0, "y": 2500.0}}
              ]
            }
        """.trimIndent()

        db.projectDao().upsertProject(
            ProjectEntity(
                id = "legacy-old-plan",
                name = "Old Apartment 2024",
                createdAt = 1700000000000L,
                updatedAt = 1700000001000L,
                payloadJson = legacyJson
            )
        )

        val loaded = repository.getProject("legacy-old-plan")
        assertNotNull(loaded)
        loaded!!
        assertEquals("Old Apartment 2024", loaded.name)
        assertEquals(2800.0, loaded.rooms.first().ceilingHeightMm, 0.01)
        assertNull(loaded.walls.first().heightMm)
        assertEquals(550.0, loaded.furniture.first { it.id == "lf_bed" }.heightMm, 0.01)
        assertEquals(0.0, loaded.furniture.first { it.id == "lf_bed" }.elevationMm, 0.01)
        assertEquals(850.0, loaded.furniture.first { it.id == "lf_sofa" }.heightMm, 0.01)
        assertEquals(2200.0, loaded.furniture.first { it.id == "lf_ward" }.heightMm, 0.01)
        assertEquals(900.0, loaded.furniture.first { it.id == "lf_kit" }.heightMm, 0.01)

        // Verify all required Defaults in DefaultHeightsMm
        val d = DefaultHeightsMm()
        assertEquals(2800.0, d.ceilingHeightMm, 0.01)
        assertEquals(2100.0, d.doorHeightMm, 0.01)
        assertEquals(0.0, d.doorElevationMm, 0.01)
        assertEquals(1200.0, d.windowHeightMm, 0.01)
        assertEquals(900.0, d.windowElevationMm, 0.01)
        assertEquals(550.0, d.bedHeightMm, 0.01)
        assertEquals(850.0, d.sofaHeightMm, 0.01)
        assertEquals(750.0, d.diningTableHeightMm, 0.01)
        assertEquals(900.0, d.chairHeightMm, 0.01)
        assertEquals(2200.0, d.wardrobeHeightMm, 0.01)
        assertEquals(900.0, d.kitchenBaseHeightMm, 0.01)
        assertEquals(700.0, d.wallCabinetHeightMm, 0.01)
        assertEquals(1450.0, d.wallCabinetElevationMm, 0.01)

        // Legacy Firestore doc missing height fields also decodes cleanly with defaults
        val legacyFirestoreDoc: Map<String, Any?> = mapOf(
            "id" to "fs-legacy",
            "name" to "Legacy Shared Plan",
            "ownerId" to "owner_1",
            "settings" to mapOf("unitSystem" to "CM", "defaultWallHeightMm" to 2800.0),
            "rooms" to listOf(
                mapOf(
                    "id" to "r1",
                    "name" to "Hall",
                    "polygonMm" to listOf(
                        mapOf("x" to 0.0, "y" to 0.0),
                        mapOf("x" to 3000.0, "y" to 0.0),
                        mapOf("x" to 3000.0, "y" to 3000.0)
                    )
                )
            ),
            "furniture" to listOf(
                mapOf("id" to "f1", "category" to "WALL_CABINET", "name" to "Upper", "centerMm" to mapOf("x" to 500.0, "y" to 500.0))
            )
        )
        val decodedFs = FirestoreProjectMapper.fromMap("fs-legacy", legacyFirestoreDoc)
        assertEquals(2800.0, decodedFs.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(700.0, decodedFs.furniture.first().heightMm, 0.01)
        assertEquals(1450.0, decodedFs.furniture.first().elevationMm, 0.01)
    }

    // 2. New room, changing room ceiling height, wall override (half wall), and window custom elevation in 3D
    @Test
    fun newRoomCeilingHeightHalfWallAndCustomWindowElevationDrive3DScene(): Unit = runBlocking {
        val project = buildClosedRoomProject("heights-3d-check")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "3d")
        awaitVmLoaded(vm)

        // Change room ceiling height from 280 cm -> 320 cm (3200 mm)
        assertNull(vm.updateRoomProperties("room_1", "Living", project.rooms.first().colorArgb, ceilingHeightMm = 3200.0))
        // Override East wall as a 110 cm (1100 mm) half wall
        val eastWall = vm.uiState.value.project!!.walls.first { it.id == "w_e" }
        assertNull(
            vm.updateWallProperties(
                wallId = "w_e",
                name = eastWall.name,
                exactLengthMm = eastWall.lengthMm,
                thicknessMm = eastWall.thicknessMm,
                colorArgb = eastWall.colorArgb,
                heightMm = 1100.0,
                updateHeight = true
            )
        )
        // Set window to custom elevation 115 cm (1150 mm) & height 130 cm (1300 mm) -> top = 2450 <= 3200
        assertNull(vm.updateOpeningProperties("win_1", widthMm = 1400.0, heightMm = 1300.0, sillHeightMm = 1150.0))

        val updated = vm.uiState.value.project!!
        val payload = FloorPlan3DSceneGenerator.generatePayload(updated)

        // Room slab carries 3.20 m ceiling height & formatted height label
        val room3D = payload.rooms.first { it.id == "room_1" }
        assertEquals(3.20, room3D.ceilingHeightM, 0.001)
        assertTrue(room3D.heightLabel.contains("320"))

        // Non-overridden North/West walls automatically follow the 3.20 m room ceiling!
        val westBlocks = payload.wallBlocks.filter { it.wallId == "w_w" }
        assertEquals(1, westBlocks.size)
        assertEquals(3.20, westBlocks.first().heightM, 0.001)
        assertEquals(3.20, westBlocks.first().wallTotalHeightM, 0.001)

        // Overridden East half-wall stays at 1.10 m!
        val eastBlocks = payload.wallBlocks.filter { it.wallId == "w_e" }
        assertEquals(1, eastBlocks.size)
        assertEquals(1.10, eastBlocks.first().heightM, 0.001)

        // Window on North wall cuts spandrel (0..1.15m) + lintel (2.45..3.20m) accurately
        val win3D = payload.windows.first { it.id == "win_1" }
        assertEquals(1.40, win3D.widthM, 0.001)
        assertEquals(1.30, win3D.heightM, 0.001)
        assertEquals(1.15, win3D.sillM, 0.001)
        assertTrue(win3D.heightLabel.contains("130") && win3D.heightLabel.contains("115"))
        val northBlocks = payload.wallBlocks.filter { it.wallId == "w_n" }
        // Left pier + right pier + spandrel + lintel = 4 blocks
        assertEquals(4, northBlocks.size)
        assertTrue("Spandrel height should be 1.15m", northBlocks.any { kotlin.math.abs(it.heightM - 1.15) < 0.01 })
        assertTrue("Lintel height should be 0.75m (3.20 - 2.45)", northBlocks.any { kotlin.math.abs(it.heightM - 0.75) < 0.01 })

        // Wall cabinet floats at 1.45 m elevation with 0.70 m height; chair is 0.90 m @ 0 m
        val cab3D = payload.furniture.first { it.id == "wall_cab_1" }
        assertEquals(0.70, cab3D.heightM, 0.001)
        assertEquals(1.45, cab3D.elevationM, 0.001)
        assertTrue(cab3D.heightLabel.contains("70") && cab3D.heightLabel.contains("145"))
        val chair3D = payload.furniture.first { it.id == "chair_1" }
        assertEquals(0.90, chair3D.heightM, 0.001)
        assertEquals(0.0, chair3D.elevationM, 0.001)

        drainAutosave(vm)
    }

    // 3. Validation rules (zero/negative blocked, 0 elevation allowed, elev + height > ceiling blocked) + Undo/Redo
    @Test
    fun validationRulesAndUndoRedoCoverEveryHeightChange(): Unit = runBlocking {
        val project = buildClosedRoomProject("heights-validation-undo")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "val")
        awaitVmLoaded(vm)

        // Zero or negative height blocked
        assertNotNull(vm.updateFurnitureProperties("bed_1", "Bed", 1600.0, 2000.0, 0f, 0xFF000000, heightMm = 0.0, elevationMm = 0.0))
        assertNotNull(vm.updateFurnitureProperties("bed_1", "Bed", 1600.0, 2000.0, 0f, 0xFF000000, heightMm = -100.0, elevationMm = 0.0))
        // Negative elevation blocked
        assertNotNull(vm.updateFurnitureProperties("bed_1", "Bed", 1600.0, 2000.0, 0f, 0xFF000000, heightMm = 550.0, elevationMm = -10.0))
        // Elevation + Height > Room Ceiling (2800 mm) blocked with clear message
        val exceedErr = vm.updateFurnitureProperties("wall_cab_1", "Wall Cabinet", 800.0, 350.0, 0f, 0xFF000000, heightMm = 1000.0, elevationMm = 2000.0)
        assertNotNull(exceedErr)
        assertTrue("Error message should mention ceiling", exceedErr!!.contains("ceiling", ignoreCase = true))

        // Opening exceeding wall height blocked
        val winErr = vm.updateOpeningProperties("win_1", widthMm = 1200.0, heightMm = 1500.0, sillHeightMm = 1500.0)
        assertNotNull(winErr)

        // Lowering room ceiling below existing window top (900 + 1200 = 2100 mm) blocked
        val lowCeilErr = vm.updateRoomProperties("room_1", "Living", project.rooms.first().colorArgb, ceilingHeightMm = 2000.0)
        assertNotNull(lowCeilErr)

        // Valid height & elevation edits (including 0 elevation) succeed and support Undo/Redo
        assertNull(vm.updateFurnitureProperties("wall_cab_1", "Wall Cabinet", 800.0, 350.0, 0f, 0xFF000000, heightMm = 800.0, elevationMm = 1500.0))
        assertEquals(800.0, vm.uiState.value.project!!.furniture.first { it.id == "wall_cab_1" }.heightMm, 0.01)
        assertEquals(1500.0, vm.uiState.value.project!!.furniture.first { it.id == "wall_cab_1" }.elevationMm, 0.01)

        // Room ceiling height change + Undo/Redo
        assertNull(vm.updateRoomProperties("room_1", "Living", project.rooms.first().colorArgb, ceilingHeightMm = 3100.0))
        assertEquals(3100.0, vm.uiState.value.project!!.rooms.first { it.id == "room_1" }.ceilingHeightMm, 0.01)

        vm.undo()
        assertEquals(2800.0, vm.uiState.value.project!!.rooms.first { it.id == "room_1" }.ceilingHeightMm, 0.01)
        vm.undo()
        assertEquals(700.0, vm.uiState.value.project!!.furniture.first { it.id == "wall_cab_1" }.heightMm, 0.01)
        assertEquals(1450.0, vm.uiState.value.project!!.furniture.first { it.id == "wall_cab_1" }.elevationMm, 0.01)

        vm.redo()
        assertEquals(800.0, vm.uiState.value.project!!.furniture.first { it.id == "wall_cab_1" }.heightMm, 0.01)
        vm.redo()
        assertEquals(3100.0, vm.uiState.value.project!!.rooms.first { it.id == "room_1" }.ceilingHeightMm, 0.01)

        drainAutosave(vm)
    }

    // 4. Settings "Default heights": new items only unless "Apply to existing" is tapped (and undoable)
    @Test
    fun defaultHeightsAffectNewItemsOnlyUntilApplyToExisting(): Unit = runBlocking {
        val project = buildClosedRoomProject("heights-defaults-apply")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "def")
        awaitVmLoaded(vm)

        val customDefaults = project.settings.defaultHeights.copy(
            ceilingHeightMm = 3000.0,
            bedHeightMm = 650.0,
            windowElevationMm = 1000.0,
            wallCabinetElevationMm = 1550.0
        )
        vm.updateProjectSettings { it.copy(defaultWallHeightMm = 3000.0, defaultHeights = customDefaults) }

        // Existing items stay unchanged!
        assertEquals(2800.0, vm.uiState.value.project!!.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(550.0, vm.uiState.value.project!!.furniture.first { it.id == "bed_1" }.heightMm, 0.01)
        assertEquals(900.0, vm.uiState.value.project!!.openings.first { it.id == "win_1" }.sillHeightMm, 0.01)

        // New furniture placed gets the new default height (650 mm)!
        vm.placeFurniture(FurnitureCategory.BED, PointMm(2000.0, 2000.0))
        val newBed = vm.uiState.value.project!!.furniture.last()
        assertEquals(650.0, newBed.heightMm, 0.01)

        // Tapping "Apply to existing" updates existing room ceiling, window elevation, bed height, wall cabinet elevation
        vm.applyDefaultHeightsToExisting()
        val applied = vm.uiState.value.project!!
        assertEquals(3000.0, applied.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(650.0, applied.furniture.first { it.id == "bed_1" }.heightMm, 0.01)
        assertEquals(1000.0, applied.openings.first { it.id == "win_1" }.sillHeightMm, 0.01)
        assertEquals(1550.0, applied.furniture.first { it.id == "wall_cab_1" }.elevationMm, 0.01)

        // Undo reverts "Apply to existing" cleanly
        vm.undo()
        assertEquals(2800.0, vm.uiState.value.project!!.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(550.0, vm.uiState.value.project!!.furniture.first { it.id == "bed_1" }.heightMm, 0.01)

        drainAutosave(vm)
    }

    // 5. Firebase Sync & Sharing round-trip + conflict merge preserves all heights & elevations
    @Test
    fun firebaseSyncAndSharingPreserveHeightsAndRespectRulesLimit(): Unit = runBlocking {
        val original = buildClosedRoomProject("heights-sync-plan").copy(
            ownerId = "owner_uid",
            ownerEmail = "owner@example.com",
            walls = buildClosedRoomProject().walls.map {
                if (it.id == "w_e") it.copy(heightMm = 1150.0) else it
            },
            rooms = buildClosedRoomProject().rooms.map { it.copy(ceilingHeightMm = 3150.0) },
            furniture = buildClosedRoomProject().furniture.map {
                if (it.id == "wall_cab_1") it.copy(heightMm = 750.0, elevationMm = 1520.0) else it
            },
            settings = ProjectSettings(
                unitSystem = UnitSystem.CM,
                defaultWallHeightMm = 3150.0,
                defaultHeights = DefaultHeightsMm(ceilingHeightMm = 3150.0, wallCabinetElevationMm = 1520.0)
            )
        )

        val firestoreMap = FirestoreProjectMapper.toCreateMap(original)
        // Verify firestore.rules constraint: settings.size() <= 20
        val settingsMap = firestoreMap["settings"] as Map<*, *>
        assertTrue("Firestore settings map size (${settingsMap.size}) must be <= 20", settingsMap.size <= 20)

        val roundTripped = FirestoreProjectMapper.fromMap(original.id, firestoreMap)
        assertEquals(3150.0, roundTripped.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(1150.0, roundTripped.walls.first { it.id == "w_e" }.heightMm!!, 0.01)
        assertNull(roundTripped.walls.first { it.id == "w_n" }.heightMm)
        assertEquals(750.0, roundTripped.furniture.first { it.id == "wall_cab_1" }.heightMm, 0.01)
        assertEquals(1520.0, roundTripped.furniture.first { it.id == "wall_cab_1" }.elevationMm, 0.01)
        assertEquals(3150.0, roundTripped.settings.defaultHeights.ceilingHeightMm, 0.01)
        assertEquals(1520.0, roundTripped.settings.defaultHeights.wallCabinetElevationMm, 0.01)

        // Concurrent collaboration merge: user A edits room ceiling, user B edits wall cabinet elevation
        val base = buildClosedRoomProject("merge-plan")
        val baseTs = maxOf(base.updatedAt, base.rooms.first().updatedAtMs, base.furniture.first().updatedAtMs)
        val localRaw = base.copy(rooms = base.rooms.map { it.copy(ceilingHeightMm = 3300.0) })
        val localEdit = ObjectConflictMerger.stampModifiedObjects(base, localRaw, nowMs = baseTs + 1000L)
        val remoteRaw = base.copy(furniture = base.furniture.map {
            if (it.id == "wall_cab_1") it.copy(elevationMm = 1600.0) else it
        })
        val remoteEdit = ObjectConflictMerger.stampModifiedObjects(base, remoteRaw, nowMs = baseTs + 2000L)
        val merged = ObjectConflictMerger.mergeProjects(localEdit, remoteEdit)
        assertEquals(3300.0, merged.rooms.first().ceilingHeightMm, 0.01)
        assertEquals(1600.0, merged.furniture.first { it.id == "wall_cab_1" }.elevationMm, 0.01)
    }

    // 6. UI Check-Up: Compact properties +/- stepper, inline validation error, 3D controls, tap-to-edit & HD export
    @Test
    fun uiEditingSteppersValidationAnd3DControlsWorkEndToEnd(): Unit = runBlocking {
        val project = buildClosedRoomProject("heights-ui-plan")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "ui")
        awaitVmLoaded(vm)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(411.dp, 855.dp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Open Room properties, use '+' stepper on Ceiling height (280 -> 285 cm), Apply
        vm.openOptionsPanelForTarget(SelectionTarget.RoomTarget("room_1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("room_ceiling_input_plus").performScrollTo().performClick()
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(2850.0, vm.uiState.value.project!!.rooms.first().ceilingHeightMm, 0.1)

        // Open Furniture (Wall Cabinet), enter invalid elevation + height > ceiling -> shows clear error banner
        vm.openOptionsPanelForTarget(SelectionTarget.FurnitureTarget("wall_cab_1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("furniture_elevation_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("furniture_elevation_input").performTextInput("250") // 250 + 70 = 320 > 285 cm
        composeRule.onNodeWithTag("options_apply_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("options_validation_error").assertIsDisplayed()
        composeRule.onNodeWithTag("options_validation_error").assertTextContains("ceiling", substring = true, ignoreCase = true)

        // Switch to 3D mode -> verify Reset, Eye 160 cm, Top, Heights toggle, and HD PNG export button exist
        vm.closeOptionsPanel()
        vm.set3DMode(true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("preset_3d_top").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("preset_3d_walkthrough").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("viewer3d_reset_camera").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("toggle_3d_height_labels").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("export_3d_hd_png_button").performScrollTo().assertIsDisplayed()

        // Verify 3D bridge hit mapping & opening properties directly in 3D mode
        val tappedWindow = map3DHitToSelectionTarget("opening", "win_1")
        assertEquals(SelectionTarget.OpeningTarget("win_1"), tappedWindow)
        vm.openOptionsPanelForTarget(tappedWindow!!)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("element_options_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("opening_sill_input").performScrollTo().assertIsDisplayed()

        // Verify 2D export renders new CHAIR and WALL_CABINET cleanly, and 3D/2D HD PNG share export writes valid file
        val baos = java.io.ByteArrayOutputStream()
        FloorPlanExportRenderer.writePng(
            project = vm.uiState.value.project!!,
            options = ExportOptions(),
            output = baos
        )
        val pngBytes = baos.toByteArray()
        assertTrue("Rendered PNG must be non-empty", pngBytes.size > 100)
        val sharedFileRes = ExportFileManager.exportPngBytesForSharing(context, project.name, pngBytes)
        assertTrue("3D/2D HD PNG export must produce a valid share file", sharedFileRes.isSuccess)
        val shareFile = sharedFileRes.getOrThrow()
        assertEquals("image/png", shareFile.mimeType)
        assertTrue(shareFile.fileName.endsWith(".png"))

        drainAutosave(vm)
    }
}
