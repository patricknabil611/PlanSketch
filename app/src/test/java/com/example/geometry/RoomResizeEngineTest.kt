package com.example.geometry

import com.example.model.DimensionLine
import com.example.model.OpeningKind
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.Room
import com.example.model.Wall
import com.example.model.WallOpening
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomResizeEngineTest {

    private fun buildBaseRectangularProject(): Project {
        // 4000mm (Width) x 3000mm (Length) room anchored at top-left (1000, 1000)
        // Top wall:    (1000, 1000) -> (5000, 1000)  (forward)
        // Right wall:  (5000, 1000) -> (5000, 4000)  (opposite width wall)
        // Bottom wall: (5000, 4000) -> (1000, 4000)  (reversed direction, opposite length wall)
        // Left wall:   (1000, 4000) -> (1000, 1000)
        val topWall = Wall(id = "w_top", startMm = PointMm(1000.0, 1000.0), endMm = PointMm(5000.0, 1000.0))
        val rightWall = Wall(id = "w_right", startMm = PointMm(5000.0, 1000.0), endMm = PointMm(5000.0, 4000.0))
        val bottomWall = Wall(id = "w_bottom", startMm = PointMm(5000.0, 4000.0), endMm = PointMm(1000.0, 4000.0))
        val leftWall = Wall(id = "w_left", startMm = PointMm(1000.0, 4000.0), endMm = PointMm(1000.0, 1000.0))
        // Exterior connected hall wall extending from top-right corner (5000, 1000) -> (8000, 1000)
        val hallTopWall = Wall(id = "w_hall", startMm = PointMm(5000.0, 1000.0), endMm = PointMm(8000.0, 1000.0))

        val room = Room(
            id = "r_main",
            name = "Bedroom",
            polygonMm = listOf(
                PointMm(1000.0, 1000.0),
                PointMm(5000.0, 1000.0),
                PointMm(5000.0, 4000.0),
                PointMm(1000.0, 4000.0)
            )
        )

        // Door on moving right wall at offset 1500mm (world y = 2500)
        val rightDoor = WallOpening(
            id = "d_right",
            wallId = "w_right",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1500.0,
            widthMm = 900.0
        )
        // Window on stretching top wall (forward direction) at offset 2000mm (world x = 3000)
        val topWindow = WallOpening(
            id = "win_top",
            wallId = "w_top",
            kind = OpeningKind.WINDOW,
            offsetAlongWallMm = 2000.0,
            widthMm = 1200.0
        )
        // Door on stretching bottom wall (reversed direction: start at x=5000, end at x=1000)
        // offset 1500mm from x=5000 -> world x = 3500
        val bottomDoor = WallOpening(
            id = "d_bottom",
            wallId = "w_bottom",
            kind = OpeningKind.DOOR,
            offsetAlongWallMm = 1500.0,
            widthMm = 900.0
        )

        val widthDim = DimensionLine(
            id = "dim_w",
            startMm = PointMm(1000.0, 1000.0),
            endMm = PointMm(5000.0, 1000.0)
        )

        return Project(
            name = "ResizeTest",
            walls = listOf(topWall, rightWall, bottomWall, leftWall, hallTopWall),
            openings = listOf(rightDoor, topWindow, bottomDoor),
            rooms = listOf(room),
            dimensions = listOf(widthDim)
        )
    }

    @Test
    fun analyzeRectangularRoomDistinguishesRectanglesFromNonRectangles() {
        // Rectangle with a collinear T-junction vertex along the top edge
        val rectWithMidpoint = listOf(
            PointMm(1000.0, 1000.0),
            PointMm(3000.0, 1000.0),
            PointMm(5000.0, 1000.0),
            PointMm(5000.0, 4000.0),
            PointMm(1000.0, 4000.0)
        )
        val metrics = RoomResizeEngine.analyzeRectangularRoom(rectWithMidpoint)
        assertNotNull("Rectangle with collinear midpoint must still be detected as rectangular", metrics)
        assertEquals(1000.0, metrics!!.topLeftMm.x, 0.01)
        assertEquals(1000.0, metrics.topLeftMm.y, 0.01)
        assertEquals(4000.0, metrics.widthMm, 0.01)
        assertEquals(3000.0, metrics.lengthMm, 0.01)
        assertEquals(12.0, metrics.areaSqM, 0.001)

        // Concave L-shaped room must return null (shows Area + Perimeter only)
        val lShape = listOf(
            PointMm(0.0, 0.0),
            PointMm(2000.0, 0.0),
            PointMm(2000.0, 2000.0),
            PointMm(4000.0, 2000.0),
            PointMm(4000.0, 4000.0),
            PointMm(0.0, 4000.0)
        )
        assertNull("L-shape must not be treated as rectangular", RoomResizeEngine.analyzeRectangularRoom(lShape))

        // Skewed trapezoid must return null
        val trapezoid = listOf(
            PointMm(0.0, 0.0),
            PointMm(4000.0, 0.0),
            PointMm(3400.0, 3000.0),
            PointMm(0.0, 3000.0)
        )
        assertNull("Trapezoid must not be treated as rectangular", RoomResizeEngine.analyzeRectangularRoom(trapezoid))
    }

    @Test
    fun resizeWidthKeepsTopLeftFixedMovesOppositeWallAndKeepsConnectedWallsAndOpeningsAttached() {
        val project = buildBaseRectangularProject()

        // Resize width from 4000mm -> 5500mm (+1500mm)
        val result = RoomResizeEngine.resizeRectangularRoom(
            project = project,
            roomId = "r_main",
            axis = RoomDimensionAxis.WIDTH,
            newDimensionMm = 5500.0
        )
        assertTrue("Expected resize to succeed", result is RoomResizeResult.Success)
        val updated = (result as RoomResizeResult.Success).project

        val room = updated.rooms.single()
        val metrics = RoomResizeEngine.analyzeRectangularRoom(room.polygonMm)!!
        assertEquals(1000.0, metrics.topLeftMm.x, 0.01)
        assertEquals(1000.0, metrics.topLeftMm.y, 0.01)
        assertEquals(5500.0, metrics.widthMm, 0.01)
        assertEquals(3000.0, metrics.lengthMm, 0.01)
        assertEquals(16.5, GeometryEngine.polygonAreaSqM(room.polygonMm), 0.001)

        // Left wall stays fixed at x = 1000
        val leftWall = updated.walls.first { it.id == "w_left" }
        assertEquals(1000.0, leftWall.startMm.x, 0.01)
        assertEquals(1000.0, leftWall.endMm.x, 0.01)

        // Opposite right wall translates cleanly to x = 6500
        val rightWall = updated.walls.first { it.id == "w_right" }
        assertEquals(6500.0, rightWall.startMm.x, 0.01)
        assertEquals(6500.0, rightWall.endMm.x, 0.01)

        // Top & bottom walls stretch to 5500mm and stay attached to corners
        val topWall = updated.walls.first { it.id == "w_top" }
        assertEquals(1000.0, topWall.startMm.x, 0.01)
        assertEquals(6500.0, topWall.endMm.x, 0.01)
        assertEquals(5500.0, topWall.lengthMm, 0.01)

        val bottomWall = updated.walls.first { it.id == "w_bottom" }
        assertEquals(6500.0, bottomWall.startMm.x, 0.01)
        assertEquals(1000.0, bottomWall.endMm.x, 0.01)
        assertEquals(5500.0, bottomWall.lengthMm, 0.01)

        // Connected exterior hall wall adjusts its start point from 5000 -> 6500 while keeping end at 8000
        val hallWall = updated.walls.first { it.id == "w_hall" }
        assertEquals(6500.0, hallWall.startMm.x, 0.01)
        assertEquals(8000.0, hallWall.endMm.x, 0.01)

        // Door on translating right wall rides along at offset 1500mm
        val rightDoor = updated.openings.first { it.id == "d_right" }
        assertEquals(1500.0, rightDoor.offsetAlongWallMm, 0.01)

        // Window on forward top wall stays at world x = 3000 -> offset 2000mm
        val topWindow = updated.openings.first { it.id == "win_top" }
        assertEquals(2000.0, topWindow.offsetAlongWallMm, 0.01)

        // Door on reversed bottom wall (start moved from x=5000 to x=6500) preserves world x = 3500 -> offset = 3000mm
        val bottomDoor = updated.openings.first { it.id == "d_bottom" }
        assertEquals(3000.0, bottomDoor.offsetAlongWallMm, 0.01)
        val bottomDoorGeom = ObjectSnapEngine.openingWorldGeometry(bottomDoor, bottomWall)!!
        assertEquals(3500.0, bottomDoorGeom.centerMm.x, 0.1)

        // Dimension line anchored to top wall updates to 5500mm
        assertEquals(5500.0, updated.dimensions.single().lengthMm, 0.01)
    }

    @Test
    fun resizeLengthKeepsTopLeftFixedAndMovesBottomWall() {
        val project = buildBaseRectangularProject()

        // Resize length from 3000mm -> 4500mm (+1500mm downward)
        val result = RoomResizeEngine.resizeRectangularRoom(
            project = project,
            roomId = "r_main",
            axis = RoomDimensionAxis.LENGTH,
            newDimensionMm = 4500.0
        )
        assertTrue(result is RoomResizeResult.Success)
        val updated = (result as RoomResizeResult.Success).project

        val metrics = RoomResizeEngine.analyzeRectangularRoom(updated.rooms.single().polygonMm)!!
        assertEquals(1000.0, metrics.topLeftMm.x, 0.01)
        assertEquals(1000.0, metrics.topLeftMm.y, 0.01)
        assertEquals(4000.0, metrics.widthMm, 0.01)
        assertEquals(4500.0, metrics.lengthMm, 0.01)
        assertEquals(18.0, GeometryEngine.polygonAreaSqM(updated.rooms.single().polygonMm), 0.001)

        // Top wall remains fixed at y = 1000; bottom wall moves to y = 5500
        assertEquals(1000.0, updated.walls.first { it.id == "w_top" }.startMm.y, 0.01)
        assertEquals(5500.0, updated.walls.first { it.id == "w_bottom" }.startMm.y, 0.01)
        assertEquals(5500.0, updated.walls.first { it.id == "w_bottom" }.endMm.y, 0.01)
    }

    @Test
    fun resizeRespectsLockedRoomLockedWallLockedOpeningAndAdjacentRooms() {
        val base = buildBaseRectangularProject()

        // 1. Locked room
        val lockedRoomProj = base.copy(rooms = base.rooms.map { it.copy(isLocked = true) })
        assertTrue(
            RoomResizeEngine.resizeRectangularRoom(lockedRoomProj, "r_main", RoomDimensionAxis.WIDTH, 5000.0)
                is RoomResizeResult.Blocked
        )

        // 2. Locked connected wall
        val lockedWallProj = base.copy(
            walls = base.walls.map { if (it.id == "w_right") it.copy(isLocked = true) else it }
        )
        assertTrue(
            RoomResizeEngine.resizeRectangularRoom(lockedWallProj, "r_main", RoomDimensionAxis.WIDTH, 5000.0)
                is RoomResizeResult.Blocked
        )

        // 3. Locked door on moving wall
        val lockedDoorProj = base.copy(
            openings = base.openings.map { if (it.id == "d_right") it.copy(isLocked = true) else it }
        )
        assertTrue(
            RoomResizeEngine.resizeRectangularRoom(lockedDoorProj, "r_main", RoomDimensionAxis.WIDTH, 5000.0)
                is RoomResizeResult.Blocked
        )

        // 4. Adjacent room sharing the right wall updates when unlocked, blocks when locked
        val adjacentRoom = Room(
            id = "r_adj",
            name = "Hallway",
            polygonMm = listOf(
                PointMm(5000.0, 1000.0),
                PointMm(8000.0, 1000.0),
                PointMm(8000.0, 4000.0),
                PointMm(5000.0, 4000.0)
            )
        )
        val withAdjacent = base.copy(rooms = base.rooms + adjacentRoom)
        val adjSuccess = RoomResizeEngine.resizeRectangularRoom(withAdjacent, "r_main", RoomDimensionAxis.WIDTH, 5000.0)
        assertTrue(adjSuccess is RoomResizeResult.Success)
        val updatedAdj = (adjSuccess as RoomResizeResult.Success).project.rooms.first { it.id == "r_adj" }
        // Adjacent room shrinks from 3m x 3m (9 m²) to 2m x 3m (6 m²)
        assertEquals(6.0, GeometryEngine.polygonAreaSqM(updatedAdj.polygonMm), 0.01)

        val withLockedAdjacent = base.copy(rooms = base.rooms + adjacentRoom.copy(isLocked = true))
        assertTrue(
            RoomResizeEngine.resizeRectangularRoom(withLockedAdjacent, "r_main", RoomDimensionAxis.WIDTH, 5000.0)
                is RoomResizeResult.Blocked
        )
    }
}
