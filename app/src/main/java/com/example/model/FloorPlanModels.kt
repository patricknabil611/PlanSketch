package com.example.model

import com.squareup.moshi.JsonClass
import java.util.UUID
import kotlin.math.hypot

/**
 * Real-world 2D coordinate strictly in millimetres (mm).
 * Screen pixels are NEVER stored in the project data model.
 */
@JsonClass(generateAdapter = true)
data class PointMm(
    val x: Double,
    val y: Double
) {
    operator fun plus(other: PointMm): PointMm = PointMm(x + other.x, y + other.y)
    operator fun minus(other: PointMm): PointMm = PointMm(x - other.x, y - other.y)
    operator fun times(scalar: Double): PointMm = PointMm(x * scalar, y * scalar)
    fun distanceTo(other: PointMm): Double = hypot(other.x - x, other.y - y)
}

@JsonClass(generateAdapter = true)
data class StrokePointMm(
    val x: Double,
    val y: Double,
    val pressure: Float = 0.5f
) {
    fun toPointMm(): PointMm = PointMm(x, y)
}

enum class UnitSystem(val suffix: String, val displayName: String) {
    M("m", "Meters (m)"),
    CM("cm", "Centimeters (cm)"),
    MM("mm", "Millimeters (mm)"),
    FT_IN("ft/in", "Feet + Inches")
}

enum class SnapStep(val stepMm: Double?, val label: String) {
    MM_1(1.0, "1 mm"),
    MM_5(5.0, "5 mm"),
    CM_1(10.0, "1 cm"),
    CM_5(50.0, "5 cm"),
    CM_10(100.0, "10 cm"),
    OFF(null, "Off")
}

enum class AngleSnapMode(val stepDegrees: Double?, val label: String) {
    SNAP_45(45.0, "0° / 45° / 90°"),
    SNAP_15(15.0, "15° steps"),
    FREE(null, "Free")
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class PlansViewMode(val displayName: String) {
    GRID("Grid"),
    LIST("List")
}

enum class PlansSortOrder(val displayName: String, val shortLabel: String) {
    LAST_EDITED("Last edited", "Edited"),
    NAME("Name", "Name"),
    DATE_CREATED("Date created", "Created")
}

/**
 * Default vertical dimensions in real-world millimetres (mm).
 * Changing a default applies to newly created elements unless the user taps "Apply to existing".
 */
@JsonClass(generateAdapter = true)
data class DefaultHeightsMm(
    val ceilingHeightMm: Double = 2800.0,        // 280 cm
    val doorHeightMm: Double = 2100.0,           // 210 cm
    val doorElevationMm: Double = 0.0,           // 0 cm
    val windowHeightMm: Double = 1200.0,         // 120 cm
    val windowElevationMm: Double = 900.0,       // 90 cm
    val bedHeightMm: Double = 550.0,             // 55 cm
    val sofaHeightMm: Double = 850.0,            // 85 cm
    val diningTableHeightMm: Double = 750.0,     // 75 cm
    val chairHeightMm: Double = 900.0,           // 90 cm
    val wardrobeHeightMm: Double = 2200.0,       // 220 cm
    val kitchenBaseHeightMm: Double = 900.0,     // 90 cm
    val wallCabinetHeightMm: Double = 700.0,     // 70 cm
    val wallCabinetElevationMm: Double = 1450.0, // 145 cm
    val toiletHeightMm: Double = 780.0,          // 78 cm
    val sinkHeightMm: Double = 850.0,            // 85 cm
    val bathHeightMm: Double = 580.0,            // 58 cm
    val labelHeightMm: Double = 50.0,            // 5 cm
    val labelElevationMm: Double = 0.0,          // 0 cm
    val dimensionHeightMm: Double = 50.0,        // 5 cm
    val dimensionElevationMm: Double = 0.0,      // 0 cm
    val freehandHeightMm: Double = 50.0,         // 5 cm
    val freehandElevationMm: Double = 0.0        // 0 cm
) {
    fun heightFor(category: FurnitureCategory): Double = when (category) {
        FurnitureCategory.BED -> bedHeightMm
        FurnitureCategory.SOFA -> sofaHeightMm
        FurnitureCategory.DINING_TABLE -> diningTableHeightMm
        FurnitureCategory.CHAIR -> chairHeightMm
        FurnitureCategory.WARDROBE -> wardrobeHeightMm
        FurnitureCategory.KITCHEN_UNIT -> kitchenBaseHeightMm
        FurnitureCategory.WALL_CABINET -> wallCabinetHeightMm
        FurnitureCategory.TOILET -> toiletHeightMm
        FurnitureCategory.SINK -> sinkHeightMm
        FurnitureCategory.BATH -> bathHeightMm
    }

    fun elevationFor(category: FurnitureCategory): Double = when (category) {
        FurnitureCategory.WALL_CABINET -> wallCabinetElevationMm
        else -> 0.0
    }
}

enum class BoardBackgroundPreset(
    val displayName: String,
    val defaultColorArgb: Long
) {
    WHITE("White", 0xFFFFFFFFL),
    CREAM("Cream", 0xFFFAF6EEL),
    LIGHT_GREY("Light Grey", 0xFFECEFF1L),
    MINT("Mint", 0xFFEFF7F5L),
    DARK("Dark", 0xFF121B1AL),
    BLUEPRINT("Blueprint", 0xFF0A2A54L),
    CUSTOM("Custom", 0xFFFFFFFFL)
}

@JsonClass(generateAdapter = true)
data class ProjectSettings(
    val unitSystem: UnitSystem = UnitSystem.M,
    val gridSizeMm: Double = 100.0,
    val majorGridEveryN: Int = 5,
    val snapStep: SnapStep = SnapStep.CM_10,
    val angleSnapMode: AngleSnapMode = AngleSnapMode.SNAP_45,
    val defaultWallThicknessMm: Double = 150.0,
    val defaultWallHeightMm: Double = 2800.0,
    val defaultHeights: DefaultHeightsMm = DefaultHeightsMm(),
    val dimensionDecimals: Int = 2,
    val showDimensionLabels: Boolean = true,
    val showRoomAreas: Boolean = true,
    val showGrid: Boolean = true,
    val boardBackgroundPreset: BoardBackgroundPreset = BoardBackgroundPreset.WHITE,
    val boardBackgroundColorArgb: Long = 0xFFFFFFFFL
) {
    fun resolvedBoardBackgroundArgb(): Long =
        if (boardBackgroundPreset == BoardBackgroundPreset.CUSTOM) {
            ArchitecturalPalette.opaqueOf(boardBackgroundColorArgb)
        } else {
            boardBackgroundPreset.defaultColorArgb
        }
}

@JsonClass(generateAdapter = true)
data class Wall(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val startMm: PointMm,
    val endMm: PointMm,
    val thicknessMm: Double = 150.0,
    /** Explicit height override in mm (e.g. half wall). When null, follows the adjacent room's ceiling height. */
    val heightMm: Double? = null,
    val colorArgb: Long = ArchitecturalPalette.WALL_SLATE,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val lengthMm: Double
        get() = startMm.distanceTo(endMm)

    val midpointMm: PointMm
        get() = PointMm((startMm.x + endMm.x) / 2.0, (startMm.y + endMm.y) / 2.0)
}

enum class OpeningKind(val displayName: String) {
    DOOR("Door"),
    WINDOW("Window")
}

/**
 * Door or Window hosted on a wall. Stored strictly in real-world millimetres.
 * `offsetAlongWallMm` is the center position measured along the wall from `wall.startMm`.
 * `sillHeightMm` represents elevation from the floor to the bottom edge of the opening.
 */
@JsonClass(generateAdapter = true)
data class WallOpening(
    val id: String = UUID.randomUUID().toString(),
    val wallId: String,
    val kind: OpeningKind,
    val offsetAlongWallMm: Double,
    val widthMm: Double = if (kind == OpeningKind.DOOR) 900.0 else 1200.0,
    val heightMm: Double = if (kind == OpeningKind.DOOR) 2100.0 else 1200.0,
    val sillHeightMm: Double = if (kind == OpeningKind.DOOR) 0.0 else 900.0,
    val swingSide: Int = 1, // +1 or -1 relative to wall normal
    val hingeAtStart: Boolean = true,
    /** Optional custom figure colour (opaque ARGB). When null, uses the default opening colour. */
    val colorArgb: Long? = null,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

enum class FurnitureCategory(
    val defaultName: String,
    val defaultWidthMm: Double,
    val defaultDepthMm: Double,
    val defaultColorArgb: Long,
    val defaultHeightMm: Double,
    val defaultElevationMm: Double = 0.0
) {
    BED("Double Bed", 1600.0, 2000.0, 0xFF4F6D8A, 550.0, 0.0),
    SOFA("Sofa", 2200.0, 950.0, 0xFF3E7C71, 850.0, 0.0),
    DINING_TABLE("Dining Table", 1600.0, 900.0, 0xFF8C6239, 750.0, 0.0),
    CHAIR("Chair", 480.0, 480.0, 0xFF9C7248, 900.0, 0.0),
    KITCHEN_UNIT("Kitchen Unit", 1800.0, 600.0, 0xFF5A6572, 900.0, 0.0),
    WALL_CABINET("Wall Cabinet", 1200.0, 350.0, 0xFF4B6B7A, 700.0, 1450.0),
    TOILET("Toilet", 380.0, 680.0, 0xFF4A789C, 780.0, 0.0),
    SINK("Sink", 600.0, 450.0, 0xFF4A789C, 850.0, 0.0),
    BATH("Bathtub", 1700.0, 750.0, 0xFF3B82A6, 580.0, 0.0),
    WARDROBE("Wardrobe", 1500.0, 600.0, 0xFF7A5C48, 2200.0, 0.0)
}

enum class FurnitureLibraryTab(
    val items: List<FurnitureCategory>
) {
    BEDROOM(listOf(FurnitureCategory.BED, FurnitureCategory.WARDROBE)),
    LIVING(listOf(FurnitureCategory.SOFA)),
    KITCHEN(listOf(FurnitureCategory.KITCHEN_UNIT, FurnitureCategory.WALL_CABINET, FurnitureCategory.SINK)),
    DINING(listOf(FurnitureCategory.DINING_TABLE, FurnitureCategory.CHAIR)),
    BATHROOM(listOf(FurnitureCategory.TOILET, FurnitureCategory.BATH, FurnitureCategory.SINK))
}

@JsonClass(generateAdapter = true)
data class FurnitureItem(
    val id: String = UUID.randomUUID().toString(),
    val category: FurnitureCategory,
    val name: String = category.defaultName,
    val centerMm: PointMm,
    val widthMm: Double = category.defaultWidthMm,
    val depthMm: Double = category.defaultDepthMm,
    val heightMm: Double = category.defaultHeightMm,
    val elevationMm: Double = category.defaultElevationMm,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = category.defaultColorArgb,
    val fillOpacity: Float = ArchitecturalPalette.DEFAULT_FURNITURE_FILL_OPACITY,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class Room(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val polygonMm: List<PointMm>,
    val ceilingHeightMm: Double = 2800.0,
    val colorArgb: Long = ArchitecturalPalette.FLOOR_OAK,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class PlanLabel(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val positionMm: PointMm,
    val fontSizeSp: Float = 14f,
    val heightMm: Double = 50.0,
    val elevationMm: Double = 0.0,
    val colorArgb: Long = ArchitecturalPalette.WALL_SLATE,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class FreehandNote(
    val id: String = UUID.randomUUID().toString(),
    val pointsMm: List<StrokePointMm>,
    val colorArgb: Long = ArchitecturalPalette.NOTE_TERRACOTTA,
    val baseWidthMm: Double = 32.0,
    val heightMm: Double = 50.0,
    val elevationMm: Double = 0.0,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class DimensionLine(
    val id: String = UUID.randomUUID().toString(),
    val startMm: PointMm,
    val endMm: PointMm,
    val heightMm: Double = 50.0,
    val elevationMm: Double = 0.0,
    val colorArgb: Long = ArchitecturalPalette.WALL_COBALT,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val lengthMm: Double
        get() = startMm.distanceTo(endMm)
}

enum class CollaboratorRole(val firestoreValue: String, val label: String) {
    OWNER("owner", "Owner"),
    EDITOR("editor", "Editor"),
    VIEWER("viewer", "Viewer");

    companion object {
        fun fromFirestore(value: String?): CollaboratorRole = when (value?.lowercase()) {
            "owner" -> OWNER
            "editor" -> EDITOR
            else -> VIEWER
        }
    }
}

enum class SyncIndicatorState(val label: String) {
    SAVED_ON_DEVICE("Saved on device"),
    SYNCING("Syncing"),
    SYNCED("Synced"),
    SYNC_FAILED("Sync failed")
}

data class AuthUserInfo(
    val uid: String,
    val email: String,
    val displayName: String,
    val photoUrl: String = ""
) {
    val emailLower: String get() = email.trim().lowercase()
}

@JsonClass(generateAdapter = true)
data class ProjectMemberProfile(
    val uid: String = "",
    val email: String,
    val displayName: String,
    val photoUrl: String = "",
    val role: String = CollaboratorRole.VIEWER.firestoreValue
)

/**
 * Core Project schema stored strictly in real-world millimetres.
 * Includes collaboration ACL metadata and per-object deletion tombstones for LWW conflict resolution.
 */
@JsonClass(generateAdapter = true)
data class Project(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val settings: ProjectSettings = ProjectSettings(),
    val walls: List<Wall> = emptyList(),
    val openings: List<WallOpening> = emptyList(),
    val furniture: List<FurnitureItem> = emptyList(),
    val rooms: List<Room> = emptyList(),
    val labels: List<PlanLabel> = emptyList(),
    val freehandNotes: List<FreehandNote> = emptyList(),
    val dimensions: List<DimensionLine> = emptyList(),
    val ownerId: String = "",
    val ownerEmail: String = "",
    val ownerName: String = "",
    val members: Map<String, String> = emptyMap(),
    val memberUids: List<String> = emptyList(),
    val memberEmails: List<String> = emptyList(),
    val pendingRoles: Map<String, String> = emptyMap(),
    val memberProfiles: Map<String, ProjectMemberProfile> = emptyMap(),
    val deletedObjectIds: Map<String, Long> = emptyMap(),
    val isLocalOnly: Boolean = false
) {
    fun isOwnedBy(uid: String): Boolean = ownerId.isBlank() || ownerId == uid

    fun roleFor(uid: String, email: String): CollaboratorRole {
        if (isOwnedBy(uid)) return CollaboratorRole.OWNER
        val byUid = members[uid]
        if (byUid != null) return CollaboratorRole.fromFirestore(byUid)
        val byEmail = pendingRoles[email.trim().lowercase()]
        if (byEmail != null) return CollaboratorRole.fromFirestore(byEmail)
        return CollaboratorRole.VIEWER
    }

    fun canEdit(uid: String, email: String): Boolean {
        val role = roleFor(uid, email)
        return role == CollaboratorRole.OWNER || role == CollaboratorRole.EDITOR
    }

    fun isSharedPlan(currentUserUid: String? = null): Boolean {
        if (currentUserUid != null && !isOwnedBy(currentUserUid)) return true
        if (members.keys.any { it.isNotBlank() && it != ownerId }) return true
        if (pendingRoles.keys.any { it.isNotBlank() && !it.equals(ownerEmail, ignoreCase = true) }) return true
        if (memberEmails.any { it.isNotBlank() && !it.equals(ownerEmail, ignoreCase = true) }) return true
        return false
    }

    fun collaboratorProfiles(): List<ProjectMemberProfile> {
        val byEmail = linkedMapOf<String, ProjectMemberProfile>()
        if (ownerEmail.isNotBlank() || ownerName.isNotBlank()) {
            val key = ownerEmail.trim().lowercase().ifBlank { ownerId }
            byEmail[key] = ProjectMemberProfile(
                uid = ownerId,
                email = ownerEmail,
                displayName = ownerName.ifBlank { ownerEmail.substringBefore("@") },
                photoUrl = memberProfiles[ownerId]?.photoUrl.orEmpty(),
                role = CollaboratorRole.OWNER.firestoreValue
            )
        }
        memberProfiles.values.forEach { profile ->
            val key = profile.email.trim().lowercase().ifBlank { profile.uid }
            if (key.isNotBlank() && key !in byEmail) {
                byEmail[key] = profile
            }
        }
        pendingRoles.forEach { (email, role) ->
            val key = email.trim().lowercase()
            if (key.isNotBlank() && key !in byEmail) {
                byEmail[key] = ProjectMemberProfile(
                    uid = "",
                    email = key,
                    displayName = key.substringBefore("@"),
                    role = role
                )
            }
        }
        return byEmail.values.toList()
    }
}

enum class EditorTool {
    SELECT,
    WALL,
    DOOR,
    WINDOW,
    ROOM,
    DIMENSION,
    FREEHAND,
    LABEL,
    ERASER,
    CALIBRATE
}

enum class AlignOption(val label: String) {
    LEFT("Left"),
    CENTER_H("Center H"),
    RIGHT("Right"),
    TOP("Top"),
    MIDDLE_V("Middle V"),
    BOTTOM("Bottom")
}

enum class DistributeOption(val label: String) {
    HORIZONTAL("Distribute H"),
    VERTICAL("Distribute V")
}

data class AlignmentGuideLine(
    val startMm: PointMm,
    val endMm: PointMm,
    val isWallSnap: Boolean = false
)

sealed interface SelectionTarget {
    data class WallTarget(val wallId: String) : SelectionTarget
    data class OpeningTarget(val openingId: String) : SelectionTarget
    data class FurnitureTarget(val furnitureId: String) : SelectionTarget
    data class RoomTarget(val roomId: String) : SelectionTarget
    data class LabelTarget(val labelId: String) : SelectionTarget
    data class NoteTarget(val noteId: String) : SelectionTarget
    data class DimensionTarget(val dimensionId: String) : SelectionTarget
}

object ArchitecturalPalette {
    // Wall & stroke swatches (opaque ARGB)
    const val WALL_SLATE = 0xFF1B263B
    const val WALL_COBALT = 0xFF0F5CE8
    const val WALL_CONCRETE = 0xFF52606D
    const val WALL_TERRACOTTA = 0xFFC2592B
    const val WALL_EMERALD = 0xFF1D6F5B
    const val WALL_PLUM = 0xFF6B3FA0

    const val NOTE_TERRACOTTA = 0xFFD96B27
    const val DEFAULT_DOOR_COLOR = 0xFF8C5A3CL
    const val DEFAULT_WINDOW_COLOR = 0xFF147D73L
    const val DEFAULT_FURNITURE_FILL_OPACITY = 0.22f
    const val DEFAULT_ROOM_FILL_OPACITY = 0.27f

    val wallSwatches: List<Pair<String, Long>> = listOf(
        "Architectural Ink" to WALL_SLATE,
        "Blueprint Blue" to WALL_COBALT,
        "Concrete Gray" to WALL_CONCRETE,
        "Brick Accent" to WALL_TERRACOTTA,
        "Structural Green" to WALL_EMERALD,
        "Partition Plum" to WALL_PLUM
    )

    val figureSwatches: List<Pair<String, Long>> = listOf(
        "Architectural Ink" to WALL_SLATE,
        "Studio Teal" to 0xFF0B6E66L,
        "Blueprint Blue" to WALL_COBALT,
        "Concrete Gray" to WALL_CONCRETE,
        "Warm Timber" to DEFAULT_DOOR_COLOR,
        "Brick Accent" to WALL_TERRACOTTA,
        "Structural Green" to WALL_EMERALD,
        "Partition Plum" to WALL_PLUM,
        "Crimson Accent" to 0xFFC62828L,
        "Amber Ochre" to 0xFFD97706L,
        "Sky Steel" to 0xFF2B7CB3L,
        "Chalk White" to 0xFFF8FAFAL
    )

    // Architectural room floor colors (translucent fills for crisp floor-plan readability)
    const val FLOOR_OAK = 0x45D4A373L
    const val FLOOR_ASH = 0x45C8B69EL
    const val FLOOR_TILE_SKY = 0x403B82F6L
    const val FLOOR_SLATE = 0x4064748BL
    const val FLOOR_SAGE = 0x4022C55EL
    const val FLOOR_TERRACOTTA = 0x45EA580CL
    const val FLOOR_MARBLE = 0x4894A3B8L
    const val FLOOR_TEAL = 0x400D9488L
    const val FLOOR_ROSE = 0x40E11D48L
    const val FLOOR_INDIGO = 0x406366F1L

    // Keep legacy alias for smooth code references
    const val ROOM_COBALT = FLOOR_TILE_SKY

    val roomSwatches: List<Pair<String, Long>> = listOf(
        "Warm Oak" to FLOOR_OAK,
        "Light Ash" to FLOOR_ASH,
        "Sky Tile" to FLOOR_TILE_SKY,
        "Slate Stone" to FLOOR_SLATE,
        "Garden Sage" to FLOOR_SAGE,
        "Terracotta" to FLOOR_TERRACOTTA,
        "Cool Marble" to FLOOR_MARBLE,
        "Studio Teal" to FLOOR_TEAL,
        "Soft Rose" to FLOOR_ROSE,
        "Muted Indigo" to FLOOR_INDIGO
    )

    val quickRoomNames: List<String> = listOf(
        "Living Room",
        "Bedroom",
        "Kitchen",
        "Bathroom",
        "Hallway",
        "Study",
        "Balcony",
        "Dining"
    )

    fun defaultColorForOpening(kind: OpeningKind): Long =
        if (kind == OpeningKind.DOOR) DEFAULT_DOOR_COLOR else DEFAULT_WINDOW_COLOR

    fun opaqueOf(argb: Long): Long = 0xFF000000L or (argb and 0x00FFFFFFL)

    fun opacityOf(argb: Long): Float = (((argb ushr 24) and 0xFFL).toFloat() / 255f).coerceIn(0f, 1f)

    fun withOpacity(argb: Long, opacity: Float): Long {
        val alpha = (opacity.coerceIn(0.05f, 1f) * 255f).toInt().coerceIn(13, 255)
        return (alpha.toLong() shl 24) or (argb and 0x00FFFFFFL)
    }

    fun formatHex(argb: Long): String {
        val rgb = (argb and 0x00FFFFFFL).toInt()
        return String.format("#%06X", rgb)
    }

    fun parseHex(input: String): Long? {
        val cleaned = input.trim().removePrefix("#").uppercase()
        val expanded = when (cleaned.length) {
            3 -> "${cleaned[0]}${cleaned[0]}${cleaned[1]}${cleaned[1]}${cleaned[2]}${cleaned[2]}"
            6 -> cleaned
            8 -> cleaned.substring(2) // accept AARRGGBB -> take RGB
            else -> return null
        }
        val rgb = expanded.toLongOrNull(16) ?: return null
        return 0xFF000000L or (rgb and 0x00FFFFFFL)
    }
}
