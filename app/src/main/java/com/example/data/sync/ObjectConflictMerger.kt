package com.example.data.sync

import com.example.model.DimensionLine
import com.example.model.FreehandNote
import com.example.model.FurnitureItem
import com.example.model.PlanLabel
import com.example.model.Project
import com.example.model.Room
import com.example.model.Wall
import com.example.model.WallOpening
import kotlin.math.max

/**
 * Pure per-object Last-Write-Wins (LWW) conflict resolver.
 * Merges every floor plan object (wall, opening, furniture, room, label, note, dimension)
 * independently by its object ID and `updatedAtMs` timestamp, along with per-object deletion
 * tombstones (`deletedObjectIds`), so concurrent collaborators never overwrite each other's
 * edits at the whole-project level.
 */
object ObjectConflictMerger {

    /**
     * Stamps `updatedAtMs = nowMs` ONLY on objects that were newly created or modified relative
     * to `previous`, and records tombstones in `deletedObjectIds` for objects removed in `next`.
     */
    fun stampModifiedObjects(
        previous: Project?,
        next: Project,
        nowMs: Long = System.currentTimeMillis()
    ): Project {
        if (previous == null) {
            return next.copy(
                updatedAt = nowMs,
                walls = next.walls.map { it.copy(updatedAtMs = nowMs) },
                openings = next.openings.map { it.copy(updatedAtMs = nowMs) },
                furniture = next.furniture.map { it.copy(updatedAtMs = nowMs) },
                rooms = next.rooms.map { it.copy(updatedAtMs = nowMs) },
                labels = next.labels.map { it.copy(updatedAtMs = nowMs) },
                freehandNotes = next.freehandNotes.map { it.copy(updatedAtMs = nowMs) },
                dimensions = next.dimensions.map { it.copy(updatedAtMs = nowMs) }
            )
        }

        val tombstones = next.deletedObjectIds.toMutableMap()

        val walls = stampList(
            prev = previous.walls,
            curr = next.walls,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val openings = stampList(
            prev = previous.openings,
            curr = next.openings,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val furniture = stampList(
            prev = previous.furniture,
            curr = next.furniture,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val rooms = stampList(
            prev = previous.rooms,
            curr = next.rooms,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val labels = stampList(
            prev = previous.labels,
            curr = next.labels,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val freehandNotes = stampList(
            prev = previous.freehandNotes,
            curr = next.freehandNotes,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )
        val dimensions = stampList(
            prev = previous.dimensions,
            curr = next.dimensions,
            idOf = { it.id },
            tsOf = { it.updatedAtMs },
            sameContent = { a, b -> a.copy(updatedAtMs = 0L) == b.copy(updatedAtMs = 0L) },
            withTs = { item, ts -> item.copy(updatedAtMs = ts) },
            nowMs = nowMs,
            tombstones = tombstones
        )

        // Keep tombstone map bounded within Firestore rules limit (<= 2000)
        val trimmedTombstones = if (tombstones.size > 1500) {
            tombstones.entries
                .sortedByDescending { it.value }
                .take(1500)
                .associate { it.key to it.value }
        } else {
            tombstones.toMap()
        }

        return next.copy(
            updatedAt = nowMs,
            walls = walls,
            openings = openings,
            furniture = furniture,
            rooms = rooms,
            labels = labels,
            freehandNotes = freehandNotes,
            dimensions = dimensions,
            deletedObjectIds = trimmedTombstones
        )
    }

    /**
     * Merges a local project copy with an incoming remote Firestore snapshot using per-object LWW.
     * Never discards a collaborator's wall/room/label edit just because another user edited a
     * different object more recently.
     */
    fun mergeProjects(
        local: Project,
        remote: Project,
        preferLocalSharing: Boolean = false
    ): Project {
        val mergedTombstones = mergeTombstones(local.deletedObjectIds, remote.deletedObjectIds)

        val mergedWalls = mergeObjectList(
            local = local.walls,
            remote = remote.walls,
            idOf = Wall::id,
            tsOf = Wall::updatedAtMs,
            tombstones = mergedTombstones
        )
        val validWallIds = mergedWalls.mapTo(HashSet()) { it.id }

        val mergedOpenings = mergeObjectList(
            local = local.openings,
            remote = remote.openings,
            idOf = WallOpening::id,
            tsOf = WallOpening::updatedAtMs,
            tombstones = mergedTombstones
        ).filter { it.wallId in validWallIds }

        val mergedFurniture = mergeObjectList(
            local = local.furniture,
            remote = remote.furniture,
            idOf = FurnitureItem::id,
            tsOf = FurnitureItem::updatedAtMs,
            tombstones = mergedTombstones
        )
        val mergedRooms = mergeObjectList(
            local = local.rooms,
            remote = remote.rooms,
            idOf = Room::id,
            tsOf = Room::updatedAtMs,
            tombstones = mergedTombstones
        )
        val mergedLabels = mergeObjectList(
            local = local.labels,
            remote = remote.labels,
            idOf = PlanLabel::id,
            tsOf = PlanLabel::updatedAtMs,
            tombstones = mergedTombstones
        )
        val mergedNotes = mergeObjectList(
            local = local.freehandNotes,
            remote = remote.freehandNotes,
            idOf = FreehandNote::id,
            tsOf = FreehandNote::updatedAtMs,
            tombstones = mergedTombstones
        )
        val mergedDimensions = mergeObjectList(
            local = local.dimensions,
            remote = remote.dimensions,
            idOf = DimensionLine::id,
            tsOf = DimensionLine::updatedAtMs,
            tombstones = mergedTombstones
        )

        val localNewerMeta = local.updatedAt > remote.updatedAt
        val useLocalAcl = preferLocalSharing && local.ownerId.isNotBlank()

        return Project(
            id = local.id,
            name = if (localNewerMeta) local.name else remote.name,
            createdAt = minOf(local.createdAt, remote.createdAt).takeIf { it > 0L } ?: remote.createdAt,
            updatedAt = max(local.updatedAt, remote.updatedAt),
            settings = if (localNewerMeta) local.settings else remote.settings,
            walls = mergedWalls,
            openings = mergedOpenings,
            furniture = mergedFurniture,
            rooms = mergedRooms,
            labels = mergedLabels,
            freehandNotes = mergedNotes,
            dimensions = mergedDimensions,
            ownerId = if (useLocalAcl) local.ownerId else remote.ownerId.ifBlank { local.ownerId },
            ownerEmail = if (useLocalAcl) local.ownerEmail else remote.ownerEmail.ifBlank { local.ownerEmail },
            ownerName = if (useLocalAcl) local.ownerName else remote.ownerName.ifBlank { local.ownerName },
            members = if (useLocalAcl) local.members else remote.members,
            memberUids = if (useLocalAcl) local.memberUids else remote.memberUids,
            memberEmails = if (useLocalAcl) local.memberEmails else remote.memberEmails,
            pendingRoles = if (useLocalAcl) local.pendingRoles else remote.pendingRoles,
            memberProfiles = if (useLocalAcl) local.memberProfiles else remote.memberProfiles,
            deletedObjectIds = mergedTombstones
        )
    }

    private fun <T> stampList(
        prev: List<T>,
        curr: List<T>,
        idOf: (T) -> String,
        tsOf: (T) -> Long,
        sameContent: (T, T) -> Boolean,
        withTs: (T, Long) -> T,
        nowMs: Long,
        tombstones: MutableMap<String, Long>
    ): List<T> {
        val prevById = prev.associateBy(idOf)
        val currIds = HashSet<String>(curr.size)

        val stamped = curr.map { item ->
            val id = idOf(item)
            currIds.add(id)
            val old = prevById[id]
            if (old == null || !sameContent(old, item)) {
                tombstones.remove(id)
                withTs(item, max(nowMs, tsOf(item)))
            } else {
                // Keep original timestamp unchanged so unrelated remote edits win cleanly
                withTs(item, tsOf(old))
            }
        }

        prevById.keys.forEach { oldId ->
            if (oldId !in currIds) {
                tombstones[oldId] = max(nowMs, tombstones[oldId] ?: 0L)
            }
        }

        return stamped
    }

    private fun mergeTombstones(
        local: Map<String, Long>,
        remote: Map<String, Long>
    ): Map<String, Long> {
        val result = HashMap<String, Long>(local.size + remote.size)
        local.forEach { (id, ts) -> result[id] = ts }
        remote.forEach { (id, ts) ->
            val existing = result[id]
            if (existing == null || ts > existing) {
                result[id] = ts
            }
        }
        return if (result.size > 1500) {
            result.entries
                .sortedByDescending { it.value }
                .take(1500)
                .associate { it.key to it.value }
        } else {
            result
        }
    }

    private fun <T> mergeObjectList(
        local: List<T>,
        remote: List<T>,
        idOf: (T) -> String,
        tsOf: (T) -> Long,
        tombstones: Map<String, Long>
    ): List<T> {
        val localById = local.associateBy(idOf)
        val remoteById = remote.associateBy(idOf)

        val orderedIds = LinkedHashSet<String>(local.size + remote.size)
        local.forEach { orderedIds.add(idOf(it)) }
        remote.forEach { orderedIds.add(idOf(it)) }

        val merged = ArrayList<T>(orderedIds.size)
        for (id in orderedIds) {
            val localItem = localById[id]
            val remoteItem = remoteById[id]
            val winner: T = when {
                localItem != null && remoteItem != null -> {
                    if (tsOf(localItem) > tsOf(remoteItem)) localItem else remoteItem
                }
                localItem != null -> localItem
                remoteItem != null -> remoteItem
                else -> continue
            }
            val deletedAt = tombstones[id]
            if (deletedAt != null && deletedAt >= tsOf(winner)) {
                continue
            }
            merged.add(winner)
        }
        return merged
    }
}
