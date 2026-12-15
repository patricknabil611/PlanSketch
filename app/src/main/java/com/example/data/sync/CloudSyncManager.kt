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
import com.example.data.local.SyncAction
import com.example.data.local.SyncQueueDao
import com.example.data.local.SyncQueueEntity
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.ProjectMemberProfile
import com.example.model.SyncIndicatorState
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Offline-first Cloud Firestore synchronization engine.
 * - Every edit writes to local Room DB first and enqueues a SyncQueueEntity.
 * - Watches ConnectivityManager + pending queue to push changes when online.
 * - Listens to owned and shared Firestore projects in real time and resolves conflicts
 *   per object (wall, opening, furniture, room, label, note, dimension) via LWW.
 */
class CloudSyncManager(
    context: Context,
    private val firestore: FirebaseFirestore,
    private val projectDao: ProjectDao,
    private val syncQueueDao: SyncQueueDao,
    private val moshi: Moshi
) {
    private val appContext = context.applicationContext
    private val projectAdapter = moshi.adapter(Project::class.java)
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _isOnline = MutableStateFlow(checkCurrentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _isFlushing = MutableStateFlow(false)
    private val _pendingCount = MutableStateFlow(0)

    private val _syncStatus = MutableStateFlow(
        if (_isOnline.value) SyncIndicatorState.SYNCED else SyncIndicatorState.OFFLINE
    )
    val syncStatus: StateFlow<SyncIndicatorState> = _syncStatus.asStateFlow()

    private val _lastSyncError = MutableStateFlow<String?>(null)
    val lastSyncError: StateFlow<String?> = _lastSyncError.asStateFlow()

    private val _activeUser = MutableStateFlow<AuthUserInfo?>(null)
    val activeUser: StateFlow<AuthUserInfo?> = _activeUser.asStateFlow()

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
            _isOnline.value = true
            triggerFlush()
        }

        override fun onLost(network: Network) {
            _isOnline.value = checkCurrentlyOnline()
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val online = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            _isOnline.value = online
            if (online) triggerFlush()
        }
    }

    init {
        registerConnectivityMonitor()

        managerScope.launch {
            syncQueueDao.observePendingCount().collect { count ->
                _pendingCount.value = count
                if (count > 0 && _isOnline.value && _activeUser.value != null) {
                    triggerFlush()
                }
            }
        }

        managerScope.launch {
            combine(_isOnline, _isFlushing, _pendingCount) { online, flushing, pending ->
                when {
                    !online -> SyncIndicatorState.OFFLINE
                    flushing || pending > 0 -> SyncIndicatorState.SYNCING
                    else -> SyncIndicatorState.SYNCED
                }
            }.collect { state ->
                _syncStatus.value = state
            }
        }
    }

    fun startForUser(user: AuthUserInfo) {
        if (_activeUser.value?.uid == user.uid && userSessionJob?.isActive == true) {
            return
        }
        stopSessionInternal()
        _activeUser.value = user
        _lastSyncError.value = null
        hasReceivedOwnedSnapshot = false
        hasReceivedSharedSnapshot = false
        ownedRemoteIds.value = emptySet()
        sharedRemoteIds.value = emptySet()

        userSessionJob = managerScope.launch {
            // 1. Claim any legacy local projects created before sign-in so they sync to the user's cloud
            adoptUnownedLocalProjects(user)

            // 2. Push any pending offline edits immediately if online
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
                        _lastSyncError.value = e.message
                    }
                    .collect { snapshot ->
                        val remoteProjects = snapshot.documents.mapNotNull { doc ->
                            FirestoreProjectMapper.fromSnapshot(doc)
                        }
                        ownedRemoteIds.value = remoteProjects.mapTo(HashSet()) { it.id }
                        hasReceivedOwnedSnapshot = true
                        reconcileRemoteProjects(remoteProjects, user)
                        if (hasReceivedSharedSnapshot) {
                            pruneDeletedRemoteProjects(user)
                        }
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
                            _lastSyncError.value = e.message
                        }
                        .collect { snapshot ->
                            val remoteProjects = snapshot.documents.mapNotNull { doc ->
                                FirestoreProjectMapper.fromSnapshot(doc)
                            }
                            sharedRemoteIds.value = remoteProjects.mapTo(HashSet()) { it.id }
                            hasReceivedSharedSnapshot = true
                            reconcileRemoteProjects(remoteProjects, user)
                            if (hasReceivedOwnedSnapshot) {
                                pruneDeletedRemoteProjects(user)
                            }
                        }
                }
            } else {
                hasReceivedSharedSnapshot = true
            }
        }
    }

    /**
     * Stops active Firestore snapshot listeners cleanly before sign-out.
     */
    suspend fun stopForSignOut() {
        withContext(Dispatchers.IO) {
            stopSessionInternal()
            _activeUser.value = null
            _lastSyncError.value = null
        }
    }

    suspend fun enqueueUpsert(projectId: String) {
        withContext(Dispatchers.IO) {
            val existing = syncQueueDao.getForProject(projectId)
            // Preserve SHARING priority if an owner sharing change is already pending
            val nextAction = if (existing?.action == SyncAction.SHARING) {
                SyncAction.SHARING
            } else {
                SyncAction.UPSERT
            }
            syncQueueDao.enqueue(SyncQueueEntity(projectId = projectId, action = nextAction))
            triggerFlush()
        }
    }

    suspend fun enqueueSharingUpdate(projectId: String) {
        withContext(Dispatchers.IO) {
            syncQueueDao.enqueue(SyncQueueEntity(projectId = projectId, action = SyncAction.SHARING))
            triggerFlush()
        }
    }

    suspend fun enqueueDelete(projectId: String) {
        withContext(Dispatchers.IO) {
            syncQueueDao.enqueue(SyncQueueEntity(projectId = projectId, action = SyncAction.DELETE))
            triggerFlush()
        }
    }

    fun triggerFlush() {
        if (!_isOnline.value || _activeUser.value == null) return
        managerScope.launch { flushPendingQueue() }
    }

    private suspend fun adoptUnownedLocalProjects(user: AuthUserInfo) {
        val localAll = projectDao.getAllProjectsOnce().mapNotNull { it.toDomain() }
        for (project in localAll) {
            if (project.ownerId.isBlank()) {
                val owned = project.copy(
                    ownerId = user.uid,
                    ownerEmail = user.emailLower,
                    ownerName = user.displayName,
                    memberUids = listOf(user.uid),
                    memberEmails = listOfNotNull(user.emailLower.takeIf { it.isNotBlank() }),
                    memberProfiles = mapOf(
                        user.uid to ProjectMemberProfile(
                            uid = user.uid,
                            email = user.emailLower,
                            displayName = user.displayName,
                            photoUrl = user.photoUrl,
                            role = CollaboratorRole.OWNER.firestoreValue
                        )
                    )
                )
                projectDao.upsertProject(owned.toEntity())
                syncQueueDao.enqueue(SyncQueueEntity(projectId = owned.id, action = SyncAction.UPSERT))
            }
        }
    }

    private suspend fun reconcileRemoteProjects(
        remoteProjects: List<Project>,
        user: AuthUserInfo
    ) {
        mergeMutex.withLock {
            for (remote in remoteProjects) {
                val pendingItem = syncQueueDao.getForProject(remote.id)
                if (pendingItem?.action == SyncAction.DELETE) continue

                val localEntity = projectDao.getProjectById(remote.id)
                if (localEntity?.deletedAt != null) continue
                val local = localEntity?.toDomain()
                val merged = if (local == null) {
                    remote
                } else {
                    ObjectConflictMerger.mergeProjects(
                        local = local,
                        remote = remote,
                        preferLocalSharing = pendingItem?.action == SyncAction.SHARING
                    )
                }
                projectDao.upsertProject(merged.toEntity())

                // If user was invited by email and hasn't claimed their UID yet, bind it automatically
                if (remote.ownerId != user.uid &&
                    user.uid !in remote.members &&
                    user.emailLower.isNotBlank() &&
                    user.emailLower in remote.pendingRoles
                ) {
                    claimInviteAsync(remote, user)
                }
            }
        }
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
            val localProjects = projectDao.getAllProjectsOnce().mapNotNull { it.toDomain() }
            for (local in localProjects) {
                val pending = syncQueueDao.getForProject(local.id)
                if (pending != null) continue
                // Only prune projects that belong to cloud (non-blank ownerId) and are no longer visible remotely
                if (local.ownerId.isNotBlank() && local.id !in visibleRemoteIds) {
                    // Never delete local-only owned drafts that haven't been synced yet;
                    // if it's a shared project we lost access to, or an owned project deleted on another device, remove locally.
                    if (local.ownerId != user.uid || hasReceivedOwnedSnapshot) {
                        projectDao.deleteProjectById(local.id)
                    }
                }
            }
        }
    }

    private suspend fun flushPendingQueue() {
        val user = _activeUser.value ?: return
        if (!_isOnline.value) return

        flushMutex.withLock {
            _isFlushing.value = true
            try {
                val items = syncQueueDao.getAllOnce()
                for (item in items) {
                    if (!_isOnline.value || _activeUser.value?.uid != user.uid) break
                    val succeeded = processQueueItem(item, user)
                    if (succeeded) {
                        syncQueueDao.remove(item.projectId)
                        _lastSyncError.value = null
                    }
                }
            } finally {
                _isFlushing.value = false
            }
        }
    }

    private suspend fun processQueueItem(item: SyncQueueEntity, user: AuthUserInfo): Boolean {
        val docRef = firestore.collection(COLLECTION_PROJECTS).document(item.projectId)
        val path = "$COLLECTION_PROJECTS/${item.projectId}"

        return try {
            when (item.action) {
                SyncAction.DELETE -> {
                    docRef.delete().await()
                    true
                }

                SyncAction.SHARING, SyncAction.UPSERT -> {
                    val localEntity = projectDao.getProjectById(item.projectId)
                        ?: return true // Already deleted locally
                    if (localEntity.deletedAt != null) {
                        return true // Moved to trash locally; never resurrect
                    }
                    val local = localEntity.toDomain()
                        ?: return true

                    val remoteSnap = docRef.get().await()
                    if (!remoteSnap.exists()) {
                        // Create document only if current user is owner
                        if (!local.isOwnedBy(user.uid)) {
                            return true
                        }
                        val prepared = ensureOwnerMetadata(local, user)
                        projectDao.upsertProject(prepared.toEntity())
                        docRef.set(FirestoreProjectMapper.toCreateMap(prepared)).await()
                        true
                    } else {
                        val remote = FirestoreProjectMapper.fromSnapshot(remoteSnap)
                        val merged = if (remote != null) {
                            ObjectConflictMerger.mergeProjects(
                                local = local,
                                remote = remote,
                                preferLocalSharing = item.action == SyncAction.SHARING && local.isOwnedBy(user.uid)
                            )
                        } else {
                            local
                        }
                        projectDao.upsertProject(merged.toEntity())

                        if (item.action == SyncAction.SHARING && merged.isOwnedBy(user.uid)) {
                            val combined = FirestoreProjectMapper.toPlanUpdateMap(merged) +
                                FirestoreProjectMapper.toSharingUpdateMap(merged)
                            docRef.update(combined).await()
                        } else if (merged.canEdit(user.uid, user.emailLower)) {
                            docRef.update(FirestoreProjectMapper.toPlanUpdateMap(merged)).await()
                        }
                        true
                    }
                }

                else -> true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            FirestoreErrorHandler.logFirestoreError(e, OperationType.WRITE, path)
            _lastSyncError.value = e.message
            when (e.code) {
                // Permanent rule/permission rejection — drop from queue so it doesn't spin forever
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.INVALID_ARGUMENT -> true
                // Transient network/unavailable — keep in queue and retry later
                else -> {
                    delay(1500)
                    false
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Sync queue push failed for ${item.projectId}", e)
            _lastSyncError.value = e.message
            false
        }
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
            memberProfiles = nextProfiles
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

    private fun Project.toEntity(): ProjectEntity = ProjectEntity(
        id = id,
        name = name,
        createdAt = createdAt,
        updatedAt = updatedAt,
        payloadJson = projectAdapter.toJson(this)
    )

    private fun ProjectEntity.toDomain(): Project? = runCatching {
        projectAdapter.fromJson(payloadJson)?.copy(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt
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
    }
}
