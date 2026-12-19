package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Looper
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import com.example.export.ExportBackgroundStyle
import com.example.export.ExportOptions
import com.example.export.ExportResolutionPreset
import com.example.export.FloorPlanExportRenderer
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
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
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.theme.BoardBackgroundEngine
import com.example.ui.theme.PlanSketchTheme
import com.example.viewer3d.FloorPlan3DSceneGenerator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
import org.robolectric.annotation.GraphicsMode
import com.example.model.Room as PlanRoom
import com.example.ui.editor.SaveStatus

/**
 * Full check-up suite for PlanSketch colour options:
 * - Board backgrounds (6 presets + Custom HEX + adaptive grid/text contrast)
 * - Figure colours (every element type, toolbar drawing colour + recent colours, HEX, fill opacity,
 *   apply to all of type, reset to default, multi-select recolouring)
 * - 3D view colour consistency
 * - Undo/redo across all colour & board background changes
 * - Legacy project compatibility
 * - Firebase sharing/sync serialization
 * - HD export preserving board background & offering White (Print)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h855dp")
class ColorOptionsCheckupTest {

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
                    .setProjectId("plansketch-colors-test")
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

    private fun awaitLoaded(vm: EditorViewModel): Project = runBlocking {
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15)
            }
        }
        vm.uiState.value.project!!
    }

    private fun awaitSaved(vm: EditorViewModel) = runBlocking {
        withTimeout(5_000L) {
            while (vm.uiState.value.saveStatus != SaveStatus.SAVED) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15)
            }
        }
    }

    private fun buildRichSampleProject(id: String = "color-plan-1"): Project {
        val wall1 = Wall(
            id = "w1",
            name = "North Wall",
            startMm = PointMm(0.0, 0.0),
            endMm = PointMm(4000.0, 0.0),
            thicknessMm = 150.0,
            colorArgb = ArchitecturalPalette.WALL_SLATE
        )
        val wall2 = Wall(
            id = "w2",
            name = "East Wall",
            startMm = PointMm(4000.0, 0.0),
            endMm = PointMm(4000.0, 3000.0),
            thicknessMm = 150.0,
            colorArgb = ArchitecturalPalette.WALL_SLATE
        )
        val wall3 = Wall(
            id = "w3",
            name = "South Wall",
            startMm = PointMm(4000.0, 3000.0),
            endMm = PointMm(0.0, 3000.0),
            thicknessMm = 150.0,
            colorArgb = ArchitecturalPalette.WALL_SLATE
        )
        val wall4 = Wall(
            id = "w4",
            name = "West Wall",
            startMm = PointMm(0.0, 3000.0),
            endMm = PointMm(0.0, 0.0),
            thicknessMm = 150.0,
            colorArgb = ArchitecturalPalette.WALL_SLATE
        )
        val door1 = WallOpening(
            id = "d1",
            wallId = "w1",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1200.0,
            widthMm = 900.0,
            heightMm = 2100.0,
            sillHeightMm = 0.0
        )
        val door2 = WallOpening(
            id = "d2",
            wallId = "w3",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 2000.0,
            widthMm = 900.0,
            heightMm = 2100.0,
            sillHeightMm = 0.0
        )
        val win1 = WallOpening(
            id = "win1",
            wallId = "w2",
            kind = OpeningKind.WINDOW,
            offsetAlongWallMm = 1500.0,
            widthMm = 1200.0,
            heightMm = 1200.0,
            sillHeightMm = 900.0
        )
        val room1 = PlanRoom(
            id = "r1",
            name = "Living Room",
            polygonMm = listOf(
                PointMm(0.0, 0.0),
                PointMm(4000.0, 0.0),
                PointMm(4000.0, 3000.0),
                PointMm(0.0, 3000.0)
            ),
            colorArgb = ArchitecturalPalette.FLOOR_OAK
        )
        val bed = FurnitureItem(
            id = "f1",
            category = FurnitureCategory.BED,
            name = "Double Bed",
            centerMm = PointMm(1500.0, 1500.0),
            widthMm = 1600.0,
            depthMm = 2000.0
        )
        val sofa = FurnitureItem(
            id = "f2",
            category = FurnitureCategory.SOFA,
            name = "Sofa",
            centerMm = PointMm(3000.0, 2000.0),
            widthMm = 1800.0,
            depthMm = 900.0
        )
        val label = PlanLabel(
            id = "lbl1",
            text = "Entrance",
            positionMm = PointMm(1200.0, 500.0)
        )
        val dim = DimensionLine(
            id = "dim1",
            startMm = PointMm(0.0, -400.0),
            endMm = PointMm(4000.0, -400.0)
        )
        val note = FreehandNote(
            id = "note1",
            pointsMm = listOf(
                StrokePointMm(400.0, 2400.0),
                StrokePointMm(900.0, 2600.0),
                StrokePointMm(1300.0, 2500.0)
            )
        )
        return Project(
            id = id,
            name = "Colour Test Home",
            settings = ProjectSettings(),
            walls = listOf(wall1, wall2, wall3, wall4),
            openings = listOf(door1, door2, win1),
            rooms = listOf(room1),
            furniture = listOf(bed, sofa),
            labels = listOf(label),
            dimensions = listOf(dim),
            freehandNotes = listOf(note)
        )
    }

    @Test
    fun checkup1_allBoardBackgrounds_andAdaptiveReadability() = runBlocking {
        // Test all 6 built-in presets + light and dark Custom HEX
        val testCases = listOf(
            BoardBackgroundPreset.WHITE to 0xFFFFFFFFL,
            BoardBackgroundPreset.CREAM to 0xFFFAF6EEL,
            BoardBackgroundPreset.LIGHT_GREY to 0xFFECEFF1L,
            BoardBackgroundPreset.MINT to 0xFFEFF7F5L,
            BoardBackgroundPreset.DARK to 0xFF121B1AL,
            BoardBackgroundPreset.BLUEPRINT to 0xFF0A2A54L,
            BoardBackgroundPreset.CUSTOM to 0xFF1A103CL, // Deep Indigo custom
            BoardBackgroundPreset.CUSTOM to 0xFFFFF3C4L  // Warm Pastel Yellow custom
        )

        testCases.forEach { (preset, expectedBg) ->
            val settings = ProjectSettings(
                boardBackgroundPreset = preset,
                boardBackgroundColorArgb = expectedBg
            )
            assertEquals(expectedBg, settings.resolvedBoardBackgroundArgb())
            val resolved = BoardBackgroundEngine.resolveCanvasColors(settings)
            assertEquals(expectedBg.toInt(), resolved.canvasBackground.toArgb())

            // WCAG AA readability (>= 4.5:1) for room labels, scale bar, and dimension badges
            val roomContrast = BoardBackgroundEngine.contrastRatio(
                resolved.roomLabelText.toArgb().toLong() and 0xFFFFFFFFL,
                expectedBg
            )
            assertTrue(
                "Room label contrast on ${preset.displayName} (${ArchitecturalPalette.formatHex(expectedBg)}) was $roomContrast",
                roomContrast >= 4.5
            )

            val scaleContrast = BoardBackgroundEngine.contrastRatio(
                resolved.scaleBarColor.toArgb().toLong() and 0xFFFFFFFFL,
                expectedBg
            )
            assertTrue(
                "Scale bar contrast on ${preset.displayName} was $scaleContrast",
                scaleContrast >= 4.5
            )

            val dimBadgeContrast = BoardBackgroundEngine.contrastRatio(
                resolved.dimensionBadgeText.toArgb().toLong() and 0xFFFFFFFFL,
                ArchitecturalPalette.opaqueOf(resolved.dimensionBadgeBg.toArgb().toLong() and 0xFFFFFFFFL)
            )
            assertTrue(
                "Dimension badge contrast on ${preset.displayName} was $dimBadgeContrast",
                dimBadgeContrast >= 4.5
            )

            // Blueprint must have dark blue background and crisp white default lines
            if (preset == BoardBackgroundPreset.BLUEPRINT) {
                assertEquals(0xFF0A2A54L, expectedBg)
                assertEquals(0xFFFFFFFF.toInt(), resolved.defaultWallOnCanvas.toArgb())
            }

            // Adaptive text over opaque dark room fill on light board and light fill on dark board
            val textOverNavyFill = BoardBackgroundEngine.readableTextOverFill(
                fillColorArgb = 0xFF1E3A8AL,
                fillAlpha = 0.90f,
                boardBgColor = ComposeColor(expectedBg),
                defaultTextColor = resolved.roomLabelText
            )
            val navyContrast = BoardBackgroundEngine.contrastRatio(
                textOverNavyFill.toArgb().toLong() and 0xFFFFFFFFL,
                BoardBackgroundEngine.blendArgb(expectedBg, 0xFF1E3A8AL, 0.90)
            )
            assertTrue("Expected readable contrast over navy fill, got $navyContrast", navyContrast >= 4.2)

            val textOverLightCreamFill = BoardBackgroundEngine.readableTextOverFill(
                fillColorArgb = 0xFFFEF3C7L,
                fillAlpha = 0.90f,
                boardBgColor = ComposeColor(expectedBg),
                defaultTextColor = resolved.roomLabelText
            )
            val creamContrast = BoardBackgroundEngine.contrastRatio(
                textOverLightCreamFill.toArgb().toLong() and 0xFFFFFFFFL,
                BoardBackgroundEngine.blendArgb(expectedBg, 0xFFFEF3C7L, 0.90)
            )
            assertTrue("Expected readable contrast over cream fill, got $creamContrast", creamContrast >= 4.2)
        }

        // Per-project persistence check
        val project = buildRichSampleProject("bg-persist-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "bg")
        awaitLoaded(vm)

        vm.setBoardBackground(BoardBackgroundPreset.BLUEPRINT)
        assertEquals(BoardBackgroundPreset.BLUEPRINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)
        vm.flushSave()
        awaitSaved(vm)

        val reloaded = repository.getProject(project.id)!!
        assertEquals(BoardBackgroundPreset.BLUEPRINT, reloaded.settings.boardBackgroundPreset)
        assertEquals(0xFF0A2A54L, reloaded.settings.resolvedBoardBackgroundArgb())

        // Custom HEX background saved per project
        val customPurple = ArchitecturalPalette.parseHex("#2D1B4E")!!
        vm.setBoardBackground(BoardBackgroundPreset.CUSTOM, customPurple)
        vm.flushSave()
        awaitSaved(vm)
        val reloadedCustom = repository.getProject(project.id)!!
        assertEquals(BoardBackgroundPreset.CUSTOM, reloadedCustom.settings.boardBackgroundPreset)
        assertEquals(customPurple, reloadedCustom.settings.resolvedBoardBackgroundArgb())
    }

    @Test
    fun checkup2_recolorSingleFigures_hexOpacityApplyAllAndReset() = runBlocking {
        // Verify HEX parser formats
        assertEquals(0xFFE11D48L, ArchitecturalPalette.parseHex("#E11D48"))
        assertEquals(0xFF0B6E66L, ArchitecturalPalette.parseHex("0b6e66"))
        assertEquals(0xFF3388FFL, ArchitecturalPalette.parseHex("#38F"))
        assertNull(ArchitecturalPalette.parseHex("not-a-hex"))

        val project = buildRichSampleProject("single-recolor-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "single")
        awaitLoaded(vm)

        val crimson = 0xFFDC2626L
        val forest = 0xFF15803DL
        val royalBlue = 0xFF1D4ED8L
        val amber = 0xFFD97706L
        val purple = 0xFF7C3AEDL

        // 1. Recolour single wall, then apply to all walls
        assertNull(vm.updateWallProperties("w1", "North Wall", 4000.0, 150.0, crimson))
        assertEquals(crimson, vm.uiState.value.project!!.walls.first { it.id == "w1" }.colorArgb)
        assertEquals(ArchitecturalPalette.WALL_SLATE, vm.uiState.value.project!!.walls.first { it.id == "w2" }.colorArgb)

        vm.applyColorToAllOfType(SelectionTarget.WallTarget("w1"), crimson)
        assertTrue(vm.uiState.value.project!!.walls.all { it.colorArgb == crimson })

        // 2. Recolour single door, apply to all doors -> windows must remain unaffected
        assertNull(vm.updateOpeningProperties("d1", 900.0, 2100.0, 0.0, colorArgb = amber, updateColor = true))
        assertEquals(amber, vm.uiState.value.project!!.openings.first { it.id == "d1" }.colorArgb)
        assertNull(vm.uiState.value.project!!.openings.first { it.id == "d2" }.colorArgb)
        vm.applyColorToAllOfType(SelectionTarget.OpeningTarget("d1"), amber)
        assertTrue(vm.uiState.value.project!!.openings.filter { it.kind == OpeningKind.DOOR }.all { it.colorArgb == amber })
        assertNull(vm.uiState.value.project!!.openings.first { it.id == "win1" }.colorArgb)

        // 3. Recolour window independently
        assertNull(vm.updateOpeningProperties("win1", 1200.0, 1200.0, 900.0, colorArgb = royalBlue, updateColor = true))
        assertEquals(royalBlue, vm.uiState.value.project!!.openings.first { it.id == "win1" }.colorArgb)

        // 4. Recolour room floor fill with custom opacity (0.65f)
        val roomGreen65 = ArchitecturalPalette.withOpacity(forest, 0.65f)
        assertNull(vm.updateRoomProperties("r1", "Living Room", roomGreen65, 2800.0))
        val updatedRoom = vm.uiState.value.project!!.rooms.first { it.id == "r1" }
        assertEquals(roomGreen65, updatedRoom.colorArgb)
        assertEquals(0.65f, ArchitecturalPalette.opacityOf(updatedRoom.colorArgb), 0.02f)

        // 5. Recolour furniture with fill opacity (0.55f) and apply to all furniture
        assertNull(vm.updateFurnitureProperties("f1", "Double Bed", 1600.0, 2000.0, 0f, purple, 550.0, 0.0, fillOpacity = 0.55f))
        assertEquals(purple, vm.uiState.value.project!!.furniture.first { it.id == "f1" }.colorArgb)
        assertEquals(0.55f, vm.uiState.value.project!!.furniture.first { it.id == "f1" }.fillOpacity, 0.01f)
        vm.applyColorToAllOfType(SelectionTarget.FurnitureTarget("f1"), purple, fillOpacity = 0.55f)
        assertTrue(vm.uiState.value.project!!.furniture.all { it.colorArgb == purple && it.fillOpacity == 0.55f })

        // 6. Recolour label, dimension, and freehand note
        assertNull(vm.updateLabelProperties("lbl1", "Entrance", crimson, 200.0, 0.0))
        assertNull(vm.updateDimensionProperties("dim1", royalBlue, 200.0, 0.0))
        assertNull(vm.updateFreehandProperties("note1", 200.0, 0.0, colorArgb = forest))
        assertEquals(crimson, vm.uiState.value.project!!.labels.first().colorArgb)
        assertEquals(royalBlue, vm.uiState.value.project!!.dimensions.first().colorArgb)
        assertEquals(forest, vm.uiState.value.project!!.freehandNotes.first().colorArgb)

        // 7. Reset to default colour for selected wall & door
        vm.selectSingleTarget(SelectionTarget.WallTarget("w1"))
        vm.resetSelectedColorsToDefault()
        assertEquals(ArchitecturalPalette.WALL_SLATE, vm.uiState.value.project!!.walls.first { it.id == "w1" }.colorArgb)

        vm.selectSingleTarget(SelectionTarget.OpeningTarget("d1"))
        vm.resetSelectedColorsToDefault()
        assertNull(vm.uiState.value.project!!.openings.first { it.id == "d1" }.colorArgb)
    }

    @Test
    fun checkup3_multiSelectRecolor_toolbarActiveDrawColor_andRecentColors() = runBlocking {
        val project = buildRichSampleProject("multi-draw-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "multi")
        awaitLoaded(vm)

        val terracotta = 0xFFEA580CL
        val emerald = 0xFF0B6E66L

        // Multi-select wall, door, room, furniture, label, dimension, freehand and recolour all at once
        val multiTargets = setOf(
            SelectionTarget.WallTarget("w1"),
            SelectionTarget.OpeningTarget("d1"),
            SelectionTarget.RoomTarget("r1"),
            SelectionTarget.FurnitureTarget("f1"),
            SelectionTarget.LabelTarget("lbl1"),
            SelectionTarget.DimensionTarget("dim1"),
            SelectionTarget.NoteTarget("note1")
        )
        // Use marquee selection covering whole plan to select multiple targets
        vm.selectMarquee(com.example.geometry.RectMm(-1000.0, -1000.0, 5000.0, 4000.0))
        assertTrue("Expected multi-select targets", vm.uiState.value.selectedTargets.containsAll(multiTargets))

        vm.recolorSelectedTargets(terracotta, fillOpacity = 0.45f)
        val pAfterMulti = vm.uiState.value.project!!
        assertEquals(terracotta, pAfterMulti.walls.first { it.id == "w1" }.colorArgb)
        assertEquals(terracotta, pAfterMulti.openings.first { it.id == "d1" }.colorArgb)
        assertEquals(ArchitecturalPalette.withOpacity(terracotta, 0.45f), pAfterMulti.rooms.first { it.id == "r1" }.colorArgb)
        assertEquals(terracotta, pAfterMulti.furniture.first { it.id == "f1" }.colorArgb)
        assertEquals(0.45f, pAfterMulti.furniture.first { it.id == "f1" }.fillOpacity, 0.01f)
        assertEquals(terracotta, pAfterMulti.labels.first { it.id == "lbl1" }.colorArgb)
        assertEquals(terracotta, pAfterMulti.dimensions.first { it.id == "dim1" }.colorArgb)
        assertEquals(terracotta, pAfterMulti.freehandNotes.first { it.id == "note1" }.colorArgb)

        // Reset all multi-selected items back to defaults
        vm.resetSelectedColorsToDefault()
        val pReset = vm.uiState.value.project!!
        assertEquals(ArchitecturalPalette.WALL_SLATE, pReset.walls.first { it.id == "w1" }.colorArgb)
        assertNull(pReset.openings.first { it.id == "d1" }.colorArgb)
        assertEquals(ArchitecturalPalette.FLOOR_OAK, pReset.rooms.first { it.id == "r1" }.colorArgb)
        assertEquals(FurnitureCategory.BED.defaultColorArgb, pReset.furniture.first { it.id == "f1" }.colorArgb)

        // Active toolbar drawing colour applies to newly sketched figures & populates recent colours
        vm.setActiveDrawColor(emerald)
        assertEquals(emerald, vm.uiState.value.activeDrawColorArgb)
        vm.placeFurniture(FurnitureCategory.CHAIR, PointMm(2200.0, 1200.0))
        val placedChair = vm.uiState.value.project!!.furniture.last()
        assertEquals(emerald, placedChair.colorArgb)

        vm.commitFreehandNote(listOf(StrokePointMm(200.0, 200.0), StrokePointMm(600.0, 200.0)))
        val placedNote = vm.uiState.value.project!!.freehandNotes.last()
        assertEquals(emerald, placedNote.colorArgb)

        withTimeout(3_000L) {
            while (!prefsRepository.recentColors.first().contains(emerald) ||
                !vm.uiState.value.recentColors.contains(emerald)
            ) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15)
            }
        }
        val storedRecent = prefsRepository.recentColors.first()
        assertTrue("Expected emerald in recent colours: $storedRecent", storedRecent.contains(emerald))
        assertTrue("Expected emerald in EditorUiState.recentColors", vm.uiState.value.recentColors.contains(emerald))
    }

    @Test
    fun checkup4_3DView_usesSameFigureAndRoomFloorColors() {
        val customWallHex = "#C2410C"
        val customDoorHex = "#15803D"
        val customWindowHex = "#1D4ED8"
        val customFurnitureHex = "#7C3AED"
        val customRoomOpaque = 0xFFE6C28BL // opaque warm gold

        val project = buildRichSampleProject("colors-3d-1").let { base ->
            base.copy(
                settings = base.settings.copy(
                    boardBackgroundPreset = BoardBackgroundPreset.CREAM,
                    boardBackgroundColorArgb = BoardBackgroundPreset.CREAM.defaultColorArgb
                ),
                walls = base.walls.map { if (it.id == "w1") it.copy(colorArgb = 0xFFC2410CL) else it },
                openings = base.openings.map {
                    when (it.id) {
                        "d1" -> it.copy(colorArgb = 0xFF15803DL)
                        "win1" -> it.copy(colorArgb = 0xFF1D4ED8L)
                        else -> it
                    }
                },
                rooms = base.rooms.map { it.copy(colorArgb = customRoomOpaque) },
                furniture = base.furniture.map { if (it.id == "f1") it.copy(colorArgb = 0xFF7C3AEDL) else it }
            )
        }

        val payload = FloorPlan3DSceneGenerator.generatePayload(project)
        assertEquals("#FAF6EE", payload.boardBackgroundHex)
        assertTrue(payload.wallBlocks.filter { it.wallId == "w1" }.all { it.colorHex.equals(customWallHex, ignoreCase = true) })
        assertEquals(customDoorHex, payload.doors.first { it.id == "d1" }.colorHex)
        assertNull(payload.doors.first { it.id == "d2" }.colorHex)
        assertEquals(customWindowHex, payload.windows.first { it.id == "win1" }.colorHex)
        assertEquals("#E6C28B", payload.rooms.first { it.id == "r1" }.colorHex)
        assertEquals(customFurnitureHex, payload.furniture.first { it.id == "f1" }.colorHex)
    }

    @Test
    fun checkup5_undoRedo_coversBoardBackgroundAndFigureColors() = runBlocking {
        val project = buildRichSampleProject("undo-color-1")
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "undo")
        awaitLoaded(vm)

        // Step 1: Change board background to Mint
        vm.setBoardBackground(BoardBackgroundPreset.MINT)
        assertEquals(BoardBackgroundPreset.MINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)

        // Step 2: Recolour wall to purple
        val purple = 0xFF7C3AEDL
        assertNull(vm.updateWallProperties("w1", "North Wall", 4000.0, 150.0, purple))
        assertEquals(purple, vm.uiState.value.project!!.walls.first { it.id == "w1" }.colorArgb)

        // Undo wall colour -> wall returns to default slate, board stays Mint
        vm.undo()
        assertEquals(ArchitecturalPalette.WALL_SLATE, vm.uiState.value.project!!.walls.first { it.id == "w1" }.colorArgb)
        assertEquals(BoardBackgroundPreset.MINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)

        // Undo board background -> returns to White
        vm.undo()
        assertEquals(BoardBackgroundPreset.WHITE, vm.uiState.value.project!!.settings.boardBackgroundPreset)

        // Redo both -> returns to Mint + purple wall
        vm.redo()
        assertEquals(BoardBackgroundPreset.MINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)
        vm.redo()
        assertEquals(purple, vm.uiState.value.project!!.walls.first { it.id == "w1" }.colorArgb)
    }

    @Test
    fun checkup6_legacyProjectOpensUnchanged_andFirebaseSyncRoundTripsColors() = runBlocking {
        // Legacy Room JSON without boardBackgroundPreset, boardBackgroundColorArgb, opening.colorArgb, or furniture.fillOpacity
        val legacyJson = """
            {
              "id": "legacy-color-plan",
              "name": "Old Apartment",
              "createdAtEpochMs": 1700000000000,
              "updatedAtEpochMs": 1700000000000,
              "settings": {
                "unitSystem": "M",
                "gridSizeMm": 500.0,
                "majorGridEveryN": 4
              },
              "walls": [
                {
                  "id": "lw1",
                  "startMm": {"x": 0.0, "y": 0.0},
                  "endMm": {"x": 3500.0, "y": 0.0},
                  "thicknessMm": 150.0
                }
              ],
              "openings": [
                {
                  "id": "ld1",
                  "wallId": "lw1",
                  "kind": "DOOR",
                  "offsetAlongWallMm": 1500.0,
                  "widthMm": 900.0
                }
              ],
              "rooms": [
                {
                  "id": "lr1",
                  "name": "Bedroom",
                  "polygonMm": [{"x":0.0,"y":0.0},{"x":3500.0,"y":0.0},{"x":3500.0,"y":3000.0},{"x":0.0,"y":3000.0}]
                }
              ],
              "furniture": [
                {
                  "id": "lf1",
                  "category": "BED",
                  "name": "Double Bed",
                  "centerMm": {"x": 1500.0, "y": 1500.0},
                  "widthMm": 1600.0,
                  "depthMm": 2000.0
                }
              ]
            }
        """.trimIndent()

        db.projectDao().upsertProject(
            ProjectEntity(
                id = "legacy-color-plan",
                name = "Old Apartment",
                createdAt = 1700000000000L,
                updatedAt = 1700000000000L,
                payloadJson = legacyJson
            )
        )

        val loadedLegacy = repository.getProject("legacy-color-plan")
        assertNotNull(loadedLegacy)
        assertEquals(BoardBackgroundPreset.WHITE, loadedLegacy!!.settings.boardBackgroundPreset)
        assertEquals(0xFFFFFFFFL, loadedLegacy.settings.resolvedBoardBackgroundArgb())
        assertEquals(ArchitecturalPalette.WALL_SLATE, loadedLegacy.walls.first().colorArgb)
        assertNull(loadedLegacy.openings.first().colorArgb)
        assertEquals(ArchitecturalPalette.FLOOR_OAK, loadedLegacy.rooms.first().colorArgb)
        assertEquals(ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY, loadedLegacy.furniture.first().fillOpacity, 0.001f)

        // Firestore sync / sharing round-trip
        val colorfulProject = buildRichSampleProject("shared-color-plan").let { base ->
            base.copy(
                settings = base.settings.copy(
                    boardBackgroundPreset = BoardBackgroundPreset.CUSTOM,
                    boardBackgroundColorArgb = 0xFF1F2A38L
                ),
                walls = base.walls.map { it.copy(colorArgb = 0xFFDC2626L) },
                openings = base.openings.map { it.copy(colorArgb = 0xFF15803DL) },
                rooms = base.rooms.map { it.copy(colorArgb = ArchitecturalPalette.withOpacity(0xFF0284C7L, 0.42f)) },
                furniture = base.furniture.map { it.copy(colorArgb = 0xFF7C3AEDL, fillOpacity = 0.65f) }
            )
        }

        val cloudMap = FirestoreProjectMapper.toCreateMap(colorfulProject)
        @Suppress("UNCHECKED_CAST")
        val settingsMap = cloudMap["settings"] as Map<String, Any?>
        assertTrue("settings map must stay <= 20 keys per firestore.rules (was ${settingsMap.size})", settingsMap.size <= 20)

        val restoredFromCloud = FirestoreProjectMapper.fromMap("shared-color-plan", cloudMap)
        assertNotNull(restoredFromCloud)
        assertEquals(BoardBackgroundPreset.CUSTOM, restoredFromCloud.settings.boardBackgroundPreset)
        assertEquals(0xFF1F2A38L, restoredFromCloud.settings.boardBackgroundColorArgb)
        assertEquals(0xFFDC2626L, restoredFromCloud.walls.first().colorArgb)
        assertEquals(0xFF15803DL, restoredFromCloud.openings.first().colorArgb)
        assertEquals(ArchitecturalPalette.withOpacity(0xFF0284C7L, 0.42f), restoredFromCloud.rooms.first().colorArgb)
        assertEquals(0xFF7C3AEDL, restoredFromCloud.furniture.first().colorArgb)
        assertEquals(0.65f, restoredFromCloud.furniture.first().fillOpacity, 0.01f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun checkup7_hdExport_keepsBoardBackgroundAndSupportsWhiteForPrinting() {
        val creamProject = buildRichSampleProject("export-color-1").let { base ->
            base.copy(
                settings = base.settings.copy(
                    boardBackgroundPreset = BoardBackgroundPreset.CREAM,
                    boardBackgroundColorArgb = BoardBackgroundPreset.CREAM.defaultColorArgb
                ),
                walls = base.walls.map { it.copy(colorArgb = 0xFFDC2626L) },
                openings = base.openings.map { it.copy(colorArgb = 0xFF1D4ED8L) }
            )
        }

        // Default ExportOptions uses ExportBackgroundStyle.BOARD -> preserves Cream (#FAF6EE)
        val boardOpts = ExportOptions(
            resolutionPreset = ExportResolutionPreset.CUSTOM,
            customWidthPx = 800,
            showTitleBlock = false
        )
        assertEquals(ExportBackgroundStyle.BOARD, boardOpts.backgroundStyle)
        val boardBmp = FloorPlanExportRenderer.renderPngBitmap(creamProject, boardOpts)
        try {
            val cornerPixel = boardBmp.getPixel(4, 4)
            assertEquals(0xFFFAF6EE.toInt(), cornerPixel)
        } finally {
            boardBmp.recycle()
        }

        // Switching to White (Print) renders crisp white #FFFFFF background
        val printWhiteOpts = boardOpts.copy(backgroundStyle = ExportBackgroundStyle.WHITE)
        val printBmp = FloorPlanExportRenderer.renderPngBitmap(creamProject, printWhiteOpts)
        try {
            val cornerPixel = printBmp.getPixel(4, 4)
            assertEquals(AndroidColor.WHITE, cornerPixel)
            assertNotEquals(0xFFFAF6EE.toInt(), cornerPixel)
        } finally {
            printBmp.recycle()
        }

        // Blueprint board background preserved in BOARD export mode
        val blueprintProject = creamProject.copy(
            settings = creamProject.settings.copy(
                boardBackgroundPreset = BoardBackgroundPreset.BLUEPRINT,
                boardBackgroundColorArgb = BoardBackgroundPreset.BLUEPRINT.defaultColorArgb
            )
        )
        val bpBmp = FloorPlanExportRenderer.renderPngBitmap(blueprintProject, boardOpts)
        try {
            assertEquals(0xFF0A2A54.toInt(), bpBmp.getPixel(4, 4))
        } finally {
            bpBmp.recycle()
        }
    }

    @Test
    fun checkup8_uiToolbarColorPicker_boardBackgroundPicker_andElementColorControls() {
        val project = buildRichSampleProject("ui-color-1")
        runBlocking { repository.saveProject(project) }
        val vm = createEditorVm(project.id, "ui")
        awaitLoaded(vm)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                EditorScreen(
                    viewModel = vm,
                    onOpenShare = {},
                    onNavigateBack = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Tap Colour button in bottom drawing toolbar -> DrawingColorPickerDialog opens
        composeRule.onNodeWithTag("tool_drawing_color").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(450L)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawing_color_picker_dialog").assertIsDisplayed()

        // 2. Jump from Drawing Color dialog to Board Background picker and select Blueprint
        composeRule.onNodeWithTag("open_board_bg_from_color_picker").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("board_background_picker_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("board_bg_preset_blueprint").performClick()
        composeRule.waitForIdle()
        assertEquals(BoardBackgroundPreset.BLUEPRINT, vm.uiState.value.project!!.settings.boardBackgroundPreset)

        // 3. Open wall options panel and verify colour controls exist
        vm.openOptionsPanelForTarget(SelectionTarget.WallTarget("w1"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("element_options_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("wall_color_hex_toggle").assertExists()
        composeRule.onNodeWithTag("wall_color_apply_all_button").assertExists()
        composeRule.onNodeWithTag("wall_color_reset_default_button").assertExists()
    }
}
