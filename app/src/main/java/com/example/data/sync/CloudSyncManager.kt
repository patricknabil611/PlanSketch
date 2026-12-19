package com.example.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.example.data.firebase.FirestoreErrorHandler
import com.example.data.firebase.FirestoreProjectMapper
import com.example.data.firebase.OperationType
import com.example.data.local.ProjectDao
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectStorageScope
import com.example.data.local.ProjectVersionDao
import com.example.data.local.SyncAction
import com.example.data.local.SyncQueueDao
import com.example.data.local.SyncQueueEntity
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.SyncIndicatorState
import com.example.ui.home.PlanThumbnailCache
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class QueueItemResult {
    SUCCESS_REMOVE,
    SUCCESS_KEEP_NEWER,
    RETRY_LATER,
    PERMANENT_FAILURE
}

/**
 * Offline-first Cloud Firestore synchronization engine with:
 * - Guest vs Google Account isolation (guest plans never sync to Firebase).
 * - Four explicit user-facing statuses: Saved on device, Syncing, Synced, Sync failed.
 * - Automatic offline queue flush when connectivity returns.
 * - Two-device conflict copy preservation (marks local diverging edit as "(Conflict copy)" instead of overwriting).
 * - Cross-device deletion propagation and clean account isolation on sign-out.
 */
class CloudSyncManager(
    context: Context,
    private val firestore: FirebaseFirestore,
    private val projectDao: ProjectDao,
    private val syncQueueDao: SyncQueueDao,
    private val moshi: Moshi,
    private val projectVersionDao: ProjectVersionDao? = null
) {
    private val appContext = context.applicationContext
    private val projectAdapter = moshi.adapter(Project::class.java)
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isFlushing = MutableStateFlow(false)
    private val _pendingCount = MutableStateFlow(0)
    val pendingSyncCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private val _syncFailed = MutableStateFlow(false)

    private val _syncStatus = MutableStateFlow(SyncIndicatorState.SAVED_ON_DEVICE)
    val syncStatus: StateFlow<SyncIndicatorState> = _syncStatus.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _activeUser = MutableStateFlow<AuthUserInfo?>(null)
    val activeUser: StateFlow<AuthUserInfo?> = _activeUser.asStateFlow()

    private val _conflictNotice = MutableStateFlow<String?>(null)
    val conflictNotice: StateFlow<String?> = _conflictNotice.asStateFlow()

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var userSessionJob: Job? = null
    private val flushMutex = Mutex()
    private val mergeMutex = Mutex()

    private val ownedRemoteIds = MutableStateFlow<Set<String>>(emptySet())
    private val sharedRemoteIds = MutableStateFlow<Set<String>>(emptySet())
    private var hasReceivedOwnedSnapshot = false
    private var hasReceivedSharedSnapshot = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            reportConnectivityChanged(true)
        }

        override fun onLost(network: Network) {
            reportConnectivityChanged(checkCurrentlyOnline())
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            reportConnectivityChanged(online)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun startPendingCountObserver() {
        managerScope.launch {
            _activeUser
                .flatMapLatest { user ->
                    if (user == null) {
                        flowOf(0)
                    } else {
                        syncQueueDao.observePendingCountForAccount(user.uid)
                    }
                }
                .catch { /* Ignore Room shutdown errors during teardown */ }
                .collect { count ->
                    _pendingCount.value = count
                    if (count > 0 && _isOnline.value && _activeUser.value != null) {
                        triggerFlush()
                    }
                }
        }
    }

    init {
        registerConnectivityMonitor()
        startPendingCountObserver()

        managerScope.launch {
            combine(
                _activeUser,
                _isOnline,
                _isFlushing,
                _pendingCount,
                _syncFailed
            ) { user, online, flushing, pending, failed ->
                when {
                    user == null -> SyncIndicatorState.SAVED_ON_DEVICE
                    !online -> SyncIndicatorState.SAVED_ON_DEVICE
                    failed -> SyncIndicatorState.SYNC_FAILED
                    flushing -> SyncIndicatorState.SYNCING
                    pending > 0 -> SyncIndicatorState.SYNCING
                    else -> SyncIndicatorState.SYNCED
                }
            }.collect { state ->
                _syncStatus.value = state
            }
        }
    }

    fun reportConnectivityChanged(online: Boolean) {
        val wasOffline = !_isOnline.value
        _isOnline.value = online
        if (online) {
            if (wasOffline) {
                _syncFailed.value = false
                _lastSyncError.value = null
            }
            triggerFlush()
        }
    }

    fun consumeConflictNotice() {
        _conflictNotice.value = null
    }

    fun startForUser(user: AuthUserInfo) {
        if (_activeUser.value?.uid == user.uid && userSessionJob?.isActive == true) {
            return
        }
        val previousUid = _activeUser.value?.uid
        stopSessionInternal()
        _activeUser.value = user
        _syncFailed.value = false
        _lastSyncError.value = null
        hasReceivedOwnedSnapshot = false
        hasReceivedSharedSnapshot = false
        ownedRemoteIds.value = emptySet()
        sharedRemoteIds.value = emptySet()

        userSessionJob = managerScope.launch {
            // 0. If switching directly from another signed-in account, wipe the previous account's local cache first
            if (!previousUid.isNullOrBlank() && previousUid != user.uid) {
                clearAccountLocalCache(previousUid)
            }

            // 1. Classify any pre-migration LEGACY rows safely without ever losing or stealing guest plans
            normalizeLegacyLocalProjects(user)

            // 2. Push any pending offline edits for this account immediately if online
            launch { flushPendingQueue() }

            // 3. Real-time snapshot listener for projects owned by this user
            launch {
                firestore.collection(COLLECTION_PROJECTS)
                    .whereEqualTo("ownerId", user.uid)
                    .snapshots()
                    .catch { e ->
                        FirestoreErrorHandler.logFirestoreError(
                            e,
                            OperationType.LIST,
                            COLLECTION_PROJECTS
                        )
                        _syncFailed.value = true
                        _lastSyncError.value = e.message ?: "Unable to sync your plans"
                    }
                    .collect { snapshot ->
                        val remoteProjects = snapshot.documents.mapNotNull { doc ->
                            FirestoreProjectMapper.fromSnapshot(doc)
                        }
                        handleRemoteSnapshot(
                            isOwnedStream = true,
                            remoteProjects = remoteProjects,
                            isFromCache = snapshot.metadata.isFromCache,
                            user = user
                        )
                    }
            }

            // 4. Real-time snapshot listener for projects shared with this user's Google email
            if (user.emailLower.isNotBlank()) {
                launch {
                    firestore.collection(COLLECTION_PROJECTS)
                        .whereArrayContains("memberEmails", user.emailLower)
                        .snapshots()
                        .catch { e ->
                            FirestoreErrorHandler.logFirestoreError(
                                e,
                                OperationType.LIST,
                                COLLECTION_PROJECTS
                            )
                            _syncFailed.value = true
                            _lastSyncError.value = e.message ?: "Unable to sync shared plans"
                        }
                        .collect { snapshot ->
                            val remoteProjects = snapshot.documents.mapNotNull { doc ->
                                FirestoreProjectMapper.fromSnapshot(doc)
                            }
                            handleRemoteSnapshot(
                                isOwnedStream = false,
                                remoteProjects = remoteProjects,
                                isFromCache = snapshot.metadata.isFromCache,
                                user = user
                            )
                        }
                }
            } else {
                hasReceivedSharedSnapshot = true
            }
        }
    }

    /**
     * Reconciles a Firestore query snapshot into Room. Only authoritative server snapshots
     * (never offline/cached snapshots) may trigger pruning of deleted remote projects.
     */
    internal suspend fun handleRemoteSnapshot(
        isOwnedStream: Boolean,
        remoteProjects: List<Project>,
        isFromCache: Boolean,
        user: AuthUserInfo
    ) {
        reconcileRemoteProjects(remoteProjects, user)
        if (!isFromCache && _isOnline.value) {
            if (isOwnedStream) {
                ownedRemoteIds.value = remoteProjects.mapTo(HashSet()) { it.id }
                hasReceivedOwnedSnapshot = true
            } else {
                sharedRemoteIds.value = remoteProjects.mapTo(HashSet()) { it.id }
                hasReceivedSharedSnapshot = true
            }
            if (hasReceivedOwnedSnapshot && hasReceivedSharedSnapshot) {
                pruneDeletedRemoteProjects(user)
            }
        }
    }

    internal suspend fun handleRemoteSnapshotForTest(
        isOwnedStream: Boolean,
        remoteProjects: List<Project>,
        isFromCache: Boolean,
        user: AuthUserInfo
    ) = handleRemoteSnapshot(isOwnedStream, remoteProjects, isFromCache, user)

    internal fun recordPermanentSyncFailureForTest(message: String) {
        _syncFailed.value = true
        _lastSyncError.value = message
    }

    /**
     * Returns the number of account plans with unsynced local changes for the active user.
     */
    suspend fun getPendingSyncCountForActiveUser(): Int = withContext(Dispatchers.IO) {
        val uid = _activeUser.value?.uid ?: return@withContext 0
        syncQueueDao.getPendingCountForAccount(uid)
    }

    /**
     * Stops active Firestore snapshot listeners cleanly before sign-out.
     * When `clearAccountData` is true, removes cached account plans for the signed-out user
     * from this device (they return from Firebase on next sign-in) while keeping all guest plans intact.
     */
    suspend fun stopForSignOut(clearAccountData: Boolean = true) {
        withContext(Dispatchers.IO) {
            val previousUid = _activeUser.value?.uid
            stopSessionInternal()
            if (clearAccountData && !previousUid.isNullOrBlank()) {
                clearAccountLocalCache(previousUid)
            }
            _activeUser.value = null
            _syncFailed.value = false
            _lastSyncError.value = null
            ownedRemoteIds.value = emptySet()
            sharedRemoteIds.value = emptySet()
            hasReceivedOwnedSnapshot = false
            hasReceivedSharedSnapshot = false
        }
    }

    suspend fun clearAccountLocalCache(accountUid: String) = withContext(Dispatchers.IO) {
        if (accountUid.isBlank()) return@withContext
        val accountIds = projectDao.getAccountProjectIds(accountUid)
        for (id in accountIds) {
            projectVersionDao?.deleteVersionsForProject(id)
            PlanThumbnailCache.invalidateProject(appContext, id)
        }
        projectDao.deleteAccountProjects(accountUid)
        syncQueueDao.clearForAccount(accountUid)
    }

    suspend fun enqueueUpsert(projectId: String, accountUid: String = _activeUser.value?.uid.orEmpty()) {
        if (accountUid.isBlank()) return // Guest plans never enqueue to cloud sync
        withContext(Dispatchers.IO) {
            val existing = syncQueueDao.getForProject(projectId)
            val nextAction = if (existing?.action == SyncAction.SHARING) {
                SyncAction.SHARING
            } else {
                SyncAction.UPSERT
            }
            syncQueueDao.enqueue(
                SyncQueueEntity(
                    projectId = projectId,
                    action = nextAction,
                    accountUid = accountUid
                )
            )
            triggerFlush()
        }
    }

    suspend fun enqueueSharingUpdate(projectId: String, accountUid: String = _activeUser.value?.uid.orEmpty()) {
        if (accountUid.isBlank()) return
        withContext(Dispatchers.IO) {
            syncQueueDao.enqueue(
                SyncQueueEntity(
                    projectId = projectId,
                    action = SyncAction.SHARING,
                    accountUid = accountUid
                )
            )
            triggerFlush()
        }
    }

    suspend fun enqueueDelete(projectId: String, accountUid: String = _activeUser.value?.uid.orEmpty()) {
        if (accountUid.isBlank()) return
        withContext(Dispatchers.IO) {
            syncQueueDao.enqueue(
                SyncQueueEntity(
                    projectId = projectId,
                    action = SyncAction.DELETE,
                    accountUid = accountUid
                )
            )
            triggerFlush()
        }
    }

    fun triggerFlush() {
        if (_activeUser.value == null) return
        if (!_isOnline.value) return
        _syncFailed.value = false
        _lastSyncError.value = null
        managerScope.launch { flushPendingQueue() }
    }

    fun markSyncFailedForTesting(message: String) {
        _syncFailed.value = true
        _lastSyncError.value = message
    }

    /**
     * Classifies pre-migration LEGACY local rows so existing plans are never lost or leaked:
     * - Blank ownerId -> GUEST (kept on device, prompts user to add to account)
     * - Owned by or shared with current user -> ACCOUNT for user.uid
     * - Owned by another account -> ACCOUNT for that ownerId (isolated from current user)
     */
    suspend fun normalizeLegacyLocalProjects(user: AuthUserInfo) = withContext(Dispatchers.IO) {
        val allRows = projectDao.getAllIncludingTrashedOnce()
        for (entity in allRows) {
            if (entity.storageScope != ProjectStorageScope.LEGACY) continue
            val domain = entity.toDomain() ?: continue
            when {
                domain.ownerId.isBlank() -> {
                    projectDao.upsertProject(
                        entity.copy(
                            storageScope = ProjectStorageScope.GUEST,
                            accountUid = ""
                        )
                    )
                }
                domain.ownerId == user.uid ||
                    user.uid in domain.memberUids ||
                    (user.emailLower.isNotBlank() && user.emailLower in domain.memberEmails) -> {
                    projectDao.upsertProject(
                        entity.copy(
                            storageScope = ProjectStorageScope.ACCOUNT,
                            accountUid = user.uid
                        )
                    )
                }
                else -> {
                    projectDao.upsertProject(
                        entity.copy(
                            storageScope = ProjectStorageScope.ACCOUNT,
                            accountUid = domain.ownerId
                        )
                    )
                }
            }
        }
    }

    /**
     * Reconciles a batch of incoming remote projects from Firestore (also callable in tests).
     */
    suspend fun reconcileRemoteProjects(
        remoteProjects: List<Project>,
        user: AuthUserInfo
    ) {
        mergeMutex.withLock {
            for (remote in remoteProjects) {
                reconcileSingleRemoteLocked(remote, user)
            }
        }
    }

    /**
     * Applies remote snapshot deletions for the active account without touching guest plans.
     */
    suspend fun applyRemoteVisibleSet(
        ownedIds: Set<String>,
        sharedIds: Set<String>,
        user: AuthUserInfo
    ) {
        ownedRemoteIds.value = ownedIds
        sharedRemoteIds.value = sharedIds
        hasReceivedOwnedSnapshot = true
        hasReceivedSharedSnapshot = true
        pruneDeletedRemoteProjects(user)
    }

    private suspend fun reconcileSingleRemoteLocked(
        remote: Project,
        user: AuthUserInfo
    ) {
        val pendingItem = syncQueueDao.getForProject(remote.id)
        if (pendingItem?.action == SyncAction.DELETE) return

        val localEntity = projectDao.getProjectById(remote.id)
        if (localEntity?.deletedAt != null) return
        val local = localEntity?.toDomain()

        if (local == null) {
            projectDao.upsertProject(
                remote.toAccountEntity(
                    accountUid = user.uid,
                    lastSyncedRemoteUpdatedAt = remote.updatedAt
                )
            )
        } else if (pendingItem?.action == SyncAction.UPSERT &&
            hasTwoDeviceConflict(localEntity, local, remote)
        ) {
            // Both devices edited this plan concurrently — keep BOTH by creating a conflict copy!
            resolveTwoDeviceConflictLocked(
                local = local,
                remote = remote,
                user = user
            )
        } else {
            val resolved = if (pendingItem?.action == SyncAction.SHARING) {
                ObjectConflictMerger.mergeProjects(
                    local = local,
                    remote = remote,
                    preferLocalSharing = true
                )
            } else if (pendingItem == null) {
                remote
            } else {
                ObjectConflictMerger.mergeProjects(
                    local = local,
                    remote = remote,
                    preferLocalSharing = false
                )
            }
            projectDao.upsertProject(
                resolved.toAccountEntity(
                    accountUid = user.uid,
                    lastSyncedRemoteUpdatedAt = remote.updatedAt
                )
            )
        }

        // If user was invited by email and hasn't claimed their UID yet, bind it automatically
        if (remote.ownerId != user.uid &&
            user.uid !in remote.members &&
            user.emailLower.isNotBlank() &&
            user.emailLower in remote.pendingRoles
        ) {
            claimInviteAsync(remote, user)
        }
    }

    /**
     * Detects a concurrent two-device modification on the same plan:
     * local device has unpushed edits AND the remote document moved ahead with different drawing content.
     */
    internal fun hasTwoDeviceConflict(
        localEntity: ProjectEntity,
        local: Project,
        remote: Project
    ): Boolean {
        val remoteAdvanced = if (localEntity.lastSyncedRemoteUpdatedAt > 0L) {
            remote.updatedAt > localEntity.lastSyncedRemoteUpdatedAt
        } else {
            remote.updatedAt != local.updatedAt
        }
        if (!remoteAdvanced) return false
        return hasPlanContentDiverged(local, remote)
    }

    private fun hasPlanContentDiverged(a: Project, b: Project): Boolean {
        if (a.name.trim() != b.name.trim()) return true
        if (a.settings != b.settings) return true
        if (a.walls.map { it.copy(updatedAtMs = 0L) } != b.walls.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.openings.map { it.copy(updatedAtMs = 0L) } != b.openings.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.furniture.map { it.copy(updatedAtMs = 0L) } != b.furniture.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.rooms.map { it.copy(updatedAtMs = 0L) } != b.rooms.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.labels.map { it.copy(updatedAtMs = 0L) } != b.labels.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.freehandNotes.map { it.copy(updatedAtMs = 0L) } != b.freehandNotes.map { it.copy(updatedAtMs = 0L) }) return true
        if (a.dimensions.map { it.copy(updatedAtMs = 0L) } != b.dimensions.map { it.copy(updatedAtMs = 0L) }) return true
        return false
    }

    /**
     * Preserves BOTH versions when the same plan was modified on two devices:
     * 1. Stores the remote version cleanly under the original plan ID and clears the conflicting upsert.
     * 2. Saves this device's edited version as a new plan named "<Name> (Conflict copy)" and queues it for sync.
     */
    private suspend fun resolveTwoDeviceConflictLocked(
        local: Project,
        remote: Project,
        user: AuthUserInfo
    ): Project {
        // 1. Keep the remote version on the original ID
        projectDao.upsertProject(
            remote.toAccountEntity(
                accountUid = user.uid,
                lastSyncedRemoteUpdatedAt = remote.updatedAt
            )
        )
        syncQueueDao.remove(remote.id)

        // 2. Preserve local changes in a conflict copy so nothing is overwritten
        val now = System.currentTimeMillis()
        val conflictName = buildConflictCopyName(local.name)
        val conflictCopy = ensureOwnerMetadata(
            project = local.copy(
                id = UUID.randomUUID().toString(),
                name = conflictName,
                createdAt = now,
                updatedAt = now,
                members = emptyMap(),
                memberUids = listOf(user.uid),
                memberEmails = listOfNotNull(user.emailLower.takeIf { it.isNotBlank() }),
                pendingRoles = emptyMap(),
                memberProfiles = emptyMap(),
                deletedObjectIds = emptyMap(),
                isLocalOnly = false
            ),
            user = user
        )
        projectDao.upsertProject(
            conflictCopy.toAccountEntity(
                accountUid = user.uid,
                lastSyncedRemoteUpdatedAt = 0L
            )
        )
        syncQueueDao.enqueue(
            SyncQueueEntity(
                projectId = conflictCopy.id,
                action = SyncAction.UPSERT,
                accountUid = user.uid
            )
        )
        _conflictNotice.value = "Saved \"$conflictName\" so changes from both devices were kept."
        return conflictCopy
    }

    private fun claimInviteAsync(remote: Project, user: AuthUserInfo) {
        val assignedRole = remote.pendingRoles[user.emailLower] ?: return
        managerScope.launch {
            try {
                val claimMap = FirestoreProjectMapper.toClaimInviteMap(
                    existing = remote,
                    uid = user.uid,
                    emailLower = user.emailLower,
                    displayName = user.displayName,
                    photoUrl = user.photoUrl,
                    assignedRole = assignedRole
                )
                firestore.collection(COLLECTION_PROJECTS)
                    .document(remote.id)
                    .update(claimMap)
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FirestoreErrorHandler.logFirestoreError(
                    e,
                    OperationType.UPDATE,
                    "$COLLECTION_PROJECTS/${remote.id}"
                )
            }
        }
    }

    private suspend fun pruneDeletedRemoteProjects(user: AuthUserInfo) {
        mergeMutex.withLock {
            val visibleRemoteIds = ownedRemoteIds.value + sharedRemoteIds.value
            val localRows = projectDao.getAllProjectsOnce()
            for (entity in localRows) {
                // NEVER prune guest/local-only plans or another account's rows
                if (entity.storageScope != ProjectStorageScope.ACCOUNT || entity.accountUid != user.uid) {
                    continue
                }
                val pending = syncQueueDao.getForProject(entity.id)
                if (pending != null) continue
                val local = entity.toDomain() ?: continue
                if (local.id !in visibleRemoteIds) {
                    if (local.ownerId != user.uid || hasReceivedOwnedSnapshot) {
                        projectVersionDao?.deleteVersionsForProject(local.id)
                        PlanThumbnailCache.invalidateProject(appContext, local.id)
                        projectDao.deleteProjectById(local.id)
                    }
                }
            }
        }
    }

    suspend fun flushPendingQueue() {
        val user = _activeUser.value ?: return
        if (!_isOnline.value) return

        var needsFollowUpFlush = false
        flushMutex.withLock {
            _isFlushing.value = true
            try {
                val items = syncQueueDao.getForAccountOnce(user.uid)
                var hadFailure = false
                for (item in items) {
                    if (!_isOnline.value || _activeUser.value?.uid != user.uid) break
                    when (processQueueItem(item, user)) {
                        QueueItemResult.SUCCESS_REMOVE -> {
                            val currentQueue = syncQueueDao.getForProject(item.projectId)
                            if (currentQueue != null && currentQueue.enqueuedAt <= item.enqueuedAt) {
                                syncQueueDao.remove(item.projectId)
                            } else if (currentQueue != null) {
                                needsFollowUpFlush = true
                            }
                        }
                        QueueItemResult.SUCCESS_KEEP_NEWER -> {
                            needsFollowUpFlush = true
                        }
                        QueueItemResult.PERMANENT_FAILURE -> {
                            val currentQueue = syncQueueDao.getForProject(item.projectId)
                            if (currentQueue != null && currentQueue.enqueuedAt <= item.enqueuedAt) {
                                syncQueueDao.remove(item.projectId)
                            }
                            hadFailure = true
                        }
                        QueueItemResult.RETRY_LATER -> {
                            hadFailure = true
                        }
                    }
                }
                if (items.isNotEmpty() && !hadFailure && _activeUser.value?.uid == user.uid) {
                    _syncFailed.value = false
                    _lastSyncError.value = null
                }
            } finally {
                _isFlushing.value = false
            }
        }
        if (needsFollowUpFlush && _isOnline.value && _activeUser.value?.uid == user.uid) {
            triggerFlush()
        }
    }

    private suspend fun processQueueItem(item: SyncQueueEntity, user: AuthUserInfo): QueueItemResult {
        val docRef = firestore.collection(COLLECTION_PROJECTS).document(item.projectId)
        val path = "$COLLECTION_PROJECTS/${item.projectId}"

        return try {
            when (item.action) {
                SyncAction.DELETE -> {
                    docRef.delete().await()
                    QueueItemResult.SUCCESS_REMOVE
                }

                SyncAction.SHARING, SyncAction.UPSERT -> {
                    val localEntity = projectDao.getProjectById(item.projectId)
                        ?: return QueueItemResult.SUCCESS_REMOVE // Already deleted locally
                    if (localEntity.deletedAt != null) {
                        return QueueItemResult.SUCCESS_REMOVE // Moved to trash locally; never resurrect
                    }
                    if (localEntity.storageScope == ProjectStorageScope.GUEST) {
                        return QueueItemResult.SUCCESS_REMOVE // Guest plans never upload to cloud
                    }
                    val local = localEntity.toDomain()
                        ?: return QueueItemResult.SUCCESS_REMOVE

                    val remoteSnap = docRef.get().await()
                    if (!remoteSnap.exists()) {
                        if (!local.isOwnedBy(user.uid)) {
                            return QueueItemResult.SUCCESS_REMOVE
                        }
                        val prepared = ensureOwnerMetadata(local, user)
                        docRef.set(FirestoreProjectMapper.toCreateMap(prepared)).await()
                        val createdSnap = runCatching { docRef.get().await() }.getOrNull()
                        val serverUpdatedAt = createdSnap?.let { FirestoreProjectMapper.fromSnapshot(it)?.updatedAt }
                            ?: prepared.updatedAt
                        persistSyncedStateSafely(
                            item = item,
                            uploadedProject = prepared,
                            uploadedLocalUpdatedAt = local.updatedAt,
                            serverUpdatedAt = serverUpdatedAt,
                            user = user
                        )
                    } else {
                        val remote = FirestoreProjectMapper.fromSnapshot(remoteSnap)
                        if (remote != null && item.action == SyncAction.UPSERT) {
                            val conflictCreated = mergeMutex.withLock {
                                val latestEntity = projectDao.getProjectById(item.projectId)
                                val latestLocal = latestEntity?.toDomain()
                                if (latestEntity != null && latestLocal != null &&
                                    hasTwoDeviceConflict(latestEntity, latestLocal, remote)
                                ) {
                                    resolveTwoDeviceConflictLocked(latestLocal, remote, user)
                                    true
                                } else {
                                    false
                                }
                            }
                            if (conflictCreated) {
                                // Trigger a follow-up flush to upload the new conflict copy immediately
                                triggerFlush()
                                return QueueItemResult.SUCCESS_REMOVE
                            }
                        }

                        val merged = if (remote != null && item.action == SyncAction.SHARING) {
                            ObjectConflictMerger.mergeProjects(
                                local = local,
                                remote = remote,
                                preferLocalSharing = local.isOwnedBy(user.uid)
                            )
                        } else {
                            local
                        }

                        if (item.action == SyncAction.SHARING && merged.isOwnedBy(user.uid)) {
                            val combined = FirestoreProjectMapper.toPlanUpdateMap(merged) +
                                FirestoreProjectMapper.toSharingUpdateMap(merged)
                            docRef.update(combined).await()
                        } else if (merged.canEdit(user.uid, user.emailLower)) {
                            docRef.update(FirestoreProjectMapper.toPlanUpdateMap(merged)).await()
                        }
                        val updatedSnap = runCatching { docRef.get().await() }.getOrNull()
                        val serverUpdatedAt = updatedSnap?.let { FirestoreProjectMapper.fromSnapshot(it)?.updatedAt }
                            ?: maxOf(merged.updatedAt, remote?.updatedAt ?: 0L)
                        persistSyncedStateSafely(
                            item = item,
                            uploadedProject = merged,
                            uploadedLocalUpdatedAt = local.updatedAt,
                            serverUpdatedAt = serverUpdatedAt,
                            user = user
                        )
                    }
                }

                else -> QueueItemResult.SUCCESS_REMOVE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            FirestoreErrorHandler.logFirestoreError(e, OperationType.WRITE, path)
            _syncFailed.value = true
            _lastSyncError.value = e.message ?: "Sync failed"
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.INVALID_ARGUMENT -> QueueItemResult.PERMANENT_FAILURE
                else -> {
                    delay(1500)
                    QueueItemResult.RETRY_LATER
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sync queue push failed for ${item.projectId}", e)
            _syncFailed.value = true
            _lastSyncError.value = e.message ?: "Sync failed"
            QueueItemResult.RETRY_LATER
        }
    }

    /**
     * Guards against overwriting newer local edits or deletions made while a Firestore upload
     * was in flight over the network.
     */
    private suspend fun persistSyncedStateSafely(
        item: SyncQueueEntity,
        uploadedProject: Project,
        uploadedLocalUpdatedAt: Long,
        serverUpdatedAt: Long,
        user: AuthUserInfo
    ): QueueItemResult = mergeMutex.withLock {
        val latestEntity = projectDao.getProjectById(item.projectId)
        val latestQueue = syncQueueDao.getForProject(item.projectId)
        val hasNewerLocalEdit = latestEntity != null &&
            (latestEntity.deletedAt != null || latestEntity.updatedAt > uploadedLocalUpdatedAt)
        val hasNewerQueueItem = latestQueue != null && latestQueue.enqueuedAt > item.enqueuedAt

        if (latestEntity == null || latestEntity.deletedAt != null) {
            return@withLock if (hasNewerQueueItem) QueueItemResult.SUCCESS_KEEP_NEWER else QueueItemResult.SUCCESS_REMOVE
        }
        if (hasNewerLocalEdit || hasNewerQueueItem) {
            projectDao.updateLastSyncedRemoteUpdatedAt(item.projectId, serverUpdatedAt)
            return@withLock QueueItemResult.SUCCESS_KEEP_NEWER
        }
        projectDao.upsertProject(
            uploadedProject.toAccountEntity(
                accountUid = user.uid,
                lastSyncedRemoteUpdatedAt = serverUpdatedAt
            )
        )
        QueueItemResult.SUCCESS_REMOVE
    }

    private fun ensureOwnerMetadata(project: Project, user: AuthUserInfo): Project {
        val ownerEmail = user.emailLower
        val nextEmails = (project.memberEmails + listOfNotNull(ownerEmail.takeIf { it.isNotBlank() })).distinct()
        val nextUids = (project.memberUids + user.uid).distinct()
        val nextProfiles = project.memberProfiles.toMutableMap().apply {
            put(
                user.uid,
                ProjectMemberProfile(
                    uid = user.uid,
                    email = ownerEmail,
                    displayName = user.displayName,
                    photoUrl = user.photoUrl,
                    role = CollaboratorRole.OWNER.firestoreValue
                )
            )
        }
        return project.copy(
            ownerId = user.uid,
            ownerEmail = ownerEmail,
            ownerName = user.displayName,
            memberUids = nextUids,
            memberEmails = nextEmails,
            memberProfiles = nextProfiles,
            isLocalOnly = false
        )
    }

    private fun stopSessionInternal() {
        userSessionJob?.cancel()
        userSessionJob = null
    }

    private fun registerConnectivityMonitor() {
        val cm = connectivityManager ?: return
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
        }
    }

    private fun checkCurrentlyOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun Project.toAccountEntity(
        accountUid: String,
        lastSyncedRemoteUpdatedAt: Long
    ): ProjectEntity = ProjectEntity(
        id = id,
        name = name,
        createdAt = createdAt,
        updatedAt = updatedAt,
        payloadJson = projectAdapter.toJson(this.copy(isLocalOnly = false)),
        storageScope = ProjectStorageScope.ACCOUNT,
        accountUid = accountUid,
        lastSyncedRemoteUpdatedAt = lastSyncedRemoteUpdatedAt
    )

    private fun ProjectEntity.toDomain(): Project? = runCatching {
        projectAdapter.fromJson(payloadJson)?.copy(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt,
            isLocalOnly = storageScope == ProjectStorageScope.GUEST
        )
    }.getOrNull()

    fun close() {
        stopSessionInternal()
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        managerScope.cancel()
    }

    companion object {
        private const val TAG = "CloudSyncManager"
        private const val COLLECTION_PROJECTS = "projects"
        const val CONFLICT_COPY_SUFFIX = " (Conflict copy)"

        fun buildConflictCopyName(originalName: String): String {
            val trimmed = originalName.trim().ifBlank { "Untitled Apartment" }
            if (trimmed.endsWith(CONFLICT_COPY_SUFFIX, ignoreCase = true)) {
                return trimmed.take(120)
            }
            val maxBase = (120 - CONFLICT_COPY_SUFFIX.length).coerceAtLeast(1)
            return trimmed.take(maxBase).trimEnd() + CONFLICT_COPY_SUFFIX
        }
    }
}
