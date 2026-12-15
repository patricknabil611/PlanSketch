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

@JsonClass(generateAdapter = true)
data class ProjectSettings(
    val unitSystem: UnitSystem = UnitSystem.M,
    val gridSizeMm: Double = 100.0,
    val majorGridEveryN: Int = 5,
    val snapStep: SnapStep = SnapStep.CM_10,
    val angleSnapMode: AngleSnapMode = AngleSnapMode.SNAP_45,
    val defaultWallThicknessMm: Double = 150.0,
    val defaultWallHeightMm: Double = 2700.0,
    val dimensionDecimals: Int = 2,
    val showDimensionLabels: Boolean = true,
    val showRoomAreas: Boolean = true,
    val showGrid: Boolean = true
)

@JsonClass(generateAdapter = true)
data class Wall(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val startMm: PointMm,
    val endMm: PointMm,
    val thicknessMm: Double = 150.0,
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
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

enum class FurnitureCategory(
    val defaultName: String,
    val defaultWidthMm: Double,
    val defaultDepthMm: Double,
    val defaultColorArgb: Long
) {
    BED("Double Bed", 1600.0, 2000.0, 0xFF4F6D8A),
    SOFA("Sofa", 2200.0, 950.0, 0xFF3E7C71),
    DINING_TABLE("Dining Table", 1600.0, 900.0, 0xFF8C6239),
    KITCHEN_UNIT("Kitchen Unit", 1800.0, 600.0, 0xFF5A6572),
    TOILET("Toilet", 380.0, 680.0, 0xFF4A789C),
    SINK("Sink", 600.0, 450.0, 0xFF4A789C),
    BATH("Bathtub", 1700.0, 750.0, 0xFF3B82A6),
    WARDROBE("Wardrobe", 1500.0, 600.0, 0xFF7A5C48)
}

@JsonClass(generateAdapter = true)
data class FurnitureItem(
    val id: String = UUID.randomUUID().toString(),
    val category: FurnitureCategory,
    val name: String = category.defaultName,
    val centerMm: PointMm,
    val widthMm: Double = category.defaultWidthMm,
    val depthMm: Double = category.defaultDepthMm,
    val rotationDeg: Float = 0f,
    val colorArgb: Long = category.defaultColorArgb,
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class Room(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val polygonMm: List<PointMm>,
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
    val isLocked: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
data class DimensionLine(
    val id: String = UUID.randomUUID().toString(),
    val startMm: PointMm,
    val endMm: PointMm,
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
    SYNCED("Synced"),
    SYNCING("Syncing"),
    OFFLINE("Offline")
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
    val deletedObjectIds: Map<String, Long> = emptyMap()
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

    val wallSwatches: List<Pair<String, Long>> = listOf(
        "Architectural Ink" to WALL_SLATE,
        "Blueprint Blue" to WALL_COBALT,
        "Concrete Gray" to WALL_CONCRETE,
        "Brick Accent" to WALL_TERRACOTTA,
        "Structural Green" to WALL_EMERALD,
        "Partition Plum" to WALL_PLUM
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
}
