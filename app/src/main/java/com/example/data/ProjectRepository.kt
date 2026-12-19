package com.example.data

import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectStorageScope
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
import kotlinx.coroutines.flow.combine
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
    val pendingSyncCount: StateFlow<Int> = syncManager.pendingSyncCount
    val conflictNotice: StateFlow<String?> = syncManager.conflictNotice

    /**
     * Strictly scoped visible plans:
     * - Guest mode (`activeUser == null`): ONLY GUEST and pre-migration LEGACY plans. Never shows any Google account's plans.
     * - Signed-in mode (`activeUser == user`): ONLY ACCOUNT plans for `user.uid` plus device-only GUEST plans kept on device.
     *   A different Google account can NEVER see another account's plans.
     */
    val projects: Flow<List<Project>> = combine(
        projectDao.observeAllProjects(),
        syncManager.activeUser
    ) { entities, user ->
        entities.mapNotNull { entity ->
            if (!isEntityVisibleForUser(entity, user)) return@mapNotNull null
            entity.toDomain()
        }
    }

    val trashedProjects: Flow<List<TrashedProject>> = combine(
        projectDao.observeTrashedProjects(),
        syncManager.activeUser
    ) { entities, user ->
        val now = System.currentTimeMillis()
        entities.mapNotNull { entity ->
            if (!isEntityVisibleForUser(entity, user)) return@mapNotNull null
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

    fun observeProject(id: String): Flow<Project?> = combine(
        projectDao.observeProjectById(id),
        syncManager.activeUser
    ) { entity, user ->
        if (entity == null || !isEntityVisibleForUser(entity, user)) null
        else entity.toDomain()
    }

    fun observeVersionHistory(projectId: String): Flow<List<ProjectVersion>> =
        projectVersionDao.observeVersionsForProject(projectId).map { list ->
            list.map { it.toDomainVersion() }
        }

    suspend fun getProject(id: String): Project? = withContext(Dispatchers.IO) {
        val entity = projectDao.getProjectById(id)?.takeIf { it.deletedAt == null } ?: return@withContext null
        if (!isEntityVisibleForUser(entity, syncManager.activeUser.value)) return@withContext null
        entity.toDomain()
    }

    suspend fun countGuestPlans(): Int = withContext(Dispatchers.IO) {
        projectDao.countGuestProjects()
    }

    suspend fun getGuestPlans(): List<Project> = withContext(Dispatchers.IO) {
        projectDao.getGuestProjectsOnce().mapNotNull { it.toDomain() }
    }

    suspend fun getUnsyncedCountForActiveUser(): Int = syncManager.getPendingSyncCountForActiveUser()

    fun consumeConflictNotice() {
        syncManager.consumeConflictNotice()
    }

    /**
     * Converts all device-only guest plans into plans owned by `user` and queues them for Firebase sync.
     * Preserves plan IDs (no duplicates) and all existing drawing data and version snapshots.
     */
    suspend fun migrateGuestPlansToAccount(user: AuthUserInfo): Int = withContext(Dispatchers.IO) {
        val guestEntities = projectDao.getGuestProjectsOnce()
        var migratedCount = 0
        for (entity in guestEntities) {
            val domain = entity.toDomain() ?: continue
            val owned = domain.copy(
                updatedAt = maxOf(domain.updatedAt, System.currentTimeMillis()),
                ownerId = user.uid,
                ownerEmail = user.emailLower,
                ownerName = user.displayName,
                members = emptyMap(),
                memberUids = listOf(user.uid),
                memberEmails = listOfNotNull(user.emailLower.takeIf { it.isNotBlank() }),
                pendingRoles = emptyMap(),
                memberProfiles = mapOf(
                    user.uid to ProjectMemberProfile(
                        uid = user.uid,
                        email = user.emailLower,
                        displayName = user.displayName,
                        photoUrl = user.photoUrl,
                        role = CollaboratorRole.OWNER.firestoreValue
                    )
                ),
                isLocalOnly = false
            )
            projectDao.upsertProject(
                owned.toEntity(
                    storageScope = ProjectStorageScope.ACCOUNT,
                    accountUid = user.uid,
                    lastSyncedRemoteUpdatedAt = 0L
                )
            )
            syncManager.enqueueUpsert(owned.id, accountUid = user.uid)
            migratedCount++
        }
        migratedCount
    }

    /**
     * Promotes a single device-only guest plan to the signed-in user's account (e.g. when sharing it).
     */
    suspend fun migrateSingleGuestPlanToAccount(projectId: String, user: AuthUserInfo): Project? =
        withContext(Dispatchers.IO) {
            val entity = projectDao.getProjectById(projectId) ?: return@withContext null
            val domain = entity.toDomain() ?: return@withContext null
            if (entity.storageScope == ProjectStorageScope.ACCOUNT && entity.accountUid == user.uid) {
                return@withContext domain
            }
            val owned = domain.copy(
                updatedAt = System.currentTimeMillis(),
                ownerId = user.uid,
                ownerEmail = user.emailLower,
                ownerName = user.displayName,
                members = emptyMap(),
                memberUids = listOf(user.uid),
                memberEmails = listOfNotNull(user.emailLower.takeIf { it.isNotBlank() }),
                pendingRoles = emptyMap(),
                memberProfiles = mapOf(
                    user.uid to ProjectMemberProfile(
                        uid = user.uid,
                        email = user.emailLower,
                        displayName = user.displayName,
                        photoUrl = user.photoUrl,
                        role = CollaboratorRole.OWNER.firestoreValue
                    )
                ),
                isLocalOnly = false
            )
            projectDao.upsertProject(
                owned.toEntity(
                    storageScope = ProjectStorageScope.ACCOUNT,
                    accountUid = user.uid,
                    lastSyncedRemoteUpdatedAt = 0L
                )
            )
            syncManager.enqueueUpsert(owned.id, accountUid = user.uid)
            owned
        }

    suspend fun createProject(
        name: String,
        initialSettings: ProjectSettings = ProjectSettings()
    ): Project = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val user = syncManager.activeUser.value
        val isGuest = user == null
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
            memberProfiles = profiles,
            isLocalOnly = isGuest
        )
        val scope = if (isGuest) ProjectStorageScope.GUEST else ProjectStorageScope.ACCOUNT
        projectDao.upsertProject(
            project.toEntity(
                storageScope = scope,
                accountUid = ownerId,
                lastSyncedRemoteUpdatedAt = 0L
            )
        )
        recordVersionSnapshotIfChanged(project, force = true)
        if (!isGuest) {
            syncManager.enqueueUpsert(project.id, accountUid = ownerId)
        }
        project
    }

    suspend fun saveProject(project: Project, recordVersion: Boolean = true): Project = withContext(Dispatchers.IO) {
        val existingEntity = projectDao.getProjectById(project.id)
        val previous = existingEntity?.toDomain()
        val user = syncManager.activeUser.value

        val resolvedScope: String
        val resolvedAccountUid: String
        val resolvedRemoteTs: Long
        when {
            existingEntity != null && existingEntity.storageScope == ProjectStorageScope.GUEST -> {
                resolvedScope = ProjectStorageScope.GUEST
                resolvedAccountUid = ""
                resolvedRemoteTs = 0L
            }
            existingEntity != null && existingEntity.storageScope == ProjectStorageScope.ACCOUNT -> {
                resolvedScope = ProjectStorageScope.ACCOUNT
                resolvedAccountUid = existingEntity.accountUid.ifBlank { user?.uid.orEmpty() }
                resolvedRemoteTs = existingEntity.lastSyncedRemoteUpdatedAt
            }
            user != null -> {
                resolvedScope = ProjectStorageScope.ACCOUNT
                resolvedAccountUid = user.uid
                resolvedRemoteTs = existingEntity?.lastSyncedRemoteUpdatedAt ?: 0L
            }
            else -> {
                resolvedScope = ProjectStorageScope.GUEST
                resolvedAccountUid = ""
                resolvedRemoteTs = 0L
            }
        }

        val stamped = ObjectConflictMerger.stampModifiedObjects(
            previous = previous,
            next = project.copy(isLocalOnly = resolvedScope == ProjectStorageScope.GUEST),
            nowMs = System.currentTimeMillis()
        )
        projectDao.upsertProject(
            stamped.toEntity(
                storageScope = resolvedScope,
                accountUid = resolvedAccountUid,
                lastSyncedRemoteUpdatedAt = resolvedRemoteTs
            )
        )
        if (recordVersion) {
            recordVersionSnapshotIfChanged(stamped, force = false)
        }
        if (resolvedScope == ProjectStorageScope.ACCOUNT && resolvedAccountUid.isNotBlank()) {
            syncManager.enqueueUpsert(stamped.id, accountUid = resolvedAccountUid)
        }
        stamped
    }

    suspend fun restoreVersion(projectId: String, versionId: Long): Project? = withContext(Dispatchers.IO) {
        val versionEntity = projectVersionDao.getVersionById(versionId) ?: return@withContext null
        if (versionEntity.projectId != projectId) return@withContext null
        val restoredPlan = runCatching { projectAdapter.fromJson(versionEntity.payloadJson) }.getOrNull()
            ?: return@withContext null
        val currentEntity = projectDao.getProjectById(projectId)
        val current = currentEntity?.toDomain()
        if (current != null) {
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
                memberProfiles = current.memberProfiles,
                isLocalOnly = current.isLocalOnly
            )
        } else {
            restoredPlan.copy(id = projectId, updatedAt = now)
        }
        val saved = saveProject(mergedMeta, recordVersion = false)
        recordVersionSnapshotIfChanged(
            saved,
            force = true,
            customSummary = "Restored snapshot (${buildVersionSummary(saved)})"
        )
        saved
    }

    suspend fun renameProject(projectId: String, newName: String) = withContext(Dispatchers.IO) {
        val existingEntity = projectDao.getProjectById(projectId) ?: return@withContext
        val existing = existingEntity.toDomain() ?: return@withContext
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return@withContext
        val updated = existing.copy(
            name = trimmed,
            updatedAt = System.currentTimeMillis()
        )
        projectDao.upsertProject(
            updated.toEntity(
                storageScope = existingEntity.storageScope,
                accountUid = existingEntity.accountUid,
                lastSyncedRemoteUpdatedAt = existingEntity.lastSyncedRemoteUpdatedAt
            )
        )
        if (existingEntity.storageScope == ProjectStorageScope.ACCOUNT && existingEntity.accountUid.isNotBlank()) {
            syncManager.enqueueUpsert(updated.id, accountUid = existingEntity.accountUid)
        }
    }

    suspend fun duplicateProject(projectId: String): Project? = withContext(Dispatchers.IO) {
        val existingEntity = projectDao.getProjectById(projectId) ?: return@withContext null
        val existing = existingEntity.toDomain() ?: return@withContext null
        val now = System.currentTimeMillis()
        val user = syncManager.activeUser.value
        val isGuest = user == null || existingEntity.storageScope == ProjectStorageScope.GUEST
        val ownerId = if (isGuest) "" else user.uid
        val ownerEmail = if (isGuest) "" else user.emailLower
        val ownerName = if (isGuest) "" else user.displayName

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
            memberProfiles = if (!isGuest) {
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
            deletedObjectIds = emptyMap(),
            isLocalOnly = isGuest
        )
        val scope = if (isGuest) ProjectStorageScope.GUEST else ProjectStorageScope.ACCOUNT
        projectDao.upsertProject(
            copy.toEntity(
                storageScope = scope,
                accountUid = ownerId,
                lastSyncedRemoteUpdatedAt = 0L
            )
        )
        recordVersionSnapshotIfChanged(copy, force = true)
        if (!isGuest) {
            syncManager.enqueueUpsert(copy.id, accountUid = ownerId)
        }
        copy
    }

    /**
     * Moves a project into local 30-day Trash. For signed-in account plans, deletes from Firebase
     * so the deletion propagates to all signed-in devices.
     */
    suspend fun moveProjectToTrash(projectId: String) = withContext(Dispatchers.IO) {
        val entity = projectDao.getProjectById(projectId)
        projectDao.markTrashed(projectId, System.currentTimeMillis())
        if (entity != null && entity.storageScope == ProjectStorageScope.ACCOUNT && entity.accountUid.isNotBlank()) {
            val domain = entity.toDomain()
            if (domain == null || domain.isOwnedBy(entity.accountUid)) {
                syncManager.enqueueDelete(projectId, accountUid = entity.accountUid)
            }
        }
    }

    /**
     * Restores a trashed project back to active projects and re-syncs it to cloud if it is an account plan.
     */
    suspend fun restoreProjectFromTrash(projectId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = projectDao.getProjectById(projectId)
        projectDao.restoreFromTrash(projectId, now)
        if (entity != null && entity.storageScope == ProjectStorageScope.ACCOUNT && entity.accountUid.isNotBlank()) {
            syncManager.enqueueUpsert(projectId, accountUid = entity.accountUid)
        }
    }

    /**
     * Permanently removes a project and all its autosaved version snapshots.
     */
    suspend fun permanentlyDeleteProject(projectId: String) = withContext(Dispatchers.IO) {
        val entity = projectDao.getProjectById(projectId)
        projectVersionDao.deleteVersionsForProject(projectId)
        projectDao.deleteProjectById(projectId)
        if (entity != null && entity.storageScope == ProjectStorageScope.ACCOUNT && entity.accountUid.isNotBlank()) {
            val domain = entity.toDomain()
            if (domain == null || domain.isOwnedBy(entity.accountUid)) {
                syncManager.enqueueDelete(projectId, accountUid = entity.accountUid)
            }
        }
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val user = syncManager.activeUser.value
        val trashed = projectDao.getTrashedProjectsOnce().filter { isEntityVisibleForUser(it, user) }
        for (entity in trashed) {
            projectVersionDao.deleteVersionsForProject(entity.id)
            projectDao.deleteProjectById(entity.id)
            if (entity.storageScope == ProjectStorageScope.ACCOUNT && entity.accountUid.isNotBlank()) {
                val domain = entity.toDomain()
                if (domain == null || domain.isOwnedBy(entity.accountUid)) {
                    syncManager.enqueueDelete(entity.id, accountUid = entity.accountUid)
                }
            }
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

    private fun isEntityVisibleForUser(entity: ProjectEntity, user: AuthUserInfo?): Boolean {
        return when (entity.storageScope) {
            ProjectStorageScope.GUEST -> true
            ProjectStorageScope.ACCOUNT -> user != null && entity.accountUid == user.uid
            ProjectStorageScope.LEGACY -> {
                if (user == null) {
                    true
                } else {
                    val domain = entity.toDomain() ?: return false
                    domain.ownerId.isBlank() ||
                        domain.ownerId == user.uid ||
                        user.uid in domain.memberUids ||
                        (user.emailLower.isNotBlank() && user.emailLower in domain.memberEmails)
                }
            }
            else -> false
        }
    }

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
     * Adds or updates a collaborator by Google account email (Owner only, requires sign-in).
     */
    suspend fun addCollaborator(
        projectId: String,
        email: String,
        role: CollaboratorRole
    ): Result<Project> = withContext(Dispatchers.IO) {
        val user = syncManager.activeUser.value
            ?: return@withContext Result.failure(IllegalStateException("Sign in with Google to share plans"))
        val existingEntity = projectDao.getProjectById(projectId)
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        val existing = existingEntity.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        if (existingEntity.storageScope == ProjectStorageScope.GUEST) {
            return@withContext Result.failure(IllegalStateException("Add this guest plan to your Google account first to share it"))
        }
        if (!existing.isOwnedBy(user.uid)) {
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
            memberProfiles = nextProfiles,
            isLocalOnly = false
        )
        projectDao.upsertProject(
            updated.toEntity(
                storageScope = ProjectStorageScope.ACCOUNT,
                accountUid = user.uid,
                lastSyncedRemoteUpdatedAt = existingEntity.lastSyncedRemoteUpdatedAt
            )
        )
        syncManager.enqueueSharingUpdate(updated.id, accountUid = user.uid)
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
        val user = syncManager.activeUser.value
            ?: return@withContext Result.failure(IllegalStateException("Sign in with Google to manage sharing"))
        val existingEntity = projectDao.getProjectById(projectId)
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        val existing = existingEntity.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Project not found"))
        if (!existing.isOwnedBy(user.uid)) {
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
            memberProfiles = nextProfiles,
            isLocalOnly = false
        )
        projectDao.upsertProject(
            updated.toEntity(
                storageScope = ProjectStorageScope.ACCOUNT,
                accountUid = user.uid,
                lastSyncedRemoteUpdatedAt = existingEntity.lastSyncedRemoteUpdatedAt
            )
        )
        syncManager.enqueueSharingUpdate(updated.id, accountUid = user.uid)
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

    private fun Project.toEntity(
        storageScope: String,
        accountUid: String,
        lastSyncedRemoteUpdatedAt: Long
    ): ProjectEntity {
        return ProjectEntity(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt,
            payloadJson = projectAdapter.toJson(this),
            storageScope = storageScope,
            accountUid = accountUid,
            lastSyncedRemoteUpdatedAt = lastSyncedRemoteUpdatedAt
        )
    }

    private fun ProjectEntity.toDomain(): Project? {
        return runCatching {
            projectAdapter.fromJson(payloadJson)?.copy(
                id = id,
                name = name,
                createdAt = createdAt,
                updatedAt = updatedAt,
                isLocalOnly = storageScope == ProjectStorageScope.GUEST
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
