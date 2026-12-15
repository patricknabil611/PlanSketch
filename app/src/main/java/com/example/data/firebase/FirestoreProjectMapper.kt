package com.example.data.firebase

import com.example.model.AngleSnapMode
import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlanLabel
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.ProjectSettings
import com.example.model.Room
import com.example.model.SnapStep
import com.example.model.StrokePointMm
import com.example.model.UnitSystem
import com.example.model.Wall
import com.example.model.WallOpening
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue

/**
 * Maps Project domain models to and from native Firestore Maps and Lists.
 * Zero JSON strings are stored in Firestore; all numbers use safe Number coercion.
 */
object FirestoreProjectMapper {

    fun toCreateMap(project: Project): Map<String, Any> = mapOf(
        "ownerId" to project.ownerId,
        "ownerEmail" to project.ownerEmail.trim().lowercase(),
        "ownerName" to project.ownerName.take(120),
        "name" to project.name.trim().ifBlank { "Untitled Apartment" }.take(120),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
        "members" to project.members,
        "memberUids" to project.memberUids.distinct().take(50),
        "memberEmails" to project.memberEmails.map { it.trim().lowercase() }.distinct().take(50),
        "pendingRoles" to project.pendingRoles.mapKeys { it.key.trim().lowercase() },
        "memberProfiles" to project.memberProfiles.mapValues { (_, p) -> p.toMap() },
        "settings" to project.settings.toMap(),
        "walls" to project.walls.take(1000).map { it.toMap() },
        "openings" to project.openings.take(500).map { it.toMap() },
        "furniture" to project.furniture.take(500).map { it.toMap() },
        "rooms" to project.rooms.take(300).map { it.toMap() },
        "labels" to project.labels.take(500).map { it.toMap() },
        "freehandNotes" to project.freehandNotes.take(500).map { it.toMap() },
        "dimensions" to project.dimensions.take(500).map { it.toMap() },
        "deletedObjectIds" to project.deletedObjectIds
    )

    /**
     * Plan-only update map allowed for BOTH Owners and Editors (does not touch ACL fields).
     */
    fun toPlanUpdateMap(project: Project): Map<String, Any> = mapOf(
        "name" to project.name.trim().ifBlank { "Untitled Apartment" }.take(120),
        "settings" to project.settings.toMap(),
        "walls" to project.walls.take(1000).map { it.toMap() },
        "openings" to project.openings.take(500).map { it.toMap() },
        "furniture" to project.furniture.take(500).map { it.toMap() },
        "rooms" to project.rooms.take(300).map { it.toMap() },
        "labels" to project.labels.take(500).map { it.toMap() },
        "freehandNotes" to project.freehandNotes.take(500).map { it.toMap() },
        "dimensions" to project.dimensions.take(500).map { it.toMap() },
        "deletedObjectIds" to project.deletedObjectIds,
        "updatedAt" to FieldValue.serverTimestamp()
    )

    /**
     * Owner-only sharing/ACL update map.
     */
    fun toSharingUpdateMap(project: Project): Map<String, Any> = mapOf(
        "members" to project.members,
        "memberUids" to project.memberUids.distinct().take(50),
        "memberEmails" to project.memberEmails.map { it.trim().lowercase() }.distinct().take(50),
        "pendingRoles" to project.pendingRoles.mapKeys { it.key.trim().lowercase() },
        "memberProfiles" to project.memberProfiles.mapValues { (_, p) -> p.toMap() },
        "updatedAt" to FieldValue.serverTimestamp()
    )

    /**
     * Invited collaborator one-time claim map matching `isClaimingInvite()` in firestore.rules.
     */
    fun toClaimInviteMap(
        existing: Project,
        uid: String,
        emailLower: String,
        displayName: String,
        photoUrl: String,
        assignedRole: String
    ): Map<String, Any> {
        val nextMembers = existing.members.toMutableMap().apply { put(uid, assignedRole) }
        val nextUids = (existing.memberUids + uid).distinct().take(50)
        val nextProfiles = existing.memberProfiles.toMutableMap().apply {
            remove(emailLower)
            put(
                uid,
                ProjectMemberProfile(
                    uid = uid,
                    email = emailLower,
                    displayName = displayName.ifBlank { emailLower.substringBefore("@") },
                    photoUrl = photoUrl,
                    role = assignedRole
                )
            )
        }
        return mapOf(
            "members" to nextMembers,
            "memberUids" to nextUids,
            "memberProfiles" to nextProfiles.mapValues { (_, p) -> p.toMap() },
            "updatedAt" to FieldValue.serverTimestamp()
        )
    }

    fun fromSnapshot(doc: DocumentSnapshot): Project? {
        if (!doc.exists()) return null
        val data = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null

        val createdAtMs = (data["createdAt"] as? Timestamp)?.toDate()?.time
            ?: (data["createdAt"] as? Number)?.toLong()
            ?: System.currentTimeMillis()
        val updatedAtMs = (data["updatedAt"] as? Timestamp)?.toDate()?.time
            ?: (data["updatedAt"] as? Number)?.toLong()
            ?: createdAtMs

        val membersRaw = data["members"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val members = membersRaw.entries.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val role = v as? String ?: return@mapNotNull null
            key to role
        }.toMap()

        val pendingRaw = data["pendingRoles"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val pendingRoles = pendingRaw.entries.mapNotNull { (k, v) ->
            val key = (k as? String)?.trim()?.lowercase() ?: return@mapNotNull null
            val role = v as? String ?: return@mapNotNull null
            key to role
        }.toMap()

        val profilesRaw = data["memberProfiles"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val memberProfiles = profilesRaw.entries.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val map = v as? Map<*, *> ?: return@mapNotNull null
            key to map.toMemberProfile(key)
        }.toMap()

        val deletedRaw = data["deletedObjectIds"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val deletedObjectIds = deletedRaw.entries.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val ts = (v as? Number)?.toLong() ?: return@mapNotNull null
            key to ts
        }.toMap()

        return Project(
            id = doc.id,
            name = (data["name"] as? String)?.takeIf { it.isNotBlank() } ?: "Untitled Apartment",
            createdAt = createdAtMs,
            updatedAt = updatedAtMs,
            settings = (data["settings"] as? Map<*, *>)?.toProjectSettings() ?: ProjectSettings(),
            walls = (data["walls"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toWall() } ?: emptyList(),
            openings = (data["openings"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toOpening() } ?: emptyList(),
            furniture = (data["furniture"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toFurniture() } ?: emptyList(),
            rooms = (data["rooms"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toRoom() } ?: emptyList(),
            labels = (data["labels"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toLabel() } ?: emptyList(),
            freehandNotes = (data["freehandNotes"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toNote() } ?: emptyList(),
            dimensions = (data["dimensions"] as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.toDimension() } ?: emptyList(),
            ownerId = data["ownerId"] as? String ?: "",
            ownerEmail = (data["ownerEmail"] as? String ?: "").trim().lowercase(),
            ownerName = data["ownerName"] as? String ?: "",
            members = members,
            memberUids = (data["memberUids"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            memberEmails = (data["memberEmails"] as? List<*>)?.mapNotNull { (it as? String)?.trim()?.lowercase() } ?: emptyList(),
            pendingRoles = pendingRoles,
            memberProfiles = memberProfiles,
            deletedObjectIds = deletedObjectIds
        )
    }

    private fun ProjectMemberProfile.toMap(): Map<String, Any> = mapOf(
        "uid" to uid,
        "email" to email.trim().lowercase(),
        "displayName" to displayName.take(120),
        "photoUrl" to photoUrl.take(500),
        "role" to role
    )

    private fun Map<*, *>.toMemberProfile(fallbackKey: String): ProjectMemberProfile =
        ProjectMemberProfile(
            uid = this["uid"] as? String ?: "",
            email = (this["email"] as? String ?: fallbackKey).trim().lowercase(),
            displayName = this["displayName"] as? String
                ?: (this["email"] as? String ?: fallbackKey).substringBefore("@"),
            photoUrl = this["photoUrl"] as? String ?: "",
            role = this["role"] as? String ?: "viewer"
        )

    private fun ProjectSettings.toMap(): Map<String, Any> = mapOf(
        "unitSystem" to unitSystem.name,
        "gridSizeMm" to gridSizeMm,
        "majorGridEveryN" to majorGridEveryN,
        "snapStep" to snapStep.name,
        "angleSnapMode" to angleSnapMode.name,
        "defaultWallThicknessMm" to defaultWallThicknessMm,
        "defaultWallHeightMm" to defaultWallHeightMm,
        "dimensionDecimals" to dimensionDecimals,
        "showDimensionLabels" to showDimensionLabels,
        "showRoomAreas" to showRoomAreas,
        "showGrid" to showGrid
    )

    private fun Map<*, *>.toProjectSettings(): ProjectSettings = ProjectSettings(
        unitSystem = enumValueOrDefault(this["unitSystem"] as? String, UnitSystem.M),
        gridSizeMm = (this["gridSizeMm"] as? Number)?.toDouble() ?: 100.0,
        majorGridEveryN = (this["majorGridEveryN"] as? Number)?.toInt() ?: 5,
        snapStep = enumValueOrDefault(this["snapStep"] as? String, SnapStep.CM_10),
        angleSnapMode = enumValueOrDefault(this["angleSnapMode"] as? String, AngleSnapMode.SNAP_45),
        defaultWallThicknessMm = (this["defaultWallThicknessMm"] as? Number)?.toDouble() ?: 150.0,
        defaultWallHeightMm = (this["defaultWallHeightMm"] as? Number)?.toDouble() ?: 2700.0,
        dimensionDecimals = (this["dimensionDecimals"] as? Number)?.toInt() ?: 2,
        showDimensionLabels = this["showDimensionLabels"] as? Boolean ?: true,
        showRoomAreas = this["showRoomAreas"] as? Boolean ?: true,
        showGrid = this["showGrid"] as? Boolean ?: true
    )

    private fun Wall.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "startX" to startMm.x,
        "startY" to startMm.y,
        "endX" to endMm.x,
        "endY" to endMm.y,
        "thicknessMm" to thicknessMm,
        "colorArgb" to colorArgb,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toWall(): Wall? {
        val id = this["id"] as? String ?: return null
        return Wall(
            id = id,
            name = this["name"] as? String ?: "",
            startMm = PointMm(
                x = (this["startX"] as? Number)?.toDouble() ?: 0.0,
                y = (this["startY"] as? Number)?.toDouble() ?: 0.0
            ),
            endMm = PointMm(
                x = (this["endX"] as? Number)?.toDouble() ?: 0.0,
                y = (this["endY"] as? Number)?.toDouble() ?: 0.0
            ),
            thicknessMm = (this["thicknessMm"] as? Number)?.toDouble() ?: 150.0,
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: 0xFF1B263B,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun WallOpening.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "wallId" to wallId,
        "kind" to kind.name,
        "offsetAlongWallMm" to offsetAlongWallMm,
        "widthMm" to widthMm,
        "heightMm" to heightMm,
        "sillHeightMm" to sillHeightMm,
        "swingSide" to swingSide,
        "hingeAtStart" to hingeAtStart,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toOpening(): WallOpening? {
        val id = this["id"] as? String ?: return null
        val wallId = this["wallId"] as? String ?: return null
        val kind = enumValueOrDefault(this["kind"] as? String, OpeningKind.DOOR)
        return WallOpening(
            id = id,
            wallId = wallId,
            kind = kind,
            offsetAlongWallMm = (this["offsetAlongWallMm"] as? Number)?.toDouble() ?: 0.0,
            widthMm = (this["widthMm"] as? Number)?.toDouble() ?: 900.0,
            heightMm = (this["heightMm"] as? Number)?.toDouble() ?: 2100.0,
            sillHeightMm = (this["sillHeightMm"] as? Number)?.toDouble() ?: 0.0,
            swingSide = (this["swingSide"] as? Number)?.toInt() ?: 1,
            hingeAtStart = this["hingeAtStart"] as? Boolean ?: true,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun FurnitureItem.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "category" to category.name,
        "name" to name,
        "centerX" to centerMm.x,
        "centerY" to centerMm.y,
        "widthMm" to widthMm,
        "depthMm" to depthMm,
        "rotationDeg" to rotationDeg.toDouble(),
        "colorArgb" to colorArgb,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toFurniture(): FurnitureItem? {
        val id = this["id"] as? String ?: return null
        val category = enumValueOrDefault(this["category"] as? String, FurnitureCategory.BED)
        return FurnitureItem(
            id = id,
            category = category,
            name = this["name"] as? String ?: category.defaultName,
            centerMm = PointMm(
                x = (this["centerX"] as? Number)?.toDouble() ?: 0.0,
                y = (this["centerY"] as? Number)?.toDouble() ?: 0.0
            ),
            widthMm = (this["widthMm"] as? Number)?.toDouble() ?: category.defaultWidthMm,
            depthMm = (this["depthMm"] as? Number)?.toDouble() ?: category.defaultDepthMm,
            rotationDeg = (this["rotationDeg"] as? Number)?.toFloat() ?: 0f,
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: category.defaultColorArgb,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun Room.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "polygon" to polygonMm.map { mapOf("x" to it.x, "y" to it.y) },
        "colorArgb" to colorArgb,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toRoom(): Room? {
        val id = this["id"] as? String ?: return null
        val polygon = (this["polygon"] as? List<*>)?.mapNotNull { pt ->
            val m = pt as? Map<*, *> ?: return@mapNotNull null
            PointMm(
                x = (m["x"] as? Number)?.toDouble() ?: return@mapNotNull null,
                y = (m["y"] as? Number)?.toDouble() ?: return@mapNotNull null
            )
        } ?: emptyList()
        return Room(
            id = id,
            name = this["name"] as? String ?: "Room",
            polygonMm = polygon,
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: 0x45D4A373L,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun PlanLabel.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "text" to text,
        "x" to positionMm.x,
        "y" to positionMm.y,
        "fontSizeSp" to fontSizeSp.toDouble(),
        "colorArgb" to colorArgb,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toLabel(): PlanLabel? {
        val id = this["id"] as? String ?: return null
        return PlanLabel(
            id = id,
            text = this["text"] as? String ?: "",
            positionMm = PointMm(
                x = (this["x"] as? Number)?.toDouble() ?: 0.0,
                y = (this["y"] as? Number)?.toDouble() ?: 0.0
            ),
            fontSizeSp = (this["fontSizeSp"] as? Number)?.toFloat() ?: 14f,
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: 0xFF1B263B,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun FreehandNote.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "points" to pointsMm.map { mapOf("x" to it.x, "y" to it.y, "p" to it.pressure.toDouble()) },
        "colorArgb" to colorArgb,
        "baseWidthMm" to baseWidthMm,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toNote(): FreehandNote? {
        val id = this["id"] as? String ?: return null
        val pts = (this["points"] as? List<*>)?.mapNotNull { pt ->
            val m = pt as? Map<*, *> ?: return@mapNotNull null
            StrokePointMm(
                x = (m["x"] as? Number)?.toDouble() ?: return@mapNotNull null,
                y = (m["y"] as? Number)?.toDouble() ?: return@mapNotNull null,
                pressure = (m["p"] as? Number)?.toFloat() ?: 0.5f
            )
        } ?: emptyList()
        return FreehandNote(
            id = id,
            pointsMm = pts,
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: 0xFFD96B27,
            baseWidthMm = (this["baseWidthMm"] as? Number)?.toDouble() ?: 32.0,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private fun DimensionLine.toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "startX" to startMm.x,
        "startY" to startMm.y,
        "endX" to endMm.x,
        "endY" to endMm.y,
        "colorArgb" to colorArgb,
        "locked" to isLocked,
        "updatedAtMs" to updatedAtMs
    )

    private fun Map<*, *>.toDimension(): DimensionLine? {
        val id = this["id"] as? String ?: return null
        return DimensionLine(
            id = id,
            startMm = PointMm(
                x = (this["startX"] as? Number)?.toDouble() ?: 0.0,
                y = (this["startY"] as? Number)?.toDouble() ?: 0.0
            ),
            endMm = PointMm(
                x = (this["endX"] as? Number)?.toDouble() ?: 0.0,
                y = (this["endY"] as? Number)?.toDouble() ?: 0.0
            ),
            colorArgb = (this["colorArgb"] as? Number)?.toLong() ?: 0xFF0F5CE8,
            isLocked = this["locked"] as? Boolean ?: false,
            updatedAtMs = (this["updatedAtMs"] as? Number)?.toLong() ?: 0L
        )
    }

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String?, default: T): T {
        if (name == null) return default
        return runCatching { enumValueOf<T>(name) }.getOrDefault(default)
    }
}
