package com.example

import androidx.compose.ui.geometry.Offset
import com.example.data.sync.ObjectConflictMerger
import com.example.export.ExportOptions
import com.example.export.ExportOutputFormat
import com.example.export.ExportResolutionPreset
import com.example.export.FloorPlanExportRenderer
import com.example.export.PdfOrientation
import com.example.export.PdfPaperSize
import com.example.geometry.CanvasViewportCuller
import com.example.geometry.GeometryEngine
import com.example.geometry.ObjectSnapEngine
import com.example.model.AlignOption
import com.example.model.AngleSnapMode
import com.example.model.DimensionLine
import com.example.model.DistributeOption
import com.example.model.EditorTool
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.SelectionTarget
import com.example.model.SnapStep
import com.example.model.StrokePointMm
import com.example.model.TrashedProject
import com.example.model.UnitSystem
import com.example.model.ViewportCamera
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.viewer3d.FloorPlan3DSceneGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryEngineTest {

    @Test
    fun shortWallStrokeUnder5CmIsDiscarded() {
        val raw = listOf(
            StrokePointMm(0.0, 0.0),
            StrokePointMm(25.0, 10.0),
            StrokePointMm(42.0, 5.0)
        )
        val snapped = GeometryEngine.computeSnappedWall(
            rawPoints = raw,
            existingWalls = emptyList(),
            settings = ProjectSettings(),
            endpointSnapToleranceMm = 120.0
        )
        assertNull("Stroke shorter than 50mm (5cm) must be discarded", snapped)
    }

    @Test
    fun wallStrokeSnapsToZeroFortyFiveNinetyAndFifteenDegreeSteps() {
        val settings45 = ProjectSettings(
            snapStep = SnapStep.CM_10,
            angleSnapMode = AngleSnapMode.SNAP_45
        )

        val horizontal = GeometryEngine.computeSnappedWall(
            rawPoints = listOf(StrokePointMm(12.0, 8.0), StrokePointMm(2985.0, 140.0)),
            existingWalls = emptyList(),
            settings = settings45,
            endpointSnapToleranceMm = 100.0
        )
        assertNotNull(horizontal)
        assertEquals(0, horizontal!!.snappedAngleDeg)
        assertEquals(horizontal.startMm.y, horizontal.endMm.y, 0.01)

        val diagonal = GeometryEngine.computeSnappedWall(
            rawPoints = listOf(StrokePointMm(0.0, 0.0), StrokePointMm(1020.0, 960.0)),
            existingWalls = emptyList(),
            settings = settings45,
            endpointSnapToleranceMm = 100.0
        )
        assertNotNull(diagonal)
        assertEquals(45, diagonal!!.snappedAngleDeg)

        val vertical = GeometryEngine.computeSnappedWall(
            rawPoints = listOf(StrokePointMm(0.0, 0.0), StrokePointMm(90.0, 2410.0)),
            existingWalls = emptyList(),
            settings = settings45,
            endpointSnapToleranceMm = 100.0
        )
        assertNotNull(vertical)
        assertEquals(90, vertical!!.snappedAngleDeg)
        assertEquals(vertical.startMm.x, vertical.endMm.x, 0.01)

        // 15-degree mode: ~28 degrees should snap to 30 degrees
        val settings15 = ProjectSettings(
            snapStep = SnapStep.MM_5,
            angleSnapMode = AngleSnapMode.SNAP_15
        )
        val thirtyDeg = GeometryEngine.computeSnappedWall(
            rawPoints = listOf(StrokePointMm(0.0, 0.0), StrokePointMm(1000.0, 540.0)),
            existingWalls = emptyList(),
            settings = settings15,
            endpointSnapToleranceMm = 50.0
        )
        assertNotNull(thirtyDeg)
        assertEquals(30, thirtyDeg!!.snappedAngleDeg)
    }

    @Test
    fun feetInchesAndDecimalsFormatAndParseAccurately() {
        // 3048 mm = exactly 10 ft 0 in
        assertEquals("10' 0\"", GeometryEngine.formatLength(3048.0, UnitSystem.FT_IN, decimals = 2))
        // 3505.2 mm = 11 ft 6 in
        assertEquals("11' 6\"", GeometryEngine.formatLength(3505.2, UnitSystem.FT_IN, decimals = 1))

        val parsedFtIn = GeometryEngine.parseLengthInputToMm("11' 6\"", UnitSystem.FT_IN)
        assertNotNull(parsedFtIn)
        assertEquals(3505.2, parsedFtIn!!, 0.1)

        // Decimals display-only rounding (0..3)
        assertEquals("3 m", GeometryEngine.formatLength(3456.7, UnitSystem.M, decimals = 0))
        assertEquals("3.5 m", GeometryEngine.formatLength(3456.7, UnitSystem.M, decimals = 1))
        assertEquals("3.46 m", GeometryEngine.formatLength(3456.7, UnitSystem.M, decimals = 2))
        assertEquals("3.457 m", GeometryEngine.formatLength(3456.7, UnitSystem.M, decimals = 3))
    }

    @Test
    fun exact3000mmWallDisplays3Point00m300cm3000mmAndStoredMmNeverChangesOnSettingsChange() {
        val rawStroke = listOf(
            StrokePointMm(0.0, 0.0),
            StrokePointMm(1500.0, 12.0),
            StrokePointMm(3000.0, 5.0)
        )
        val settingsM = ProjectSettings(
            unitSystem = UnitSystem.M,
            snapStep = SnapStep.CM_10,
            angleSnapMode = AngleSnapMode.SNAP_45,
            dimensionDecimals = 2
        )
        val snapped = GeometryEngine.computeSnappedWall(
            rawPoints = rawStroke,
            existingWalls = emptyList(),
            settings = settingsM,
            endpointSnapToleranceMm = 100.0
        )
        assertNotNull(snapped)
        val wall = Wall(startMm = snapped!!.startMm, endMm = snapped.endMm)
        assertEquals(3000.0, wall.lengthMm, 0.001)

        // Exact Check #2 display assertions across m, cm, mm
        assertEquals("3.00 m", GeometryEngine.formatLength(wall.lengthMm, UnitSystem.M, 2))
        assertEquals("300 cm", GeometryEngine.formatLength(wall.lengthMm, UnitSystem.CM, 2))
        assertEquals("3000 mm", GeometryEngine.formatLength(wall.lengthMm, UnitSystem.MM, 2))

        // Changing units/grid/decimals in settings never alters stored millimetre geometry
        val project = Project(name = "Accuracy", settings = settingsM, walls = listOf(wall))
        val updatedSettings = project.copy(
            settings = project.settings.copy(
                unitSystem = UnitSystem.CM,
                gridSizeMm = 250.0,
                dimensionDecimals = 1
            )
        )
        assertEquals(3000.0, updatedSettings.walls.single().lengthMm, 0.001)
        assertEquals("300 cm", GeometryEngine.formatLength(updatedSettings.walls.single().lengthMm, updatedSettings.settings.unitSystem, updatedSettings.settings.dimensionDecimals))
    }

    @Test
    fun calibrationUniformlyRescalesWholeProjectGeometry() {
        val original = Project(
            name = "Test",
            walls = listOf(
                Wall(startMm = PointMm(0.0, 0.0), endMm = PointMm(2000.0, 0.0)),
                Wall(startMm = PointMm(2000.0, 0.0), endMm = PointMm(2000.0, 1000.0))
            ),
            rooms = listOf(
                Room(
                    name = "Studio",
                    polygonMm = listOf(
                        PointMm(0.0, 0.0),
                        PointMm(2000.0, 0.0),
                        PointMm(2000.0, 1000.0),
                        PointMm(0.0, 1000.0)
                    )
                )
            ),
            dimensions = listOf(
                DimensionLine(startMm = PointMm(0.0, 0.0), endMm = PointMm(2000.0, 0.0))
            )
        )

        // Suppose the 2000 mm reference wall is actually 4000 mm in real life (factor = 2.0)
        val calibrated = GeometryEngine.calibrateProjectGeometry(
            project = original,
            anchorMm = PointMm(0.0, 0.0),
            scaleFactor = 2.0
        )

        assertEquals(4000.0, calibrated.walls[0].lengthMm, 0.001)
        assertEquals(2000.0, calibrated.walls[1].lengthMm, 0.001)
        // Area scales by factor^2: 2 m² -> 8 m²
        assertEquals(8.0, GeometryEngine.polygonAreaSqM(calibrated.rooms[0].polygonMm), 0.01)
        assertEquals(4000.0, calibrated.dimensions[0].lengthMm, 0.001)
    }

    @Test
    fun resizeWallFromStartSetsExactMillimetreLength() {
        val wall = Wall(startMm = PointMm(1000.0, 1000.0), endMm = PointMm(3000.0, 1000.0))
        val resized = GeometryEngine.resizeWallFromStart(wall, 4250.0)
        assertEquals(4250.0, resized.lengthMm, 0.001)
        assertEquals(5250.0, resized.endMm.x, 0.001)
        assertEquals(1000.0, resized.endMm.y, 0.001)
    }

    @Test
    fun closedRoomDetectionCalculatesExactAreaForSingleAndSplitRooms() {
        val walls = listOf(
            Wall(startMm = PointMm(0.0, 0.0), endMm = PointMm(5000.0, 0.0)),
            Wall(startMm = PointMm(5000.0, 0.0), endMm = PointMm(5000.0, 4000.0)),
            Wall(startMm = PointMm(5000.0, 4000.0), endMm = PointMm(0.0, 4000.0)),
            Wall(startMm = PointMm(0.0, 4000.0), endMm = PointMm(0.0, 0.0)),
            Wall(startMm = PointMm(3000.0, 0.0), endMm = PointMm(3000.0, 4000.0))
        )

        val leftPoly = GeometryEngine.findClosedRoomAtPoint(PointMm(1500.0, 2000.0), walls)
        assertNotNull("Expected left enclosed room", leftPoly)
        assertEquals(12.0, GeometryEngine.polygonAreaSqM(leftPoly!!), 0.02)

        val rightPoly = GeometryEngine.findClosedRoomAtPoint(PointMm(4000.0, 2000.0), walls)
        assertNotNull("Expected right enclosed room", rightPoly)
        assertEquals(8.0, GeometryEngine.polygonAreaSqM(rightPoly!!), 0.02)

        val outside = GeometryEngine.findClosedRoomAtPoint(PointMm(-500.0, 2000.0), walls)
        assertNull("Tapping outside closed walls should return null", outside)
    }

    @Test
    fun concaveLShapedRoomVisualCenterRemainsInsidePolygon() {
        val lPoly = listOf(
            PointMm(0.0, 0.0),
            PointMm(2000.0, 0.0),
            PointMm(2000.0, 2000.0),
            PointMm(4000.0, 2000.0),
            PointMm(4000.0, 4000.0),
            PointMm(0.0, 4000.0)
        )
        assertEquals(12.0, GeometryEngine.polygonAreaSqM(lPoly), 0.01)
        val center = GeometryEngine.polygonVisualCenterMm(lPoly)
        assertTrue("Visual center must stay inside concave L-room", GeometryEngine.isPointInPolygon(center, lPoly))
    }

    @Test
    fun viewportCameraRoundTripPreservesRealWorldMillimetres() {
        val cam = ViewportCamera(centerMmX = 1250.0, centerMmY = -800.0, scalePxPerMm = 0.25f)
        val original = PointMm(3450.0, 1920.0)
        val screen = cam.worldToScreen(original, canvasWidthPx = 1080f, canvasHeightPx = 2340f)
        val roundTrip = cam.screenToWorld(screen, canvasWidthPx = 1080f, canvasHeightPx = 2340f)
        assertEquals(original.x, roundTrip.x, 0.01)
        assertEquals(original.y, roundTrip.y, 0.01)

        val focal = Offset(420f, 960f)
        val worldBefore = cam.screenToWorld(focal, 1080f, 2340f)
        val zoomed = cam.panAndZoom(Offset.Zero, 1.5f, focal, 1080f, 2340f)
        val worldAfter = zoomed.screenToWorld(focal, 1080f, 2340f)
        assertEquals(worldBefore.x, worldAfter.x, 0.05)
        assertEquals(worldBefore.y, worldAfter.y, 0.05)
    }

    @Test
    fun doorProjectionClampsWithinWallAndFlipsSwingDirection() {
        val wall = Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(3000.0, 0.0))
        val clampedStart = ObjectSnapEngine.projectOffsetAlongWall(
            pointMm = PointMm(-500.0, 20.0),
            wall = wall,
            widthMm = 900.0,
            snapStepMm = 100.0
        )
        assertEquals(450.0, clampedStart, 0.1)

        val clampedEnd = ObjectSnapEngine.projectOffsetAlongWall(
            pointMm = PointMm(3500.0, 0.0),
            wall = wall,
            widthMm = 900.0,
            snapStepMm = 100.0
        )
        assertEquals(2550.0, clampedEnd, 0.1)

        val door = WallOpening(
            wallId = "w1",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1500.0,
            widthMm = 900.0,
            swingSide = 1
        )
        val geomPos = ObjectSnapEngine.openingWorldGeometry(door, wall)!!
        val geomNeg = ObjectSnapEngine.openingWorldGeometry(door.copy(swingSide = -1), wall)!!
        assertEquals(900.0, geomPos.openLeafTipMm.y, 0.01)
        assertEquals(-900.0, geomNeg.openLeafTipMm.y, 0.01)
    }

    @Test
    fun furnitureSnapsFlushToWallAndAlignsToNeighborWithGuides() {
        // Horizontal top wall at y = 0, thickness 200mm -> inner south face is at y = +100mm
        val topWall = Wall(
            id = "w_top",
            startMm = PointMm(0.0, 0.0),
            endMm = PointMm(4000.0, 0.0),
            thicknessMm = 200.0
        )
        val sofa = FurnitureItem(
            id = "sofa1",
            category = FurnitureCategory.SOFA,
            centerMm = PointMm(2000.0, 620.0), // depth=950 -> minY=145, within 180mm of wall face at y=100
            widthMm = 2000.0,
            depthMm = 950.0
        )
        val wallSnap = ObjectSnapEngine.snapFurniturePosition(
            candidate = sofa,
            walls = listOf(topWall),
            otherFurniture = emptyList(),
            snapToleranceMm = 120.0
        )
        // Flush with wall face (y=100): center.y = 100 + 950/2 = 575
        assertEquals(575.0, wallSnap.snappedCenterMm.y, 0.1)
        assertTrue("Expected a wall snap guide line", wallSnap.guides.any { it.isWallSnap })

        // Now snap a second object horizontally aligned to the first object's left edge
        val existing = sofa.copy(centerMm = PointMm(2000.0, 575.0)) // minX = 1000
        val table = FurnitureItem(
            id = "tbl1",
            category = FurnitureCategory.DINING_TABLE,
            centerMm = PointMm(1830.0, 2200.0), // width=1600 -> minX=1030, within 60mm of 1000
            widthMm = 1600.0,
            depthMm = 900.0
        )
        val objSnap = ObjectSnapEngine.snapFurniturePosition(
            candidate = table,
            walls = emptyList(),
            otherFurniture = listOf(existing),
            snapToleranceMm = 80.0
        )
        assertEquals(1800.0, objSnap.snappedCenterMm.x, 0.1)
        assertTrue("Expected an object alignment guide line", objSnap.guides.any { !it.isWallSnap })
    }

    @Test
    fun multiSelectAlignAndDistributePositionsItemsAccurately() {
        val f1 = FurnitureItem(id = "f1", category = FurnitureCategory.SINK, centerMm = PointMm(500.0, 500.0), widthMm = 400.0, depthMm = 400.0)
        val f2 = FurnitureItem(id = "f2", category = FurnitureCategory.SINK, centerMm = PointMm(1200.0, 900.0), widthMm = 400.0, depthMm = 400.0)
        val f3 = FurnitureItem(id = "f3", category = FurnitureCategory.SINK, centerMm = PointMm(2500.0, 1400.0), widthMm = 400.0, depthMm = 400.0)
        val project = Project(name = "AlignTest", furniture = listOf(f1, f2, f3))
        val targets = setOf(
            SelectionTarget.FurnitureTarget("f1"),
            SelectionTarget.FurnitureTarget("f2"),
            SelectionTarget.FurnitureTarget("f3")
        )

        val alignedTop = ObjectSnapEngine.alignTargets(project, targets, AlignOption.TOP)
        alignedTop.furniture.forEach { item ->
            assertEquals(500.0, item.centerMm.y, 0.01)
        }

        val distributed = ObjectSnapEngine.distributeTargets(alignedTop, targets, DistributeOption.HORIZONTAL)
        val sortedX = distributed.furniture.map { it.centerMm.x }.sorted()
        assertEquals(500.0, sortedX[0], 0.01)
        assertEquals(1500.0, sortedX[1], 0.01)
        assertEquals(2500.0, sortedX[2], 0.01)
    }

    @Test
    fun exportResolutionPresetsPdfSizesAndAutoFitMarginsComputeAccurately() {
        val project = Project(
            name = "ExportPlan",
            walls = listOf(
                Wall(startMm = PointMm(0.0, 0.0), endMm = PointMm(8000.0, 0.0)),
                Wall(startMm = PointMm(8000.0, 0.0), endMm = PointMm(8000.0, 5000.0)),
                Wall(startMm = PointMm(8000.0, 5000.0), endMm = PointMm(0.0, 5000.0)),
                Wall(startMm = PointMm(0.0, 5000.0), endMm = PointMm(0.0, 0.0))
            )
        )

        val stdDims = FloorPlanExportRenderer.computePngDimensions(
            project,
            ExportOptions(resolutionPreset = ExportResolutionPreset.STANDARD)
        )
        val hdDims = FloorPlanExportRenderer.computePngDimensions(
            project,
            ExportOptions(resolutionPreset = ExportResolutionPreset.HD_3X)
        )
        val ultraDims = FloorPlanExportRenderer.computePngDimensions(
            project,
            ExportOptions(resolutionPreset = ExportResolutionPreset.ULTRA_4X)
        )
        val customDims = FloorPlanExportRenderer.computePngDimensions(
            project,
            ExportOptions(resolutionPreset = ExportResolutionPreset.CUSTOM, customWidthPx = 2800)
        )
        assertEquals(1600, stdDims.first)
        assertEquals(3240, hdDims.first)
        assertEquals(4320, ultraDims.first)
        assertEquals(2800, customDims.first)
        assertTrue(ultraDims.second > hdDims.second && hdDims.second > stdDims.second)

        // PDF A4 Landscape vs A3 Portrait page point dimensions & auto-fit margins
        val a4Land = ExportOptions(
            format = ExportOutputFormat.PDF,
            paperSize = PdfPaperSize.A4,
            orientation = PdfOrientation.LANDSCAPE
        )
        assertEquals(842 to 595, a4Land.resolvedPdfSizePt())
        val a3Port = ExportOptions(
            format = ExportOutputFormat.PDF,
            paperSize = PdfPaperSize.A3,
            orientation = PdfOrientation.PORTRAIT
        )
        assertEquals(842 to 1191, a3Port.resolvedPdfSizePt())

        val (ptW, ptH) = a4Land.resolvedPdfSizePt()
        val (mmW, _) = a4Land.resolvedPdfSizeMm()
        val metrics = FloorPlanExportRenderer.computeLayoutMetrics(
            project = project,
            options = a4Land,
            canvasWidth = ptW.toFloat(),
            canvasHeight = ptH.toFloat(),
            physicalPageWidthMm = mmW
        )
        assertTrue(metrics.drawRectLeft > 0f && metrics.drawRectRight < ptW)
        assertTrue(metrics.drawRectBottom < ptH - metrics.titleBlockHeightPx)
        assertTrue(metrics.autoScaleLabel.startsWith("1 : "))

        val scaleBar = FloorPlanExportRenderer.computeScaleBarSpec(
            scaleUnitsPerMm = metrics.scaleUnitsPerMm,
            targetBarPx = 150f,
            unitSystem = UnitSystem.M
        )
        assertTrue(scaleBar.totalLengthMm >= 500.0)
        assertEquals(4, scaleBar.segmentCount)
    }

    @Test
    fun perObjectLwwConflictMergePreservesConcurrentEditsAndRespectsTombstones() {
        val baseWall = Wall(
            id = "w1",
            name = "North",
            startMm = PointMm(0.0, 0.0),
            endMm = PointMm(4000.0, 0.0),
            updatedAtMs = 1000L
        )
        val baseRoom = Room(
            id = "r1",
            name = "Living",
            polygonMm = listOf(PointMm(0.0, 0.0), PointMm(4000.0, 0.0), PointMm(4000.0, 3000.0)),
            updatedAtMs = 1000L
        )
        val baseLabel = PlanLabel(
            id = "l1",
            text = "Old Note",
            positionMm = PointMm(500.0, 500.0),
            updatedAtMs = 1000L
        )
        val base = Project(
            id = "proj-collab",
            name = "Loft",
            createdAt = 1000L,
            updatedAt = 1000L,
            walls = listOf(baseWall),
            rooms = listOf(baseRoom),
            labels = listOf(baseLabel)
        )

        // Device A edits wall w1 at t=2000 and deletes label l1 at t=2000
        val localEdited = ObjectConflictMerger.stampModifiedObjects(
            previous = base,
            next = base.copy(
                walls = listOf(baseWall.copy(name = "North Thick", thicknessMm = 240.0)),
                labels = emptyList()
            ),
            nowMs = 2000L
        )

        // Device B concurrently renames room r1 at t=2500 and adds a brand new wall w2 at t=2500
        // (while still holding older w1 at t=1000 and older l1 at t=1000)
        val remoteEdited = ObjectConflictMerger.stampModifiedObjects(
            previous = base,
            next = base.copy(
                walls = listOf(
                    baseWall,
                    Wall(id = "w2", name = "East", startMm = PointMm(4000.0, 0.0), endMm = PointMm(4000.0, 3000.0))
                ),
                rooms = listOf(baseRoom.copy(name = "Great Room"))
            ),
            nowMs = 2500L
        )

        val merged = ObjectConflictMerger.mergeProjects(localEdited, remoteEdited)

        // Both Device A's wall edit (t=2000 > t=1000) AND Device B's new wall (t=2500) survive!
        assertEquals(2, merged.walls.size)
        val mergedW1 = merged.walls.first { it.id == "w1" }
        assertEquals("North Thick", mergedW1.name)
        assertEquals(240.0, mergedW1.thicknessMm, 0.01)
        assertTrue(merged.walls.any { it.id == "w2" })

        // Device B's room rename (t=2500 > t=1000) wins!
        assertEquals("Great Room", merged.rooms.single().name)

        // Device A's deletion tombstone for l1 (t=2000 >= t=1000) prevents resurrection!
        assertTrue(merged.labels.isEmpty())
    }

    @Test
    fun scene3DGeneratorExtrudesWallsCutsDoorAndWindowOpeningsAndFurniture() {
        val wall = Wall(
            id = "w-south",
            startMm = PointMm(0.0, 0.0),
            endMm = PointMm(5000.0, 0.0),
            thicknessMm = 200.0
        )
        val door = WallOpening(
            id = "d1",
            wallId = "w-south",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1200.0,
            widthMm = 900.0,
            heightMm = 2100.0,
            sillHeightMm = 0.0
        )
        val window = WallOpening(
            id = "win1",
            wallId = "w-south",
            kind = OpeningKind.WINDOW,
            offsetAlongWallMm = 3500.0,
            widthMm = 1200.0,
            heightMm = 1200.0,
            sillHeightMm = 900.0
        )
        val room = Room(
            id = "r-living",
            name = "Living Room",
            polygonMm = listOf(
                PointMm(0.0, 0.0),
                PointMm(5000.0, 0.0),
                PointMm(5000.0, 4000.0),
                PointMm(0.0, 4000.0)
            )
        )
        val wardrobe = FurnitureItem(
            id = "f-wardrobe",
            category = FurnitureCategory.WARDROBE,
            centerMm = PointMm(2500.0, 2000.0),
            widthMm = 1500.0,
            depthMm = 600.0
        )
        val project = Project(
            name = "3D Test Flat",
            settings = ProjectSettings(defaultWallHeightMm = 2800.0),
            walls = listOf(wall),
            openings = listOf(door, window),
            rooms = listOf(room),
            furniture = listOf(wardrobe)
        )

        val payload = FloorPlan3DSceneGenerator.generatePayload(project)

        // Wall height matches ProjectSettings (2800 mm = 2.80 m)
        assertEquals(2.8, payload.wallHeightM, 0.001)
        assertEquals(1, payload.doors.size)
        assertEquals(1, payload.windows.size)
        assertEquals(0.9, payload.windows.single().sillM, 0.001)
        assertEquals(1.2, payload.windows.single().heightM, 0.001)

        // Expected wall blocks for 1 wall with 1 door (sill 0 -> lintel only) + 1 window (sill + lintel) + 3 piers = 6 blocks
        assertEquals(6, payload.wallBlocks.size)
        // Verify window spandrel below sill exists with height 0.9 m (cy = 0.45 m)
        assertTrue(
            payload.wallBlocks.any { blk ->
                kotlin.math.abs(blk.heightM - 0.9) < 0.01 && kotlin.math.abs(blk.cy - 0.45) < 0.01
            }
        )
        // Verify lintel above door & window exists with height 0.7 m (2.8 - 2.1)
        assertEquals(
            2,
            payload.wallBlocks.count { blk -> kotlin.math.abs(blk.heightM - 0.7) < 0.01 }
        )

        // Room floor slab & furniture default height
        assertEquals(1, payload.rooms.size)
        assertEquals("Living Room", payload.rooms.single().name)
        assertEquals(1, payload.furniture.size)
        assertEquals(2.1, payload.furniture.single().heightM, 0.001)
    }

    @Test
    fun viewportCullerRendersOnlyVisibleSubsetWith600PlusObjects() {
        // Build a large complex with 300 walls + 300 furniture items + 20 labels = 620 objects spread over 60m x 60m
        val walls = (0 until 300).map { i ->
            val col = i % 20
            val row = i / 20
            val x = col * 3000.0
            val y = row * 3000.0
            Wall(
                id = "w_$i",
                startMm = PointMm(x, y),
                endMm = PointMm(x + 2500.0, y)
            )
        }
        val furniture = (0 until 300).map { i ->
            val col = i % 20
            val row = i / 20
            FurnitureItem(
                id = "f_$i",
                category = FurnitureCategory.SOFA,
                centerMm = PointMm(col * 3000.0 + 1200.0, row * 3000.0 + 1200.0)
            )
        }
        val labels = (0 until 20).map { i ->
            PlanLabel(id = "l_$i", text = "Zone $i", positionMm = PointMm(i * 3000.0, 500.0))
        }
        val project = Project(
            name = "Large Building",
            walls = walls,
            furniture = furniture,
            labels = labels
        )

        val cache = CanvasViewportCuller.buildCache(project)
        assertEquals(620, cache.totalObjectCount)

        // Zoom in to a 4m x 6m room near (1500, 1500) on a 1080x2340 screen
        val zoomedCamera = ViewportCamera(
            centerMmX = 1500.0,
            centerMmY = 1500.0,
            scalePxPerMm = 0.25f
        )
        val visibleRect = CanvasViewportCuller.visibleWorldRect(zoomedCamera, 1080f, 2340f)
        val visibleCount = CanvasViewportCuller.countVisibleObjects(cache, visibleRect)

        assertTrue("Expected visible objects > 0", visibleCount > 0)
        assertTrue("Viewport culling must dramatically reduce rendered objects (got $visibleCount / 620)", visibleCount < 45)
    }

    @Test
    fun overlapHitTestFollowsExactPriorityOrder() {
        val wall = Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0))
        val door = WallOpening(
            id = "d1",
            wallId = "w1",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 2000.0,
            widthMm = 900.0
        )
        val label = PlanLabel(id = "l1", text = "Entry", positionMm = PointMm(2000.0, 0.0))
        val dim = DimensionLine(id = "dim1", startMm = PointMm(1000.0, 0.0), endMm = PointMm(3000.0, 0.0))
        val furn = FurnitureItem(
            id = "f1",
            category = FurnitureCategory.SOFA,
            centerMm = PointMm(2000.0, 0.0),
            widthMm = 1200.0,
            depthMm = 800.0
        )
        val note = com.example.model.FreehandNote(
            id = "n1",
            pointsMm = listOf(StrokePointMm(1600.0, 0.0), StrokePointMm(2400.0, 0.0))
        )
        val room = Room(
            id = "r1",
            name = "Hall",
            polygonMm = listOf(
                PointMm(0.0, -1000.0),
                PointMm(4000.0, -1000.0),
                PointMm(4000.0, 2000.0),
                PointMm(0.0, 2000.0)
            )
        )
        val project = Project(
            name = "OverlapPriority",
            walls = listOf(wall),
            openings = listOf(door),
            labels = listOf(label),
            dimensions = listOf(dim),
            furniture = listOf(furn),
            freehandNotes = listOf(note),
            rooms = listOf(room)
        )

        val ordered = ObjectSnapEngine.hitTestAllOrdered(project, PointMm(2000.0, 0.0), toleranceMm = 120.0)
        assertEquals(
            listOf(
                SelectionTarget.OpeningTarget("d1"),
                SelectionTarget.LabelTarget("l1"),
                SelectionTarget.DimensionTarget("dim1"),
                SelectionTarget.FurnitureTarget("f1"),
                SelectionTarget.WallTarget("w1"),
                SelectionTarget.NoteTarget("n1"),
                SelectionTarget.RoomTarget("r1")
            ),
            ordered
        )
    }

    @Test
    fun trashedProjectHolds30DayRecoveryMetadata() {
        val now = 1_700_000_000_000L
        val fiveDaysAgo = now - 5L * 86_400_000L
        val trashed = TrashedProject(
            project = Project(name = "Deleted Plan"),
            deletedAt = fiveDaysAgo,
            daysRemaining = 25
        )
        assertEquals(25, trashed.daysRemaining)
        assertEquals("Deleted Plan", trashed.project.name)
    }
}
