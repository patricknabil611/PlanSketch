package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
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
import com.example.export.PdfOrientation
import com.example.export.PdfPaperSize
import com.example.geometry.CanvasViewportCuller
import com.example.geometry.GeometryEngine
import com.example.model.AlignOption
import com.example.model.ArchitecturalPalette
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.DistributeOption
import com.example.model.EditorTool
import com.example.model.FurnitureCategory
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.ProjectSettings
import com.example.model.Room as PlanRoom
import com.example.model.SelectionTarget
import com.example.model.StrokePointMm
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.model.Wall
import com.example.ui.editor.EditorViewModel
import com.example.viewer3d.FloorPlan3DSceneGenerator
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlanSketchCheckupRobolectricTest {

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var db: PlanSketchDatabase
    private lateinit var syncManager: CloudSyncManager
    private lateinit var repository: ProjectRepository
    private lateinit var prefs: AppPreferencesRepository
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:plansketchtest")
                    .setApiKey("test-api-key")
                    .setProjectId("plansketch-test-proj")
                    .build()
            )
        }
        dbFile = File(context.cacheDir, "checkup_test_${System.nanoTime()}.db")
        db = Room.databaseBuilder(context, PlanSketchDatabase::class.java, dbFile.absolutePath)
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
    }

    @After
    fun tearDown() {
        syncManager.close()
        db.close()
        dbFile.delete()
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        repeat(80) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (!vm.uiState.value.isLoading) return
            delay(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private suspend fun awaitSaved(vm: EditorViewModel) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(60)
        vm.flushSave()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(60)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun check3And4_allEditorToolsSPenUndo55StepsCopyPasteLockAlignDistribute() = runBlocking {
        val created = repository.createProject("Checkup Loft")
        val vm = EditorViewModel(created.id, repository, prefs)
        awaitVmLoaded(vm)

        // 1. S Pen wall stroke straightens to 3000 mm and Undo Toast converts it to a raw FreehandNote
        val rawWallStroke = listOf(
            StrokePointMm(0.0, 0.0, 0.5f),
            StrokePointMm(1500.0, 22.0, 0.7f),
            StrokePointMm(3000.0, 8.0, 0.6f)
        )
        vm.commitWallStroke(rawWallStroke, endpointSnapToleranceMm = 100.0)
        val afterWall = vm.uiState.value
        assertEquals(1, afterWall.project!!.walls.size)
        assertEquals(3000.0, afterWall.project.walls[0].lengthMm, 0.1)
        assertNotNull("Wall undo conversion toast must be active", afterWall.activeWallUndoConversion)

        vm.restoreWallAsFreehandNote(afterWall.activeWallUndoConversion!!)
        assertEquals(0, vm.uiState.value.project!!.walls.size)
        assertEquals(1, vm.uiState.value.project!!.freehandNotes.size)

        // 2. Draw a 4000 x 3000 mm closed rectangular room -> area must equal 12.00 m²
        val rectStrokes = listOf(
            listOf(StrokePointMm(0.0, 0.0), StrokePointMm(4000.0, 0.0)),
            listOf(StrokePointMm(4000.0, 0.0), StrokePointMm(4000.0, 3000.0)),
            listOf(StrokePointMm(4000.0, 3000.0), StrokePointMm(0.0, 3000.0)),
            listOf(StrokePointMm(0.0, 3000.0), StrokePointMm(0.0, 0.0))
        )
        rectStrokes.forEach { vm.commitWallStroke(it, endpointSnapToleranceMm = 120.0) }
        assertEquals(4, vm.uiState.value.project!!.walls.size)

        vm.onRoomToolTap(PointMm(2000.0, 1500.0))
        assertNotNull("Room prompt must open inside closed wall loop", vm.uiState.value.pendingRoomPrompt)
        assertEquals(12.0, vm.uiState.value.pendingRoomPrompt!!.areaSqM, 0.02)
        vm.confirmCreateRoom("Living Room", ArchitecturalPalette.FLOOR_OAK)
        assertEquals(1, vm.uiState.value.project!!.rooms.size)
        assertEquals("Living Room", vm.uiState.value.project!!.rooms[0].name)

        // 3. Place Door, Window, Dimension, Label, and 3 Furniture items
        vm.placeOpeningOnWallAt(OpeningKind.DOOR, PointMm(1200.0, 0.0), hitToleranceMm = 150.0)
        vm.placeOpeningOnWallAt(OpeningKind.WINDOW, PointMm(2800.0, 0.0), hitToleranceMm = 150.0)
        assertEquals(2, vm.uiState.value.project!!.openings.size)

        vm.onDimensionToolTap(PointMm(0.0, 0.0), 100.0)
        vm.onDimensionToolTap(PointMm(4000.0, 0.0), 100.0)
        assertEquals(1, vm.uiState.value.project!!.dimensions.size)
        assertEquals(4000.0, vm.uiState.value.project!!.dimensions[0].lengthMm, 0.1)

        vm.onLabelToolTap(PointMm(2000.0, 2200.0))
        vm.confirmCreateLabel("South Entry", ArchitecturalPalette.WALL_SLATE)
        assertEquals(1, vm.uiState.value.project!!.labels.size)

        vm.placeFurniture(FurnitureCategory.BED, PointMm(800.0, 900.0))
        vm.placeFurniture(FurnitureCategory.SOFA, PointMm(1900.0, 1400.0))
        vm.placeFurniture(FurnitureCategory.DINING_TABLE, PointMm(3100.0, 2000.0))
        assertEquals(3, vm.uiState.value.project!!.furniture.size)

        // 4. Multi-select, Copy/Paste, Lock, Align, Distribute
        val furnIds = vm.uiState.value.project!!.furniture.map { it.id }
        vm.toggleMultiSelectMode()
        vm.selectMarquee(com.example.geometry.RectMm(0.0, 0.0, 4000.0, 3000.0))
        val selectedFurniture = furnIds.map { SelectionTarget.FurnitureTarget(it) }.toSet()
        assertTrue(selectedFurniture.all { it in vm.uiState.value.selectedTargets })

        vm.copySelected()
        assertTrue(vm.uiState.value.hasClipboard)
        val countBeforePaste = vm.uiState.value.project!!.furniture.size
        vm.pasteClipboard()
        assertEquals(countBeforePaste * 2, vm.uiState.value.project!!.furniture.size)

        // Lock first furniture item -> deleteSelectedItems must refuse to delete it
        vm.selectSingleTarget(SelectionTarget.FurnitureTarget(furnIds[0]))
        vm.toggleLockSelected()
        assertTrue(vm.uiState.value.project!!.furniture.first { it.id == furnIds[0] }.isLocked)
        vm.deleteSelectedItems()
        assertTrue("Locked item must not be deleted", vm.uiState.value.project!!.furniture.any { it.id == furnIds[0] })

        // Unlock and align + distribute 3 furniture items
        vm.toggleLockSelected()
        vm.selectSingleTarget(SelectionTarget.FurnitureTarget(furnIds[0]))
        vm.toggleMultiSelectMode()
        vm.selectAt(vm.uiState.value.project!!.furniture.first { it.id == furnIds[1] }.centerMm, 500.0)
        vm.selectAt(vm.uiState.value.project!!.furniture.first { it.id == furnIds[2] }.centerMm, 500.0)
        vm.alignSelected(AlignOption.TOP)
        vm.distributeSelected(DistributeOption.HORIZONTAL)

        // 5. 55+ Undo / Redo steps
        val baseLabelCount = vm.uiState.value.project!!.labels.size
        repeat(55) { idx ->
            vm.onLabelToolTap(PointMm(200.0 + idx * 30.0, 200.0))
            vm.confirmCreateLabel("Note #$idx", ArchitecturalPalette.WALL_SLATE)
        }
        assertEquals(baseLabelCount + 55, vm.uiState.value.project!!.labels.size)
        assertTrue("Undo stack must support 50+ steps", vm.uiState.value.undoCount >= 55)

        repeat(55) { vm.undo() }
        assertEquals(baseLabelCount, vm.uiState.value.project!!.labels.size)
        repeat(55) { vm.redo() }
        assertEquals(baseLabelCount + 55, vm.uiState.value.project!!.labels.size)

        awaitSaved(vm)
    }

    @Test
    fun check5And11_offlinePersistenceAcrossReopenSyncQueueDedupVersionHistory20AndTrashRestore(): Unit = runBlocking {
        // Signed-in user working offline (no internet) enqueues deduplicated cloud sync
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(AuthUserInfo("offline-owner", "offline@example.com", "Offline Owner"))
        delay(30)
        val project = repository.createProject("Offline Apartment")
        val vm = EditorViewModel(project.id, repository, prefs)
        awaitVmLoaded(vm)

        // Perform 25 distinct edits to test immediate persistence, sync queue dedup, and 20-version cap
        for (i in 1..25) {
            vm.commitWallStroke(
                listOf(StrokePointMm(0.0, i * 200.0), StrokePointMm(2000.0, i * 200.0)),
                endpointSnapToleranceMm = 20.0
            )
            delay(25)
        }
        awaitSaved(vm)
        val expectedWalls = vm.uiState.value.project!!.walls.size
        assertEquals(25, expectedWalls)

        // Sync queue must hold at most ONE deduplicated entry for this project (zero duplicates on reconnect)
        val queued = db.syncQueueDao().getAllOnce()
        assertEquals(1, queued.count { it.projectId == project.id })

        // Version history must be capped at 20 versions
        val versions = repository.observeVersionHistory(project.id).first()
        assertTrue("Expected version history to be populated", versions.isNotEmpty())
        assertTrue("Version history must cap at 20 (got ${versions.size})", versions.size <= ProjectRepository.MAX_VERSION_HISTORY)

        // Restore oldest retained version -> fewer walls than latest 25
        val oldest = versions.last()
        val restoredFromHistory = repository.restoreVersion(project.id, oldest.id)
        assertNotNull(restoredFromHistory)
        assertTrue(restoredFromHistory!!.walls.size < expectedWalls)

        // Move to Trash -> hidden from active projects, present in Trash with ~30 days remaining
        repository.moveProjectToTrash(project.id)
        assertNull(repository.getProject(project.id))
        val trashedList = repository.trashedProjects.first()
        assertEquals(1, trashedList.size)
        assertEquals(project.id, trashedList[0].project.id)
        assertEquals(30, trashedList[0].daysRemaining)

        // Restore from Trash -> back in active projects intact
        repository.restoreProjectFromTrash(project.id)
        val restoredFromTrash = repository.getProject(project.id)
        assertNotNull(restoredFromTrash)
        assertEquals(restoredFromHistory.walls.size, restoredFromTrash!!.walls.size)

        // Simulate app close & reopen with a brand-new Room DB instance pointing at the same SQLite file
        val wallsBeforeClose = restoredFromTrash.walls.size
        syncManager.close()
        db.close()

        val reopenedDb = Room.databaseBuilder(context, PlanSketchDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        try {
            val reopenedSync = CloudSyncManager(
                context = context,
                firestore = FirebaseFirestore.getInstance(),
                projectDao = reopenedDb.projectDao(),
                syncQueueDao = reopenedDb.syncQueueDao(),
                moshi = moshi
            )
            reopenedSync.reportConnectivityChanged(false)
            reopenedSync.startForUser(AuthUserInfo("offline-owner", "offline@example.com", "Offline Owner"))
            delay(30)
            val reopenedRepo = ProjectRepository(
                projectDao = reopenedDb.projectDao(),
                projectVersionDao = reopenedDb.projectVersionDao(),
                syncManager = reopenedSync,
                moshi = moshi
            )
            val persisted = reopenedRepo.getProject(project.id)
            assertNotNull("Project must survive app close and reopen", persisted)
            assertEquals("Offline Apartment", persisted!!.name)
            assertEquals(wallsBeforeClose, persisted.walls.size)
            reopenedSync.close()
        } finally {
            reopenedDb.close()
        }
    }

    @Test
    fun check6_collaboratorRoleChangesRevocationAndViewerReadOnlyEnforcement() = runBlocking {
        val owner = AuthUserInfo(uid = "owner-1", email = "owner@example.com", displayName = "Owner")
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(owner)
        delay(30)
        val base = Project(
            id = "shared-proj-1",
            name = "Shared Flat",
            ownerId = owner.uid,
            ownerEmail = owner.email,
            ownerName = owner.displayName,
            members = mapOf("collab-uid" to "editor"),
            memberUids = listOf(owner.uid, "collab-uid"),
            memberEmails = listOf(owner.email, "collab@example.com"),
            pendingRoles = mapOf("collab@example.com" to "editor"),
            // Intentionally include BOTH a stale email-keyed profile and a claimed UID-keyed profile
            memberProfiles = mapOf(
                owner.uid to ProjectMemberProfile(owner.uid, owner.email, "Owner", "", "owner"),
                "collab@example.com" to ProjectMemberProfile("", "collab@example.com", "Collab", "", "editor"),
                "collab-uid" to ProjectMemberProfile("collab-uid", "collab@example.com", "Collab", "", "editor")
            ),
            walls = listOf(Wall(startMm = PointMm(0.0, 0.0), endMm = PointMm(3000.0, 0.0)))
        )
        repository.saveProject(base)

        // Update role from Editor -> Viewer must update claimed UID and deduplicate stale email profile
        val updatedRole = repository.updateCollaboratorRole(base.id, "collab@example.com", CollaboratorRole.VIEWER).getOrThrow()
        assertEquals("viewer", updatedRole.members["collab-uid"])
        assertEquals("viewer", updatedRole.pendingRoles["collab@example.com"])
        assertFalse(updatedRole.memberProfiles.containsKey("collab@example.com"))
        assertEquals(CollaboratorRole.VIEWER, updatedRole.roleFor("collab-uid", "collab@example.com"))

        // Remove collaborator must strip ALL matching UIDs, emails, pendingRoles, and profiles
        val removed = repository.removeCollaborator(base.id, "collab@example.com").getOrThrow()
        assertFalse("Removed collaborator UID must not remain in members", removed.members.containsKey("collab-uid"))
        assertFalse("Removed collaborator UID must not remain in memberUids", "collab-uid" in removed.memberUids)
        assertFalse("Removed collaborator email must not remain in memberEmails", "collab@example.com" in removed.memberEmails)
        assertFalse("Removed collaborator must not remain in pendingRoles", removed.pendingRoles.containsKey("collab@example.com"))
        assertTrue(removed.memberProfiles.values.none { it.email == "collab@example.com" })

        // Verify Viewer read-only enforcement in EditorViewModel
        val viewer = AuthUserInfo("viewer-uid", "viewer@example.com", "Viewer")
        syncManager.startForUser(viewer)
        delay(30)
        val viewerProject = base.copy(
            id = "viewer-proj-1",
            ownerId = "someone-else",
            members = mapOf("viewer-uid" to "viewer"),
            memberUids = listOf("someone-else", "viewer-uid"),
            memberEmails = listOf("other@example.com", "viewer@example.com"),
            pendingRoles = mapOf("viewer@example.com" to "viewer")
        )
        syncManager.reconcileRemoteProjects(listOf(viewerProject), viewer)
        val viewerVm = EditorViewModel(viewerProject.id, repository, prefs)
        awaitVmLoaded(viewerVm)

        assertTrue("Viewer must be marked read-only", viewerVm.uiState.value.isReadOnly)
        viewerVm.commitWallStroke(listOf(StrokePointMm(0.0, 1000.0), StrokePointMm(2500.0, 1000.0)), 100.0)
        viewerVm.placeFurniture(FurnitureCategory.BED, PointMm(1500.0, 1500.0))
        viewerVm.updateProjectSettings { it.copy(unitSystem = UnitSystem.CM) }
        viewerVm.startCalibrationFromSettings()
        assertEquals("Viewer must not add walls", 1, viewerVm.uiState.value.project!!.walls.size)
        assertEquals("Viewer must not add furniture", 0, viewerVm.uiState.value.project!!.furniture.size)
        assertEquals("Viewer must not change project settings", UnitSystem.M, viewerVm.uiState.value.project!!.settings.unitSystem)
        assertEquals("Viewer must not enter calibrate mode", EditorTool.SELECT, viewerVm.uiState.value.activeTool)

        // If project is deleted/revoked while open, EditorViewModel must flag projectUnavailable
        db.projectDao().deleteProjectById(viewerProject.id)
        repeat(20) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (viewerVm.uiState.value.projectUnavailable) return@repeat
            delay(20)
        }
        assertTrue("Deleted/revoked project must set projectUnavailable = true", viewerVm.uiState.value.projectUnavailable)
    }

    @Test
    fun check7And8_exportPngPdfAtAllResolutionsAnd3DReadOnlyRegeneration() {
        val sample = Project(
            name = "Export & 3D Loft",
            settings = ProjectSettings(defaultWallHeightMm = 2800.0, unitSystem = UnitSystem.M),
            walls = listOf(
                Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(5000.0, 0.0)),
                Wall(id = "w2", startMm = PointMm(5000.0, 0.0), endMm = PointMm(5000.0, 4000.0)),
                Wall(id = "w3", startMm = PointMm(5000.0, 4000.0), endMm = PointMm(0.0, 4000.0)),
                Wall(id = "w4", startMm = PointMm(0.0, 4000.0), endMm = PointMm(0.0, 0.0))
            ),
            rooms = listOf(
                PlanRoom(
                    name = "Studio",
                    polygonMm = listOf(
                        PointMm(0.0, 0.0), PointMm(5000.0, 0.0),
                        PointMm(5000.0, 4000.0), PointMm(0.0, 4000.0)
                    )
                )
            )
        )

        // Check #7: PNG at Standard, HD (3x), Ultra (4x) with all architectural options enabled
        listOf(
            ExportResolutionPreset.STANDARD to 1600,
            ExportResolutionPreset.HD_3X to 3240,
            ExportResolutionPreset.ULTRA_4X to 4320
        ).forEach { (preset, expectedWidth) ->
            val opts = ExportOptions(
                format = ExportOutputFormat.PNG,
                resolutionPreset = preset,
                backgroundStyle = ExportBackgroundStyle.WHITE,
                showGrid = true,
                showDimensions = true,
                showRoomNamesAndAreas = true,
                showFurniture = true,
                showScaleBar = true,
                showNorthArrow = true,
                showTitleBlock = true,
                titleBlockAuthor = "Architect QA"
            )
            val bmp = FloorPlanExportRenderer.renderPngBitmap(sample, opts)
            try {
                assertEquals(expectedWidth, bmp.width)
                assertTrue(bmp.height >= 480)
            } finally {
                bmp.recycle()
            }
        }

        // Check #7: Vector PDF A4 Landscape & A3 Portrait layout metrics & full canvas rendering
        listOf(
            PdfPaperSize.A4 to PdfOrientation.LANDSCAPE,
            PdfPaperSize.A3 to PdfOrientation.PORTRAIT
        ).forEach { (paper, orient) ->
            val pdfOpts = ExportOptions(
                format = ExportOutputFormat.PDF,
                paperSize = paper,
                orientation = orient,
                showDimensions = true,
                showRoomNamesAndAreas = true,
                showScaleBar = true,
                showNorthArrow = true,
                showTitleBlock = true,
                titleBlockAuthor = "Architect QA"
            )
            val (ptW, ptH) = pdfOpts.resolvedPdfSizePt()
            val (mmW, mmH) = pdfOpts.resolvedPdfSizeMm()
            assertTrue("PDF page width in points must be positive", ptW > 500)
            assertTrue("PDF page height in points must be positive", ptH > 500)
            assertTrue("PDF page physical mm must be positive", mmW >= 210.0 && mmH >= 210.0)

            val metrics = FloorPlanExportRenderer.computeLayoutMetrics(
                project = sample,
                options = pdfOpts,
                canvasWidth = ptW.toFloat(),
                canvasHeight = ptH.toFloat(),
                physicalPageWidthMm = mmW
            )
            assertTrue("Scale must fit plan cleanly inside PDF margins", metrics.scaleUnitsPerMm > 0.0)
            assertTrue("Auto architectural scale label must be formatted as 1 : N", metrics.autoScaleLabel.startsWith("1 : "))
            assertTrue("Title block must reserve height when enabled", metrics.titleBlockHeightPx > 0f)

            // Verify exported plan bounds match 5000 x 4000 mm geometry
            val exportedSpanX = metrics.planMaxXMm - metrics.planMinXMm
            val exportedSpanY = metrics.planMaxYMm - metrics.planMinYMm
            assertTrue("Exported X span must cover 5000mm plan", exportedSpanX >= 5000.0)
            assertTrue("Exported Y span must cover 4000mm plan", exportedSpanY >= 4000.0)

            // Render full vector draw pipeline at exact PDF page dimensions
            val pageBmp = Bitmap.createBitmap(ptW, ptH, Bitmap.Config.ARGB_8888)
            try {
                FloorPlanExportRenderer.drawProjectToCanvas(
                    canvas = Canvas(pageBmp),
                    project = sample,
                    options = pdfOpts,
                    canvasWidth = ptW.toFloat(),
                    canvasHeight = ptH.toFloat(),
                    physicalPageWidthMm = mmW
                )
            } finally {
                pageBmp.recycle()
            }
        }

        // Check #8: 3D regenerates cleanly after 2D edit and never mutates the 2D Project
        val snapshotBefore = sample.copy()
        val payload1 = FloorPlan3DSceneGenerator.generatePayload(sample)
        assertEquals(snapshotBefore, sample)
        assertEquals(4, payload1.wallBlocks.size)

        val edited2D = sample.copy(
            settings = sample.settings.copy(defaultWallHeightMm = 3200.0),
            walls = sample.walls + Wall(id = "w5", startMm = PointMm(2500.0, 0.0), endMm = PointMm(2500.0, 4000.0))
        )
        val payload2 = FloorPlan3DSceneGenerator.generatePayload(edited2D)
        assertEquals(3.2, payload2.wallHeightM, 0.001)
        assertEquals(5, payload2.wallBlocks.size)
    }

    @Test
    fun check10_performanceWith600PlusObjectsAndLongSessionStability() {
        val walls = (0 until 320).map { i ->
            val x = (i % 20) * 3000.0
            val y = (i / 20) * 3000.0
            Wall(id = "pw_$i", startMm = PointMm(x, y), endMm = PointMm(x + 2500.0, y))
        }
        val furniture = (0 until 300).map { i ->
            val x = (i % 20) * 3000.0 + 1000.0
            val y = (i / 20) * 3000.0 + 1000.0
            com.example.model.FurnitureItem(id = "pf_$i", category = FurnitureCategory.SOFA, centerMm = PointMm(x, y))
        }
        val largeProject = Project(name = "Mega Floor", walls = walls, furniture = furniture)
        val cache = CanvasViewportCuller.buildCache(largeProject)
        assertEquals(620, cache.totalObjectCount)

        // Simulate 600 continuous camera pan/zoom frames (10s @ 60fps burst) and measure average frame culling cost
        val startNs = System.nanoTime()
        var totalVisible = 0
        for (frame in 0 until 600) {
            val cam = ViewportCamera(
                centerMmX = 2000.0 + (frame % 40) * 500.0,
                centerMmY = 2000.0 + (frame / 40) * 500.0,
                scalePxPerMm = 0.25f
            )
            val visibleRect = CanvasViewportCuller.visibleWorldRect(cam, 1080f, 2340f)
            totalVisible += CanvasViewportCuller.countVisibleObjects(cache, visibleRect)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgFrameMs = elapsedMs / 600.0
        assertTrue("Viewport culling must stay well under 16ms/frame (was ${avgFrameMs}ms)", avgFrameMs < 5.0)
        assertTrue("Average visible subset must stay small relative to 620 objects", (totalVisible / 600.0) < 40.0)
    }
}
