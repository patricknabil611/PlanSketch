package com.example.viewer3d

import com.squareup.moshi.JsonClass

enum class CameraPreset3D(val label: String, val jsKey: String) {
    ISOMETRIC("Isometric", "isometric"),
    TOP("Top", "top"),
    WALKTHROUGH("Eye 160cm", "walkthrough")
}

data class Viewer3DOptions(
    val transparentWalls: Boolean = false,
    val showRoomLabels: Boolean = true,
    val showHeightLabels: Boolean = false,
    val nightMode: Boolean = false,
    val preset: CameraPreset3D = CameraPreset3D.ISOMETRIC
)

@JsonClass(generateAdapter = true)
data class Point2DM(
    val x: Double,
    val z: Double
)

@JsonClass(generateAdapter = true)
data class WallBlock3D(
    val wallId: String,
    val cx: Double,
    val cy: Double,
    val cz: Double,
    val lengthM: Double,
    val heightM: Double,
    val thicknessM: Double,
    val yawRad: Double,
    val colorHex: String,
    val wallTotalHeightM: Double = heightM,
    val wallMidX: Double = cx,
    val wallMidZ: Double = cz,
    val heightLabel: String = "",
    val isPrimaryLabelBlock: Boolean = false
)

@JsonClass(generateAdapter = true)
data class Door3D(
    val id: String,
    val wallId: String,
    val cx: Double,
    val cz: Double,
    val widthM: Double,
    val heightM: Double,
    val sillM: Double,
    val thicknessM: Double,
    val yawRad: Double,
    val swingSide: Int,
    val hingeAtStart: Boolean,
    val heightLabel: String = "",
    val colorHex: String? = null
)

@JsonClass(generateAdapter = true)
data class Window3D(
    val id: String,
    val wallId: String,
    val cx: Double,
    val cz: Double,
    val widthM: Double,
    val heightM: Double,
    val sillM: Double,
    val thicknessM: Double,
    val yawRad: Double,
    val heightLabel: String = "",
    val colorHex: String? = null
)

@JsonClass(generateAdapter = true)
data class RoomSlab3D(
    val id: String,
    val name: String,
    val areaLabel: String,
    val polygon: List<Point2DM>,
    val colorHex: String,
    val labelX: Double,
    val labelZ: Double,
    val ceilingHeightM: Double = 2.80,
    val heightLabel: String = ""
)

@JsonClass(generateAdapter = true)
data class Furniture3D(
    val id: String,
    val category: String,
    val name: String,
    val cx: Double,
    val cz: Double,
    val widthM: Double,
    val depthM: Double,
    val heightM: Double,
    val elevationM: Double = 0.0,
    val rotationRad: Double,
    val colorHex: String,
    val heightLabel: String = ""
)

@JsonClass(generateAdapter = true)
data class Scene3DPayload(
    val projectName: String,
    val wallHeightM: Double,
    val centerX: Double,
    val centerZ: Double,
    val spanM: Double,
    val walkthroughStartX: Double,
    val walkthroughStartZ: Double,
    val walkthroughLookX: Double,
    val walkthroughLookZ: Double,
    val wallBlocks: List<WallBlock3D>,
    val doors: List<Door3D>,
    val windows: List<Window3D>,
    val rooms: List<RoomSlab3D>,
    val furniture: List<Furniture3D>,
    val boardBackgroundHex: String = "#FFFFFF"
)
