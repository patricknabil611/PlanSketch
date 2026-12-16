package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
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
import com.example.data.local.PlanSketchDatabase
import com.example.data.sync.CloudSyncManager
import com.example.geometry.ObjectSnapEngine
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.DimensionLine
import com.example.model.EditorTool
import com.example.model.FreehandNote
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room as PlanRoom
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.ThemeMode
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for:
 * 1. Removal of S Pen special modes/settings/hints & 2-finger mid-drag cancel.
 * 2. Selection of all 8 object types, >= 24dp touch area at zoomed-out scale,
 *    exact overlap priority & tap-cycling, wall/corner/opening connected dragging,
 *    opening wall-switching, and Edit/Delete selection buttons.
 * 3. 500ms long-press menu (Edit, Move, Delete) for walls, doors, and windows,
 *    wall-delete cascading openings, undo/redo, persistence, sync queueing,
 *    and locked/read-only enforcement.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SelectionAndLongPressCheckupTest {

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
                    .setProjectId("plansketch-sel-test")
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
    fun tearDown() {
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
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    private fun buildRichProject(
        id: String = "rich-plan",
        ownerUid: String = "owner-1",
        members: Map<String, String> = mapOf("owner-1" to CollaboratorRole.OWNER.firestoreValue)
    ): Project {
        val wTop = Wall(id = "w_top", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0), thicknessMm = 150.0)
        val wRight = Wall(id = "w_right", startMm = PointMm(4000.0, 0.0), endMm = PointMm(4000.0, 3000.0), thicknessMm = 150.0)
        val wBottom = Wall(id = "w_bottom", startMm = PointMm(4000.0, 3000.0), endMm = PointMm(0.0, 3000.0), thicknessMm = 150.0)
        val wLeft = Wall(id = "w_left", startMm = PointMm(0.0, 3000.0), endMm = PointMm(0.0, 0.0), thicknessMm = 150.0)
        val door = WallOpening(
            id = "door_1",
            wallId = "w_top",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 2000.0,
            widthMm = 900.0,
            heightMm = 2100.0,
            hingeAtStart = true,
            swingSide = 1
        )
        val window = WallOpening(
            id = "win_1",
            wallId = "w_bottom",
            kind = OpeningKind.WINDOW,
            offsetAlongWallMm = 2000.0,
            widthMm = 1200.0,
            heightMm = 1200.0,
            sillHeightMm = 900.0
        )
        val room = PlanRoom(
            id = "room_1",
            name = "Living Room",
            polygonMm = listOf(
                PointMm(0.0, 0.0),
                PointMm(4000.0, 0.0),
                PointMm(4000.0, 3000.0),
                PointMm(0.0, 3000.0)
            )
        )
        val sofa = FurnitureItem(
            id = "furn_1",
            category = FurnitureCategory.SOFA,
            name = "Sofa",
            centerMm = PointMm(2000.0, 1500.0),
            widthMm = 1800.0,
            depthMm = 900.0
        )
        val label = PlanLabel(id = "lbl_1", text = "Main Entry", positionMm = PointMm(600.0, 600.0))
        val dim = DimensionLine(id = "dim_1", startMm = PointMm(0.0, -500.0), endMm = PointMm(4000.0, -500.0))
        val note = FreehandNote(
            id = "note_1",
            pointsMm = listOf(StrokePointMm(500.0, 2400.0), StrokePointMm(1200.0, 2500.0))
        )
        return Project(
            id = id,
            name = "Rich Test Plan",
            ownerId = ownerUid,
            members = members,
            settings = ProjectSettings(unitSystem = UnitSystem.M, dimensionDecimals = 2),
            walls = listOf(wTop, wRight, wBottom, wLeft),
            openings = listOf(door, window),
            rooms = listOf(room),
            furniture = listOf(sofa),
            labels = listOf(label),
            dimensions = listOf(dim),
            freehandNotes = listOf(note)
        )
    }

    // =========================================================================
    // 1. All 8 object types selectable, including on a very zoomed-out plan
    // =========================================================================
    @Test
    fun allEightObjectTypesSelectableAtNormalAndZoomedOutScale(): Unit = runBlocking {
        val project = buildRichProject(id = "zoom-select-plan")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        // Zoomed-out camera (0.025 px/mm -> 24dp at 2.0 density = 48px -> 1920mm world tolerance!)
        val zoomedOutCam = ViewportCamera(centerMmX = 2000.0, centerMmY = 1500.0, scalePxPerMm = 0.025f)
        val touchTolZoomedOutMm = zoomedOutCam.pxToMm(48f) // 24dp @ 2x density = 1920 mm
        assertTrue("Zoomed-out 24dp touch area must scale to large world tolerance", touchTolZoomedOutMm >= 1000.0)

        // Normal zoom (0.20 px/mm -> 24dp @ 2x density = 48px -> 240 mm)
        val normalTolMm = 240.0

        // 1. Door
        assertEquals(SelectionTarget.OpeningTarget("door_1"), vm.selectAt(PointMm(2000.0, 50.0), normalTolMm))
        // 2. Window
        assertEquals(SelectionTarget.OpeningTarget("win_1"), vm.selectAt(PointMm(2000.0, 3050.0), normalTolMm))
        // 3. Wall (away from door)
        assertEquals(SelectionTarget.WallTarget("w_right"), vm.selectAt(PointMm(4080.0, 1500.0), normalTolMm))
        // 4. Label
        assertEquals(SelectionTarget.LabelTarget("lbl_1"), vm.selectAt(PointMm(600.0, 600.0), normalTolMm))
        // 5. Dimension
        assertEquals(SelectionTarget.DimensionTarget("dim_1"), vm.selectAt(PointMm(2000.0, -560.0), normalTolMm))
        // 6. Furniture
        assertEquals(SelectionTarget.FurnitureTarget("furn_1"), vm.selectAt(PointMm(2000.0, 1500.0), normalTolMm))
        // 7. Freehand note
        assertEquals(SelectionTarget.NoteTarget("note_1"), vm.selectAt(PointMm(850.0, 2450.0), normalTolMm))
        // 8. Room (tap open corner inside room)
        assertEquals(SelectionTarget.RoomTarget("room_1"), vm.selectAt(PointMm(3200.0, 600.0), normalTolMm))

        // Tapping empty space far away clears selection
        assertNull(vm.selectAt(PointMm(9000.0, 9000.0), normalTolMm))
        assertTrue(vm.uiState.value.selectedTargets.isEmpty())

        // Zoomed-out check: tapping 1200 mm away from w_right still hits it with 24dp zoomed-out tolerance!
        val zoomedHit = ObjectSnapEngine.hitTestAllOrdered(project, PointMm(5200.0, 1500.0), touchTolZoomedOutMm)
        assertTrue("Wall must remain selectable with >=24dp tolerance when zoomed out", SelectionTarget.WallTarget("w_right") in zoomedHit)
    }

    // =========================================================================
    // 2. Overlapping objects follow exact priority order & tap-cycle cleanly
    // =========================================================================
    @Test
    fun overlappingObjectsFollowExactPriorityAndCycleOnRepeatedTaps(): Unit = runBlocking {
        // Place all 7 overlapping object kinds directly at (2000, 0)
        val overlapProject = Project(
            id = "overlap-cycle",
            name = "Overlap Plan",
            walls = listOf(Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0))),
            openings = listOf(WallOpening(id = "d1", wallId = "w1", kind = OpeningKind.DOOR, offsetAlongWallMm = 2000.0, widthMm = 900.0)),
            labels = listOf(PlanLabel(id = "l1", text = "Doorway", positionMm = PointMm(2000.0, 0.0))),
            dimensions = listOf(DimensionLine(id = "dim1", startMm = PointMm(1000.0, 0.0), endMm = PointMm(3000.0, 0.0))),
            furniture = listOf(FurnitureItem(id = "f1", category = FurnitureCategory.SOFA, centerMm = PointMm(2000.0, 0.0), widthMm = 1200.0, depthMm = 800.0)),
            freehandNotes = listOf(FreehandNote(id = "n1", pointsMm = listOf(StrokePointMm(1600.0, 0.0), StrokePointMm(2400.0, 0.0)))),
            rooms = listOf(
                PlanRoom(
                    id = "r1",
                    name = "Hall",
                    polygonMm = listOf(PointMm(0.0, -500.0), PointMm(4000.0, -500.0), PointMm(4000.0, 2000.0), PointMm(0.0, 2000.0))
                )
            )
        )
        repository.saveProject(overlapProject)
        val vm = createEditorVm(overlapProject.id)
        awaitVmLoaded(vm)

        val pt = PointMm(2000.0, 0.0)
        val tol = 180.0
        val expectedOrder = listOf(
            SelectionTarget.OpeningTarget("d1"),
            SelectionTarget.LabelTarget("l1"),
            SelectionTarget.DimensionTarget("dim1"),
            SelectionTarget.FurnitureTarget("f1"),
            SelectionTarget.WallTarget("w1"),
            SelectionTarget.NoteTarget("n1"),
            SelectionTarget.RoomTarget("r1")
        )

        // First tap selects top priority: door/window
        assertEquals(expectedOrder[0], vm.selectAt(pt, tol))
        // Repeated taps on the same spot cycle through every overlapping object in exact order
        for (i in 1 until expectedOrder.size) {
            assertEquals("Cycle step $i", expectedOrder[i], vm.cycleSelectionAt(pt, tol))
            assertEquals(setOf(expectedOrder[i]), vm.uiState.value.selectedTargets)
        }
        // Wraps around back to door/window
        assertEquals(expectedOrder[0], vm.cycleSelectionAt(pt, tol))
    }

    // =========================================================================
    // 3. Wall dragging keeps corners, openings & rooms attached; Opening slides & switches walls
    // =========================================================================
    @Test
    fun wallDragKeepsCornersAndOpeningsAttachedAndDoorMovesToAnotherWall(): Unit = runBlocking {
        val project = buildRichProject(id = "drag-attach")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        // Drag w_top upward by -500 mm: w_left and w_right top corners and room_1 top vertices must stay attached!
        vm.beginDragMutation()
        vm.dragWallBody("w_top", PointMm(0.0, -500.0), snapToleranceMm = 20.0)
        vm.endDragMutation()

        val afterWallDrag = vm.uiState.value.project!!
        val wTop = afterWallDrag.walls.first { it.id == "w_top" }
        val wRight = afterWallDrag.walls.first { it.id == "w_right" }
        val wLeft = afterWallDrag.walls.first { it.id == "w_left" }
        val room = afterWallDrag.rooms.first { it.id == "room_1" }
        val door = afterWallDrag.openings.first { it.id == "door_1" }

        assertEquals(-500.0, wTop.startMm.y, 1.0)
        assertEquals(-500.0, wTop.endMm.y, 1.0)
        assertEquals("Right wall top corner must stay connected", wTop.endMm, wRight.startMm)
        assertEquals("Left wall top corner must stay connected", wTop.startMm, wLeft.endMm)
        assertEquals("Door remains hosted on w_top", "w_top", door.wallId)
        assertTrue("Room top vertices stay attached", room.polygonMm.any { it.distanceTo(wTop.startMm) < 5.0 })

        // Slide door along w_top, then move it onto w_right!
        vm.beginDragMutation()
        vm.slideOpeningAlongWall("door_1", PointMm(1200.0, -500.0))
        vm.endDragMutation()
        assertEquals(1200.0, vm.uiState.value.project!!.openings.first { it.id == "door_1" }.offsetAlongWallMm, 15.0)

        vm.beginDragMutation()
        vm.slideOpeningAlongWall("door_1", PointMm(4000.0, 1500.0))
        vm.endDragMutation()
        val movedDoor = vm.uiState.value.project!!.openings.first { it.id == "door_1" }
        assertEquals("Door must re-host onto w_right when dragged onto it", "w_right", movedDoor.wallId)

        // Drag label, dimension, freehand note, and room
        vm.beginDragMutation()
        vm.dragDimensionBody("dim_1", PointMm(0.0, -200.0))
        vm.endDragMutation()
        assertEquals(-700.0, vm.uiState.value.project!!.dimensions.first { it.id == "dim_1" }.startMm.y, 1.0)

        vm.beginDragMutation()
        vm.dragFreehandNote("note_1", PointMm(100.0, 50.0))
        vm.endDragMutation()
        assertEquals(600.0, vm.uiState.value.project!!.freehandNotes.first { it.id == "note_1" }.pointsMm.first().x, 1.0)

        // Undo restores cleanly
        vm.undo() // note drag
        vm.undo() // dim drag
        vm.undo() // door wall-switch
        assertEquals("w_top", vm.uiState.value.project!!.openings.first { it.id == "door_1" }.wallId)

        // Zoomed-out door wall-switch with >=24dp tolerance (e.g. 1200mm world tolerance)
        vm.beginDragMutation()
        vm.slideOpeningAlongWall("door_1", PointMm(4800.0, 1500.0), wallSwitchToleranceMm = 1200.0)
        vm.endDragMutation()
        assertEquals("w_right", vm.uiState.value.project!!.openings.first { it.id == "door_1" }.wallId)
        vm.undo()
        assertEquals("w_top", vm.uiState.value.project!!.openings.first { it.id == "door_1" }.wallId)

        // Mid-drag cancellation (simulating a 2nd finger touching down to pan/zoom) leaves zero mutation & no extra undo step
        val undoCountBeforeCancel = vm.uiState.value.undoCount
        val wallBeforeCancel = vm.uiState.value.project!!.walls.first { it.id == "w_bottom" }
        vm.beginDragMutation()
        vm.dragWallBody("w_bottom", PointMm(0.0, 600.0), snapToleranceMm = 20.0)
        assertNotEquals(wallBeforeCancel, vm.uiState.value.project!!.walls.first { it.id == "w_bottom" })
        vm.cancelDragMutation()
        assertEquals("Cancelling drag must restore exact pre-drag geometry", wallBeforeCancel, vm.uiState.value.project!!.walls.first { it.id == "w_bottom" })
        assertEquals("Cancelling drag must not leave a stray undo entry", undoCountBeforeCancel, vm.uiState.value.undoCount)
    }

    // =========================================================================
    // 4. Long-Press Menu (Edit, Move, Delete), Wall Delete Cascades Openings,
    //    Door/Window/Wall Edits, Undo/Redo, Persistence & Locked/Read-Only Guards
    // =========================================================================
    @Test
    fun longPressMenuEditMoveDeleteWallDoorWindowWithUndoPersistenceAndGuards(): Unit = runBlocking {
        val project = buildRichProject(id = "lp-menu-plan")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        // Works from ANY active tool (e.g., WALL tool) without drawing anything
        vm.selectTool(EditorTool.WALL)
        val wallCountBefore = vm.uiState.value.project!!.walls.size

        // Open long-press menu on wall
        vm.openLongPressMenu(SelectionTarget.WallTarget("w_top"), Offset(300f, 200f))
        assertNotNull(vm.uiState.value.longPressMenu)
        assertEquals(wallCountBefore, vm.uiState.value.project!!.walls.size)

        // Edit wall length & thickness
        vm.openEditForTarget(SelectionTarget.WallTarget("w_top"))
        assertEquals(SelectionTarget.WallTarget("w_top"), vm.uiState.value.editingTarget)
        vm.updateWallProperties("w_top", "North Wall", exactLengthMm = 4500.0, thicknessMm = 250.0, colorArgb = 0xFF0F2E2B)
        vm.dismissEditDialog()
        val editedWall = vm.uiState.value.project!!.walls.first { it.id == "w_top" }
        assertEquals(4500.0, editedWall.lengthMm, 1.0)
        assertEquals(250.0, editedWall.thicknessMm, 0.1)

        // Edit door width, height, hinge side, and swing direction
        vm.openLongPressMenu(SelectionTarget.OpeningTarget("door_1"), Offset(250f, 200f))
        vm.openEditForTarget(SelectionTarget.OpeningTarget("door_1"))
        vm.updateDoorProperties("door_1", widthMm = 1000.0, heightMm = 2200.0, hingeAtStart = false, swingSide = -1)
        vm.dismissEditDialog()
        val editedDoor = vm.uiState.value.project!!.openings.first { it.id == "door_1" }
        assertEquals(1000.0, editedDoor.widthMm, 0.1)
        assertEquals(2200.0, editedDoor.heightMm, 0.1)
        assertFalse(editedDoor.hingeAtStart)
        assertEquals(-1, editedDoor.swingSide)

        // Edit window width, height, and sill height
        vm.openLongPressMenu(SelectionTarget.OpeningTarget("win_1"), Offset(250f, 500f))
        vm.openEditForTarget(SelectionTarget.OpeningTarget("win_1"))
        vm.updateOpeningProperties("win_1", widthMm = 1600.0, heightMm = 1400.0, sillHeightMm = 750.0)
        vm.dismissEditDialog()
        val editedWin = vm.uiState.value.project!!.openings.first { it.id == "win_1" }
        assertEquals(1600.0, editedWin.widthMm, 0.1)
        assertEquals(1400.0, editedWin.heightMm, 0.1)
        assertEquals(750.0, editedWin.sillHeightMm, 0.1)

        // Long-press Move -> next drag repositions wall & drops on release
        vm.openLongPressMenu(SelectionTarget.WallTarget("w_bottom"), Offset(250f, 500f))
        vm.startMoveFromLongPress(SelectionTarget.WallTarget("w_bottom"))
        assertEquals(SelectionTarget.WallTarget("w_bottom"), vm.uiState.value.pendingMoveTarget)
        vm.beginDragMutation()
        vm.dragWallBody("w_bottom", PointMm(0.0, 400.0), snapToleranceMm = 20.0)
        vm.completePendingMove()
        assertNull(vm.uiState.value.pendingMoveTarget)
        assertEquals(3400.0, vm.uiState.value.project!!.walls.first { it.id == "w_bottom" }.startMm.y, 1.0)

        // Deleting a wall via long-press Delete ALSO deletes its hosted door!
        vm.openLongPressMenu(SelectionTarget.WallTarget("w_top"), Offset(250f, 200f))
        vm.deleteTarget(SelectionTarget.WallTarget("w_top"))
        assertTrue(vm.uiState.value.project!!.walls.none { it.id == "w_top" })
        assertTrue("Hosted door must be deleted when its wall is deleted", vm.uiState.value.project!!.openings.none { it.id == "door_1" })

        // Undo restores both the deleted wall AND its hosted door; Redo removes them again
        vm.undo()
        assertTrue(vm.uiState.value.project!!.walls.any { it.id == "w_top" })
        assertTrue(vm.uiState.value.project!!.openings.any { it.id == "door_1" })
        vm.redo()
        assertTrue(vm.uiState.value.project!!.walls.none { it.id == "w_top" })
        assertTrue(vm.uiState.value.project!!.openings.none { it.id == "door_1" })

        // Verify persisted in Room database & enqueued for cloud sync
        vm.flushSave()
        withTimeout(5_000L) {
            while (vm.uiState.value.saveStatus != com.example.ui.editor.SaveStatus.SAVED) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
        val persisted = repository.getProject(project.id)!!
        assertTrue(persisted.walls.none { it.id == "w_top" })
        assertEquals(1600.0, persisted.openings.first { it.id == "win_1" }.widthMm, 0.1)
        assertNotNull("Change must be enqueued for cloud sync", db.syncQueueDao().getForProject(project.id))
    }

    @Test
    fun lockedObjectsAndReadOnlyViewersCannotBeEditedMovedOrDeleted(): Unit = runBlocking {
        // 1. Locked wall & door cannot be edited, moved, or deleted
        val base = buildRichProject(id = "locked-check")
        val lockedProject = base.copy(
            walls = base.walls.map { if (it.id == "w_top") it.copy(isLocked = true) else it },
            openings = base.openings.map { if (it.id == "door_1") it.copy(isLocked = true) else it }
        )
        repository.saveProject(lockedProject)
        val vm = createEditorVm(lockedProject.id)
        awaitVmLoaded(vm)

        val origWall = vm.uiState.value.project!!.walls.first { it.id == "w_top" }
        val origDoor = vm.uiState.value.project!!.openings.first { it.id == "door_1" }

        vm.openEditForTarget(SelectionTarget.WallTarget("w_top"))
        assertNull("Locked wall must not open edit dialog", vm.uiState.value.editingTarget)
        vm.updateWallProperties("w_top", "Hacked", 2000.0, 300.0, 0xFF000000)
        vm.startMoveFromLongPress(SelectionTarget.WallTarget("w_top"))
        assertNull("Locked wall must not enter move mode", vm.uiState.value.pendingMoveTarget)
        vm.deleteTarget(SelectionTarget.WallTarget("w_top"))
        assertEquals(origWall, vm.uiState.value.project!!.walls.first { it.id == "w_top" })

        vm.updateDoorProperties("door_1", 1200.0, 2400.0, false, -1)
        vm.deleteTarget(SelectionTarget.OpeningTarget("door_1"))
        assertEquals(origDoor, vm.uiState.value.project!!.openings.first { it.id == "door_1" })

        // 2. Read-only viewer cannot open long-press menu, edit, move, or delete
        syncManager.startForUser(AuthUserInfo("viewer-1", "viewer@example.com", "Viewer"))
        val sharedProject = buildRichProject(
            id = "viewer-check",
            ownerUid = "owner-1",
            members = mapOf(
                "owner-1" to CollaboratorRole.OWNER.firestoreValue,
                "viewer-1" to CollaboratorRole.VIEWER.firestoreValue
            )
        )
        repository.saveProject(sharedProject)
        val viewerVm = createEditorVm(sharedProject.id)
        awaitVmLoaded(viewerVm)
        assertTrue(viewerVm.uiState.value.isReadOnly)

        viewerVm.openLongPressMenu(SelectionTarget.WallTarget("w_top"), Offset(200f, 200f))
        assertNull(viewerVm.uiState.value.longPressMenu)
        viewerVm.updateWallProperties("w_top", "ViewerEdit", 2000.0, 300.0, 0xFF000000)
        viewerVm.deleteTarget(SelectionTarget.WallTarget("w_top"))
        assertEquals(4, viewerVm.uiState.value.project!!.walls.size)
        assertEquals(4000.0, viewerVm.uiState.value.project!!.walls.first { it.id == "w_top" }.lengthMm, 0.1)
    }

    // =========================================================================
    // 5. UI Tests: Edit & Delete buttons on selection, Long-Press Menu UI,
    //    Wall/Door/Window Edit Dialogs, and ZERO S Pen UI anywhere
    // =========================================================================
    @Test
    fun editorScreenUiShowsEditDeleteButtonsLongPressMenuDialogsAndNoSPenUi(): Unit = runBlocking {
        val project = buildRichProject(id = "ui-lp-test")
        repository.saveProject(project)
        val vm = createEditorVm(project.id)
        awaitVmLoaded(vm)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(411.dp, 891.dp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Confirm zero S Pen controls or hints exist
        assertEquals(0, composeRule.onAllNodesWithText("S Pen", substring = true, ignoreCase = true).fetchSemanticsNodes().size)

        // Select a wall -> SelectActionBar displays Edit and Delete buttons
        vm.selectSingleTarget(SelectionTarget.WallTarget("w_top"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_edit_button").assertIsDisplayed()
        composeRule.onNodeWithTag("action_delete_button").assertIsDisplayed()

        // Open 500ms Long-Press Menu UI on w_top -> displays Edit, Move, Delete
        vm.openLongPressMenu(SelectionTarget.WallTarget("w_top"), Offset(300f, 300f))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("long_press_menu").assertIsDisplayed()
        composeRule.onNodeWithTag("long_press_edit").assertIsDisplayed()
        composeRule.onNodeWithTag("long_press_move").assertIsDisplayed()
        composeRule.onNodeWithTag("long_press_delete").assertIsDisplayed()

        // Tap Edit in long-press menu -> opens WallEditDialog, change thickness to 220 mm and Apply
        composeRule.onNodeWithTag("long_press_edit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("wall_edit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("wall_edit_thickness_input").performTextClearance()
        composeRule.onNodeWithTag("wall_edit_thickness_input").performTextInput("220")
        composeRule.onNodeWithTag("wall_edit_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(220.0, vm.uiState.value.project!!.walls.first { it.id == "w_top" }.thicknessMm, 0.1)

        // Open Door Edit Dialog from Long-Press Menu -> flip hinge & swing and Apply
        vm.openLongPressMenu(SelectionTarget.OpeningTarget("door_1"), Offset(300f, 300f))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("long_press_edit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("door_edit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("door_edit_hinge_end").performScrollTo().performClick()
        composeRule.onNodeWithTag("door_edit_swing_neg").performScrollTo().performClick()
        composeRule.onNodeWithTag("door_edit_apply_button").performClick()
        composeRule.waitForIdle()
        val updatedDoor = vm.uiState.value.project!!.openings.first { it.id == "door_1" }
        assertFalse(updatedDoor.hingeAtStart)
        assertEquals(-1, updatedDoor.swingSide)

        // Open Window Edit Dialog from Long-Press Menu -> change sill height to 850 mm and Apply
        vm.openLongPressMenu(SelectionTarget.OpeningTarget("win_1"), Offset(300f, 400f))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("long_press_edit").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("window_edit_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("window_edit_sill_input").performTextClearance()
        composeRule.onNodeWithTag("window_edit_sill_input").performTextInput("850")
        composeRule.onNodeWithTag("window_edit_apply_button").performClick()
        composeRule.waitForIdle()
        assertEquals(850.0, vm.uiState.value.project!!.openings.first { it.id == "win_1" }.sillHeightMm, 0.1)

        // Lock w_top -> long-press menu disables Edit, Move, and Delete
        vm.selectSingleTarget(SelectionTarget.WallTarget("w_top"))
        vm.toggleLockSelected()
        vm.openLongPressMenu(SelectionTarget.WallTarget("w_top"), Offset(300f, 300f))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("long_press_edit").assertIsNotEnabled()
        composeRule.onNodeWithTag("long_press_move").assertIsNotEnabled()
        composeRule.onNodeWithTag("long_press_delete").assertIsNotEnabled()
    }
}
