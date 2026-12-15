package com.example.data

import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectVersionDao
import com.example.data.local.ProjectVersionEntity
import com.example.data.sync.CloudSyncManager
import com.example.data.sync.ObjectConflictMerger
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.ProjectSettings
import com.example.model.ProjectVersion
import com.example.model.SyncIndicatorState
import com.example.model.TrashedProject
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.ceil

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val projectVersionDao: ProjectVersionDao,
    private val syncManager: CloudSyncManager,
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
) {
    private val projectAdapter = moshi.adapter(Project::class.java)

    val syncStatus: StateFlow<SyncIndicatorState> = syncManager.syncStatus
    val lastSyncError: StateFlow<String?> = syncManager.lastSyncError
    val activeUser: StateFlow<AuthUserInfo?> = syncManager.activeUser

    val projects: Flow<List<Project>> = projectDao.observeAllProjects().map { entities ->
        entities.mapNotNull { entity -> entity.toDomain() }
    }

    val trashedProjects: Flow<List<TrashedProject>> = projectDao.observeTrashedProjects().map { entities ->
        val now = System.currentTimeMillis()
        entities.mapNotNull { entity ->
            val domain = entity.toDomain() ?: return@mapNotNull null
            val deletedAt = entity.deletedAt ?: return@mapNotNull null
            val remainingMs = (deletedAt + TRASH_RETENTION_MS - now).coerceAtLeast(0L)
            val daysLeft = ceil(remainingMs.toDouble() / DAY_MS.toDouble()).toInt().coerceIn(0, TRASH_RETENTION_DAYS)
            TrashedProject(
                project = domain,
                deletedAt = deletedAt,
                daysRemaining = daysLeft
            )
        }
    }

    fun observeProject(id: String): Flow<Project?> = projectDao.observeProjectById(id).map { entity ->
        entity?.toDomain()
    }

    fun observeVersionHistory(projectId: String): Flow<List<ProjectVersion>> =
        projectVersionDao.observeVersionsForProject(projectId).map { list ->
            list.map { it.toDomainVersion() }
        }

    suspend fun getProject(id: String): Project? = withContext(Dispatchers.IO) {
        projectDao.getProjectById(id)?.takeIf { it.deletedAt == null }?.toDomain()
    }

    suspend fun createProject(
        name: String,
        initialSettings: ProjectSettings = ProjectSettings()
    ): Project = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val user = syncManager.activeUser.value
        val ownerId = user?.uid.orEmpty()
        val ownerEmail = user?.emailLower.orEmpty()
        val ownerName = user?.displayName.orEmpty()
        val profiles = if (user != null) {
            mapOf(
                user.uid to ProjectMemberProfile(
                    uid = user.uid,
                    email = ownerEmail,
                    displayName = ownerName,
                    photoUrl = user.photoUrl,
                    role = CollaboratorRole.OWNER.firestoreValue
                )
            )
        } else {
            emptyMap()
        }

        val project = Project(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "Untitled Apartment" },
            createdAt = now,
            updatedAt = now,
            settings = initialSettings,
            ownerId = ownerId,
            ownerEmail = ownerEmail,
            ownerName = ownerName,
            memberUids = listOfNotNull(ownerId.takeIf { it.isNotBlank() }),
            memberEmails = listOfNotNull(ownerEmail.takeIf { it.isNotBlank() }),
            memberProfiles = profiles
        )
        projectDao.upsertProject(project.toEntity())
        recordVersionSnapshotIfChanged(project, force = true)
        syncManager.enqueueUpsert(project.id)
        project
    }

    suspend fun saveProject(project: Project, recordVersion: Boolean = true): Project = withContext(Dispatchers.IO) {
        val previous = projectDao.getProjectById(project.id)?.toDomain()
        val stamped = ObjectConflictMerger.stampModifiedObjects(
            previous = previous,
            next = project,
            nowMs = System.currentTimeMillis()
        )
        projectDao.upsertProject(stamped.toEntity())
        if (recordVersion) {
            recordVersionSnapshotIfChanged(stamped, force = false)
        }
        syncManager.enqueueUpsert(stamped.id)
        stamped
    }

    suspend fun restoreVersion(projectId: String, versionId: Long): Project? = withContext(Dispatchers.IO) {
        val versionEntity = projectVersionDao.getVersionById(versionId) ?: return@withContext null
        if (versionEntity.projectId != projectId) return@withContext null
        val restoredPlan = runCatching { projectAdapter.fromJson(versionEntity.payloadJson) }.getOrNull()
            ?: return@withContext null
        val current = projectDao.getProjectById(projectId)?.toDomain()
        if (current != null) {
            // Preserve current state as a checkpoint before restoring so nothing is ever lost
            recordVersionSnapshotIfChanged(current, force = false)
        }
        val now = System.currentTimeMillis()
        val mergedMeta = if (current != null) {
            restoredPlan.copy(
                id = current.id,
                createdAt = current.createdAt,
                updatedAt = now,
                ownerId = current.ownerId,
                ownerEmail = current.ownerEmail,
                ownerName = current.ownerName,
                members = current.members,
                memberUids = current.memberUids,
                memberEmails = current.memberEmails,
                pendingRoles = current.pendingRoles,
                memberProfiles = current.memberProfiles
            )
        } else {
            restoredPlan.copy(id = projectId, updatedAt = now)
        }
        val stamped = ObjectConflictMerger.stampModifiedObjects(
            previous = current,
            next = mergedMeta,
            nowMs = now
        )
        projectDao.upsertProject(stamped.toEntity())
        recordVersionSnapshotIfChanged(stamped, force = true, customSummary = "Restored snapshot (${buildVersionSummary(stamped)})")
        syncManager.enqueueUpsert(stamped.id)
        stamped
    }

    suspend fun renameProject(projectId: String, newName: String) = withContext(Dispatchers.IO) {
        val existing = projectDao.getProjectById(projectId)?.toDomain() ?: return@withContext
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return@withContext
        val updated = existing.copy(
            name = trimmed,
            updatedAt = System.currentTimeMillis()
        )
        projectDao.upsertProject(updated.toEntity())
        syncManager.enqueueUpsert(updated.id)
    }

    suspend fun duplicateProject(projectId: String): Project? = withContext(Dispatchers.IO) {
        val existing = projectDao.getProjectById(projectId)?.toDomain() ?: return@withContext null
        val now = System.currentTimeMillis()
        val user = syncManager.activeUser.value
        val ownerId = user?.uid.orEmpty()
        val ownerEmail = user?.emailLower.orEmpty()
        val ownerName = user?.displayName.orEmpty()

        val copy = existing.copy(
            id = UUID.randomUUID().toString(),
            name = "${existing.name} (Copy)",
            createdAt = now,
            updatedAt = now,
            ownerId = ownerId,
            ownerEmail = ownerEmail,
            ownerName = ownerName,
            members = emptyMap(),
            memberUids = listOfNotNull(ownerId.takeIf { it.isNotBlank() }),
            memberEmails = listOfNotNull(ownerEmail.takeIf { it.isNotBlank() }),
            pendingRoles = emptyMap(),
            memberProfiles = if (user != null) {
                mapOf(
                    user.uid to ProjectMemberProfile(
                        uid = user.uid,
                        email = ownerEmail,
                        displayName = ownerName,
                        photoUrl = user.photoUrl,
                        role = CollaboratorRole.OWNER.firestoreValue
                    )
                )
            } else {
                emptyMap()
            },
            deletedObjectIds = emptyMap()
        )
        projectDao.upsertProject(copy.toEntity())
        recordVersionSnapshotIfChanged(copy, force = true)
        syncManager.enqueueUpsert(copy.id)
        copy
    }

    /**
     * Moves a project into local 30-day Trash for safe recovery.
     */
    suspend fun moveProjectToTrash(projectId: String) = withContext(Dispatchers.IO) {
        projectDao.markTrashed(projectId, System.currentTimeMillis())
        syncManager.enqueueDelete(projectId)
    }

    /**
     * Restores a trashed project back to active projects and re-syncs it to cloud.
     */
    suspend fun restoreProjectFromTrash(projectId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        projectDao.restoreFromTrash(projectId, now)
        syncManager.enqueueUpsert(projectId)
    }

    /**
     * Permanently removes a project and all its autosaved version snapshots.
     */
    suspend fun permanentlyDeleteProject(projectId: String) = withContext(Dispatchers.IO) {
        projectVersionDao.deleteVersionsForProject(projectId)
        projectDao.deleteProjectById(projectId)
        syncManager.enqueueDelete(projectId)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val trashed = projectDao.getTrashedProjectsOnce()
        for (entity in trashed) {
            projectVersionDao.deleteVersionsForProject(entity.id)
            projectDao.deleteProjectById(entity.id)
            syncManager.enqueueDelete(entity.id)
        }
    }

    suspend fun purgeExpiredTrash(nowMs: Long = System.currentTimeMillis()): Int = withContext(Dispatchers.IO) {
        val cutoff = nowMs - TRASH_RETENTION_MS
        val expiredIds = projectDao.getExpiredTrashIds(cutoff)
        for (id in expiredIds) {
            projectVersionDao.deleteVersionsForProject(id)
        }
        projectDao.purgeExpiredTrash(cutoff)
        expiredIds.size
    }

    suspend fun deleteProject(projectId: String) = moveProjectToTrash(projectId)

    private suspend fun recordVersionSnapshotIfChanged(
        project: Project,
        force: Boolean,
        customSummary: String? = null
    ) {
        val hash = computePlanContentHash(project)
        val latest = projectVersionDao.getLatestVersion(project.id)
        if (!force && latest != null && latest.contentHash == hash) {
            return
        }
        val entity = ProjectVersionEntity(
            projectId = project.id,
            savedAt = System.currentTimeMillis(),
            summary = customSummary ?: buildVersionSummary(project),
            wallCount = project.walls.size,
            roomCount = project.rooms.size,
            itemCount = project.openings.size + project.furniture.size + project.labels.size + project.dimensions.size,
            contentHash = hash,
            payloadJson = projectAdapter.toJson(project)
        )
        projectVersionDao.insertVersion(entity)
        projectVersionDao.pruneOldVersions(project.id, MAX_VERSION_HISTORY)
    }

    private fun computePlanContentHash(project: Project): Int {
        var result = project.name.hashCode()
        result = 31 * result + project.settings.hashCode()
        result = 31 * result + project.walls.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.openings.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.furniture.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.rooms.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.labels.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.freehandNotes.map { it.copy(updatedAtMs = 0L) }.hashCode()
        result = 31 * result + project.dimensions.map { it.copy(updatedAtMs = 0L) }.hashCode()
        return result
    }

    private fun buildVersionSummary(project: Project): String {
        val parts = mutableListOf<String>()
        parts.add("${project.walls.size} ${if (project.walls.size == 1) "wall" else "walls"}")
        if (project.rooms.isNotEmpty()) {
            parts.add("${project.rooms.size} ${if (project.rooms.size == 1) "room" else "rooms"}")
        }
        if (project.openings.isNotEmpty()) {
            parts.add("${project.openings.size} ${if (project.openings.size == 1) "opening" else "openings"}")
        }
        if (project.furniture.isNotEmpty()) {
            parts.add("${project.furniture.size} furniture")
        }
        return parts.joinToString(" · ")
    }

    private fun ProjectVersionEntity.toDomainVersion(): ProjectVersion = ProjectVersion(
        id = id,
        projectId = projectId,
        savedAt = savedAt,
        summary = summary,
        wallCount = wallCount,
        roomCount = roomCount,
        itemCount = itemCount
    )

    /**
     * Adds or updates a collaborator by Google account email (Owner only).
     */
    suspend fun addCollaborator(
        projectId: String,
        email: String,
        role: CollaboratorRole
    ): Result<Project> = withContext(Dispatchers.IO) {
        val existing = projectDao.getProjectById(projectId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        val user = syncManager.activeUser.value
        if (user != null && !existing.isOwnedBy(user.uid)) {
            return@withContext Result.failure(IllegalStateException("Only the owner can share this plan"))
        }

        val normalizedEmail = email.trim().lowercase()
        if (!isValidEmail(normalizedEmail)) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid Google email address"))
        }
        if (normalizedEmail == existing.ownerEmail.lowercase()) {
            return@withContext Result.failure(IllegalArgumentException("You are already the owner of this plan"))
        }

        val roleValue = if (role == CollaboratorRole.EDITOR) {
            CollaboratorRole.EDITOR.firestoreValue
        } else {
            CollaboratorRole.VIEWER.firestoreValue
        }

        // Check if collaborator already has a claimed UID profile (prefer non-blank UID)
        val matchingProfiles = existing.memberProfiles.values.filter {
            it.email.equals(normalizedEmail, ignoreCase = true)
        }
        val claimedProfile = matchingProfiles.firstOrNull { it.uid.isNotBlank() }
        val existingProfile = claimedProfile ?: matchingProfiles.firstOrNull()
        val claimedUid = claimedProfile?.uid?.takeIf { it.isNotBlank() }

        val nextMembers = existing.members.toMutableMap().apply {
            if (claimedUid != null) put(claimedUid, roleValue)
        }
        val nextPendingRoles = existing.pendingRoles.toMutableMap().apply {
            put(normalizedEmail, roleValue)
        }
        val nextMemberEmails = (existing.memberEmails + normalizedEmail).distinct()
        val nextProfiles = existing.memberProfiles.toMutableMap().apply {
            val profileKey = claimedUid ?: normalizedEmail
            if (claimedUid != null) {
                remove(normalizedEmail)
            }
            put(
                profileKey,
                ProjectMemberProfile(
                    uid = claimedUid.orEmpty(),
                    email = normalizedEmail,
                    displayName = existingProfile?.displayName?.takeIf { it.isNotBlank() }
                        ?: normalizedEmail.substringBefore("@"),
                    photoUrl = existingProfile?.photoUrl.orEmpty(),
                    role = roleValue
                )
            )
        }

        val updated = existing.copy(
            updatedAt = System.currentTimeMillis(),
            members = nextMembers,
            memberEmails = nextMemberEmails,
            pendingRoles = nextPendingRoles,
            memberProfiles = nextProfiles
        )
        projectDao.upsertProject(updated.toEntity())
        syncManager.enqueueSharingUpdate(updated.id)
        Result.success(updated)
    }

    suspend fun updateCollaboratorRole(
        projectId: String,
        email: String,
        newRole: CollaboratorRole
    ): Result<Project> = addCollaborator(projectId, email, newRole)

    suspend fun removeCollaborator(
        projectId: String,
        email: String
    ): Result<Project> = withContext(Dispatchers.IO) {
        val existing = projectDao.getProjectById(projectId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        val user = syncManager.activeUser.value
        if (user != null && !existing.isOwnedBy(user.uid)) {
            return@withContext Result.failure(IllegalStateException("Only the owner can remove members"))
        }

        val normalizedEmail = email.trim().lowercase()
        val uidsToRemove = buildSet {
            existing.memberProfiles.forEach { (key, profile) ->
                if (profile.email.equals(normalizedEmail, ignoreCase = true)) {
                    if (profile.uid.isNotBlank() && profile.uid != existing.ownerId) {
                        add(profile.uid)
                    }
                    if (!key.contains('@') && key.isNotBlank() && key != existing.ownerId) {
                        add(key)
                    }
                }
            }
        }

        val nextMembers = existing.members.toMutableMap().apply {
            uidsToRemove.forEach { remove(it) }
        }
        val nextMemberUids = existing.memberUids.filterNot { it in uidsToRemove }
        val nextMemberEmails = existing.memberEmails.filterNot { it.equals(normalizedEmail, ignoreCase = true) }
        val nextPendingRoles = existing.pendingRoles.toMutableMap().apply {
            remove(normalizedEmail)
        }
        val nextProfiles = existing.memberProfiles.filterValues {
            !it.email.equals(normalizedEmail, ignoreCase = true)
        }

        val updated = existing.copy(
            updatedAt = System.currentTimeMillis(),
            members = nextMembers,
            memberUids = nextMemberUids,
            memberEmails = nextMemberEmails,
            pendingRoles = nextPendingRoles,
            memberProfiles = nextProfiles
        )
        projectDao.upsertProject(updated.toEntity())
        syncManager.enqueueSharingUpdate(updated.id)
        Result.success(updated)
    }

    fun triggerSync() {
        syncManager.triggerFlush()
    }

    private fun isValidEmail(email: String): Boolean {
        val at = email.indexOf('@')
        val dot = email.lastIndexOf('.')
        return at > 0 && dot > at + 1 && dot < email.length - 1 && !email.contains(' ')
    }

    private fun Project.toEntity(): ProjectEntity {
        return ProjectEntity(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt,
            payloadJson = projectAdapter.toJson(this)
        )
    }

    private fun ProjectEntity.toDomain(): Project? {
        return runCatching {
            projectAdapter.fromJson(payloadJson)?.copy(
                id = id,
                name = name,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
        }.getOrNull()
    }

    companion object {
        const val MAX_VERSION_HISTORY = 20
        const val TRASH_RETENTION_DAYS = 30
        const val DAY_MS = 24L * 60L * 60L * 1000L
        const val TRASH_RETENTION_MS = TRASH_RETENTION_DAYS * DAY_MS
    }
}
