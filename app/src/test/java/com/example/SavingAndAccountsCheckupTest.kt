package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.firebase.GoogleAuthManager
import com.example.data.local.PlanSketchDatabase
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectStorageScope
import com.example.data.local.SyncAction
import com.example.data.sync.CloudSyncManager
import com.example.model.AuthUserInfo
import com.example.model.CollaboratorRole
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.StrokePointMm
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.model.Wall
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.GuestPlansMigrationDialog
import com.example.ui.auth.ShareRequiresSignInDialog
import com.example.ui.auth.SignOutConfirmDialog
import com.example.ui.editor.EditorTopBar
import com.example.ui.editor.EditorViewModel
import com.example.ui.editor.SaveStatus
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.share.ShareScreen
import com.example.ui.theme.PlanSketchTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * End-to-end check-up suite for Saving & Accounts:
 * 1. Guest create & reopen (UI first screen + local persistence + no sync + guest data-loss note)
 * 2. Guest then sign in ("Add" vs "Keep on device only", zero duplicates, zero data loss)
 * 3. Offline edits then reconnect + 4-state sync indicator ("Saved on device", "Syncing", "Synced", "Sync failed")
 * 4. Two devices (conflict copy creation instead of overwriting + cross-device deletion propagation)
 * 5. Sign out (unsynced changes warning, account plans removed from device, guest plans kept) & switch account isolation
 * 6. Sharing (guest sign-in gate, local-only promotion prompt, signed-in collaborator invite)
 * 7. Killing the app mid-edit (debounced auto-save + emergency flush on pause/onCleared recovers mid-edit state)
 * 8. Room MIGRATION_3_4 preserves all pre-existing plans non-destructively
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class SavingAndAccountsCheckupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var dbFile: File
    private lateinit var db: PlanSketchDatabase
    private lateinit var syncManager: CloudSyncManager
    private lateinit var repository: ProjectRepository
    private lateinit var prefs: AppPreferencesRepository
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    private val userA = AuthUserInfo(
        uid = "uid-alice",
        email = "alice@example.com",
        displayName = "Alice Architect"
    )
    private val userB = AuthUserInfo(
        uid = "uid-bob",
        email = "bob@example.com",
        displayName = "Bob Builder"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:plansketchtest")
                    .setApiKey("AIzaSyTestKeyForRobolectricOnly0000000")
                    .setProjectId("plansketch-test")
                    .build()
            )
        }
        dbFile = File(context.cacheDir, "saving_accounts_test_${UUID.randomUUID()}.db")
        db = buildDb(dbFile)
        syncManager = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = db.projectVersionDao()
        )
        // Keep offline during unit tests unless explicitly toggled so background Firestore RPCs don't interfere
        syncManager.reportConnectivityChanged(false)
        repository = ProjectRepository(
            projectDao = db.projectDao(),
            projectVersionDao = db.projectVersionDao(),
            syncManager = syncManager,
            moshi = moshi
        )
        prefs = AppPreferencesRepository(context)
    }

    @After
    fun tearDown() {
        syncManager.close()
        db.close()
        dbFile.delete()
        File("${dbFile.path}-wal").delete()
        File("${dbFile.path}-shm").delete()
    }

    private fun buildDb(file: File): PlanSketchDatabase = Room.databaseBuilder(
        context,
        PlanSketchDatabase::class.java,
        file.absolutePath
    ).allowMainThreadQueries().build()

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(15)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. GUEST CREATE & REOPEN
    // -------------------------------------------------------------------------

    @Test
    fun check1_guestFirstScreenCreateEditAndReopenWithoutSync(): Unit = runBlocking {
        var guestClicked = false
        val authManager = GoogleAuthManager(context)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                AuthScreen(
                    authManager = authManager,
                    allowAutoSignIn = false,
                    onContinueAsGuest = { guestClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        // First screen offers Sign in with Google, Continue as guest, and guest data-loss note
        composeRule.onNodeWithTag("google_sign_in_button").assertIsDisplayed()
        composeRule.onNodeWithTag("continue_as_guest_button").assertIsDisplayed()
        composeRule.onNodeWithTag("auth_guest_data_note").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in with Google").assertIsDisplayed()
        composeRule.onNodeWithText("Continue as guest").assertIsDisplayed()

        composeRule.onNodeWithTag("continue_as_guest_button").performClick()
        composeRule.waitForIdle()
        assertTrue(guestClicked)

        // Persist guest mode preference & create a guest plan
        prefs.setGuestMode(true)
        assertTrue(prefs.isGuestMode.first())

        val created = repository.createProject("Guest Studio")
        assertTrue("Guest plan must be marked local-only", created.isLocalOnly)
        assertEquals("", created.ownerId)

        // Edit the plan with a wall
        val edited = created.copy(
            walls = listOf(
                Wall(id = "w_guest_1", startMm = PointMm(0.0, 0.0), endMm = PointMm(3500.0, 0.0))
            )
        )
        repository.saveProject(edited)

        // Guest plans must NEVER enqueue to cloud sync, and status must be "Saved on device"
        assertTrue("Guest edits must not enqueue to sync_queue", db.syncQueueDao().getAllOnce().isEmpty())
        assertEquals(SyncIndicatorState.SAVED_ON_DEVICE, syncManager.syncStatus.value)
        assertEquals("Saved on device", syncManager.syncStatus.value.label)

        // Close and reopen the database (simulates app restart in guest mode)
        syncManager.close()
        db.close()

        val reopenedDb = buildDb(dbFile)
        val reopenedSync = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = reopenedDb.projectDao(),
            syncQueueDao = reopenedDb.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = reopenedDb.projectVersionDao()
        )
        val reopenedRepo = ProjectRepository(
            projectDao = reopenedDb.projectDao(),
            projectVersionDao = reopenedDb.projectVersionDao(),
            syncManager = reopenedSync,
            moshi = moshi
        )
        try {
            val reloadedList = reopenedRepo.projects.first()
            assertEquals(1, reloadedList.size)
            assertEquals("Guest Studio", reloadedList[0].name)
            assertEquals(1, reloadedList[0].walls.size)
            assertTrue(reloadedList[0].isLocalOnly)
            assertTrue(reopenedDb.syncQueueDao().getAllOnce().isEmpty())
        } finally {
            reopenedSync.close()
            reopenedDb.close()
        }
        // Recreate `db` & `syncManager` so @After tearDown closes cleanly
        db = buildDb(dbFile)
        syncManager = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = db.projectVersionDao()
        )
    }

    // -------------------------------------------------------------------------
    // 2. GUEST THEN SIGN IN (KEEP LOCAL VS ADD TO ACCOUNT, ZERO DUPLICATES)
    // -------------------------------------------------------------------------

    @Test
    fun check2_guestThenSignInKeepLocalOrAddToAccountWithoutDuplicates(): Unit = runBlocking {
        // Create two guest plans with content
        val guest1 = repository.createProject("Guest Loft").copy(
            walls = listOf(Wall(id = "gw1", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0)))
        )
        repository.saveProject(guest1)
        repository.createProject("Guest Bath")
        assertEquals(2, repository.countGuestPlans())
        assertTrue(db.syncQueueDao().getAllOnce().isEmpty())

        // Verify migration dialog UI shows both "Add" and "Keep on device only"
        var choseAdd = false
        var choseKeep = false
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                GuestPlansMigrationDialog(
                    guestPlanCount = 2,
                    accountEmail = userA.email,
                    onAddToAccount = { choseAdd = true },
                    onKeepOnDeviceOnly = { choseKeep = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guest_migration_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("Add your guest plans to your account?").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_migration_keep_local_button").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_migration_add_button").assertIsDisplayed()

        // Path A: User taps "Keep on device only"
        composeRule.onNodeWithTag("guest_migration_keep_local_button").performClick()
        assertTrue(choseKeep)

        syncManager.startForUser(userA)
        delay(50)

        // Both guest plans remain visible to User A as local-only, and still NOT queued for sync
        val afterKeep = repository.projects.first()
        assertEquals(2, afterKeep.size)
        assertTrue("All kept guest plans must stay local-only", afterKeep.all { it.isLocalOnly })
        assertTrue("Kept guest plans must NOT enqueue to sync_queue", db.syncQueueDao().getAllOnce().isEmpty())

        // Path B: User chooses "Add" to migrate guest plans to account
        composeRule.onNodeWithTag("guest_migration_add_button").performClick()
        assertTrue(choseAdd)

        val migratedCount = repository.migrateGuestPlansToAccount(userA)
        assertEquals(2, migratedCount)
        assertEquals(0, repository.countGuestPlans())

        val afterAdd = repository.projects.first()
        assertEquals("No duplicates should be created", 2, afterAdd.size)
        assertTrue(afterAdd.none { it.isLocalOnly })
        assertTrue(afterAdd.all { it.ownerId == userA.uid })
        assertEquals(1, afterAdd.first { it.id == guest1.id }.walls.size)

        // Both migrated plans are enqueued for cloud upload
        val queued = db.syncQueueDao().getForAccountOnce(userA.uid)
        assertEquals(2, queued.size)

        // Running migration a second time must be idempotent (0 migrated, no duplicates)
        val secondRun = repository.migrateGuestPlansToAccount(userA)
        assertEquals(0, secondRun)
        assertEquals(2, repository.projects.first().size)
    }

    // -------------------------------------------------------------------------
    // 3. OFFLINE EDITS THEN RECONNECT & 4-STATE SYNC INDICATOR
    // -------------------------------------------------------------------------

    @Test
    fun check3_offlineEditsReconnectAndFourStateSyncStatus(): Unit = runBlocking {
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(userA)
        delay(40)

        // Offline edit saves locally immediately, queues sync, and reports "Saved on device"
        val plan = repository.createProject("Offline Loft")
        val updated = plan.copy(
            walls = listOf(Wall(id = "w_off", startMm = PointMm(0.0, 0.0), endMm = PointMm(2800.0, 0.0)))
        )
        repository.saveProject(updated)
        delay(40)

        assertEquals(SyncIndicatorState.SAVED_ON_DEVICE, syncManager.syncStatus.value)
        assertEquals(1, repository.getUnsyncedCountForActiveUser())
        assertEquals(1, repository.getProject(plan.id)!!.walls.size)

        // Reconnect: status transitions out of offline to SYNCING (while queue is pending)
        syncManager.reportConnectivityChanged(true)
        withTimeout(3_000L) {
            while (syncManager.syncStatus.value == SyncIndicatorState.SAVED_ON_DEVICE) {
                delay(15)
            }
        }
        assertTrue(
            "Expected SYNCING or SYNC_FAILED/SYNCED after reconnect, got ${syncManager.syncStatus.value}",
            syncManager.syncStatus.value in setOf(
                SyncIndicatorState.SYNCING,
                SyncIndicatorState.SYNCED,
                SyncIndicatorState.SYNC_FAILED
            )
        )

        // Explicit Sync failed state + UI rendering in EditorTopBar (no Save button!)
        syncManager.markSyncFailedForTesting("Network unreachable")
        delay(40)
        assertEquals(SyncIndicatorState.SYNC_FAILED, syncManager.syncStatus.value)
        assertEquals("Sync failed", syncManager.syncStatus.value.label)

        var retryTapped = false
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                EditorTopBar(
                    projectName = "Offline Loft",
                    roomCount = 0,
                    totalAreaLabel = "0.0 m²",
                    saveStatus = SaveStatus.SAVED,
                    syncStatus = SyncIndicatorState.SYNC_FAILED,
                    isReadOnly = false,
                    is3DMode = false,
                    canUndo = false,
                    canRedo = false,
                    themeMode = ThemeMode.LIGHT,
                    onBack = {},
                    onUndo = {},
                    onRedo = {},
                    onTriggerSync = { retryTapped = true },
                    onOpenShare = {},
                    onOpenSummary = {},
                    onOpenHistory = {},
                    onRecenterView = {},
                    onOpenExport = {},
                    onOpenSettings = {},
                    onOpenBoardBackground = {},
                    onCycleTheme = {},
                    onOpenHints = {},
                    isLocalOnly = false
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("editor_save_sync_status", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Sync failed", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("editor_title_summary_area").performClick()
        assertTrue("Tapping Sync failed status must trigger retry", retryTapped)
    }

    // -------------------------------------------------------------------------
    // 4. TWO DEVICES: CONFLICT COPY & CROSS-DEVICE DELETION
    // -------------------------------------------------------------------------

    @Test
    fun check4_twoDeviceConflictKeepsBothAsConflictCopyAndPropagatesRemoteDelete(): Unit = runBlocking {
        syncManager.reportConnectivityChanged(false)
        syncManager.startForUser(userA)
        delay(40)

        // Start with synced plan at T0 = 1000L on Device A
        val basePlan = Project(
            id = "shared-plan-1",
            name = "Two-Device Flat",
            createdAt = 1000L,
            updatedAt = 1000L,
            ownerId = userA.uid,
            ownerEmail = userA.emailLower,
            ownerName = userA.displayName,
            memberUids = listOf(userA.uid),
            memberEmails = listOf(userA.emailLower),
            walls = listOf(Wall(id = "w_base", startMm = PointMm(0.0, 0.0), endMm = PointMm(3000.0, 0.0)))
        )
        syncManager.reconcileRemoteProjects(listOf(basePlan), userA)
        assertNotNull(repository.getProject(basePlan.id))

        // Device A edits offline (adds wall w_device_a -> enqueues UPSERT)
        val deviceAEdited = repository.getProject(basePlan.id)!!.copy(
            walls = basePlan.walls + Wall(id = "w_device_a", startMm = PointMm(0.0, 1000.0), endMm = PointMm(2000.0, 1000.0))
        )
        repository.saveProject(deviceAEdited)
        assertEquals(SyncAction.UPSERT, db.syncQueueDao().getForProject(basePlan.id)?.action)

        // Meanwhile Device B edited the same plan and pushed T1 = 5000L (added w_device_b)
        val deviceBRemote = basePlan.copy(
            updatedAt = 5000L,
            walls = basePlan.walls + Wall(id = "w_device_b", startMm = PointMm(0.0, 2000.0), endMm = PointMm(4000.0, 2000.0))
        )

        // Device A receives remote snapshot from Device B -> MUST keep BOTH versions!
        syncManager.reconcileRemoteProjects(listOf(deviceBRemote), userA)

        val allPlans = repository.projects.first()
        assertEquals("Both original and conflict copy must exist", 2, allPlans.size)

        val originalAfter = allPlans.first { it.id == basePlan.id }
        assertTrue(
            "Original plan must hold Device B's wall",
            originalAfter.walls.any { it.id == "w_device_b" }
        )

        val conflictCopy = allPlans.first { it.id != basePlan.id }
        assertEquals("Two-Device Flat (Conflict copy)", conflictCopy.name)
        assertTrue(
            "Conflict copy must preserve Device A's wall",
            conflictCopy.walls.any { it.id == "w_device_a" }
        )
        assertFalse("Conflict copy belongs to account so it syncs back", conflictCopy.isLocalOnly)
        assertEquals(SyncAction.UPSERT, db.syncQueueDao().getForProject(conflictCopy.id)?.action)
        assertNotNull("User must be notified about conflict copy", repository.conflictNotice.value)
        assertTrue(repository.conflictNotice.value!!.contains("Conflict copy"))

        // Also keep a guest plan on Device A to prove cross-device delete NEVER deletes guest plans
        val guestEntity = ProjectEntity(
            id = "guest-keep-me",
            name = "My Guest Plan",
            createdAt = 2000L,
            updatedAt = 2000L,
            payloadJson = moshi.adapter(Project::class.java).toJson(
                Project(id = "guest-keep-me", name = "My Guest Plan", isLocalOnly = true)
            ),
            storageScope = ProjectStorageScope.GUEST,
            accountUid = ""
        )
        db.projectDao().upsertProject(guestEntity)

        // Device B deletes `basePlan.id` remotely -> remote visible set is empty
        syncManager.applyRemoteVisibleSet(
            ownedIds = emptySet(),
            sharedIds = emptySet(),
            user = userA
        )

        val afterRemoteDelete = repository.projects.first()
        assertNull("Remotely deleted account plan must be removed from Device A", repository.getProject(basePlan.id))
        assertNotNull("Pending local conflict copy must NOT be prematurely pruned", repository.getProject(conflictCopy.id))
        assertNotNull("Guest plan must NEVER be pruned by remote sync", repository.getProject("guest-keep-me"))
        assertEquals(2, afterRemoteDelete.size)

        // Local delete of an account plan enqueues SyncAction.DELETE so other devices delete it too
        repository.moveProjectToTrash(conflictCopy.id)
        assertEquals(SyncAction.DELETE, db.syncQueueDao().getForProject(conflictCopy.id)?.action)
    }

    // -------------------------------------------------------------------------
    // 5. SIGN OUT (UNSYNCED WARNING) & SWITCH ACCOUNT ISOLATION
    // -------------------------------------------------------------------------

    @Test
    fun check5_signOutWarnsWhenUnsyncedRemovesAccountPlansKeepsGuestAndIsolatesNextAccount(): Unit = runBlocking {
        // Create 1 guest plan before sign-in
        val guestPlan = repository.createProject("Device Only Guest Plan")
        assertTrue(guestPlan.isLocalOnly)

        // Sign in as User A (choose Keep on device only for guestPlan)
        syncManager.startForUser(userA)
        delay(40)

        // Create an account plan for User A while offline (unsynced!)
        val alicePlan = repository.createProject("Alice Private Villa")
        assertFalse(alicePlan.isLocalOnly)
        assertEquals(userA.uid, alicePlan.ownerId)
        assertEquals(1, repository.getUnsyncedCountForActiveUser())

        // Verify SignOutConfirmDialog displays unsynced warning when unsyncedCount > 0
        var confirmedSignOut = false
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                SignOutConfirmDialog(
                    unsyncedCount = 1,
                    onConfirmSignOut = { confirmedSignOut = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sign_out_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("Unsynced changes").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_sign_out_button").performClick()
        assertTrue(confirmedSignOut)

        // Perform sign-out: Alice's account plans are removed from device; guest plan stays!
        syncManager.stopForSignOut(clearAccountData = true)
        val afterSignOut = repository.projects.first()
        assertEquals(1, afterSignOut.size)
        assertEquals(guestPlan.id, afterSignOut[0].id)
        assertNull("Alice's account plan must be removed on sign-out", repository.getProject(alicePlan.id))

        // Inject a stale legacy row owned by Alice to prove User B NEVER sees Alice's data even on upgrade
        db.projectDao().upsertProject(
            ProjectEntity(
                id = "stale-alice-legacy",
                name = "Alice Secret Plan",
                createdAt = 100L,
                updatedAt = 100L,
                payloadJson = moshi.adapter(Project::class.java).toJson(
                    Project(id = "stale-alice-legacy", name = "Alice Secret Plan", ownerId = userA.uid)
                ),
                storageScope = ProjectStorageScope.LEGACY,
                accountUid = ""
            )
        )

        // User B signs in -> must NEVER see Alice's plans; sees only device guest plan + Bob's own plans
        syncManager.startForUser(userB)
        delay(80)
        val bobVisible = repository.projects.first()
        assertTrue("Bob must never see Alice's plans", bobVisible.none { it.ownerId == userA.uid })
        assertEquals(listOf(guestPlan.id), bobVisible.map { it.id })

        // Bob creates his own plan, signs out, Alice signs back in and receives her cloud snapshot -> Alice's plan returns!
        val bobPlan = repository.createProject("Bob Workshop")
        syncManager.stopForSignOut(clearAccountData = true)
        assertNull(repository.getProject(bobPlan.id))

        syncManager.startForUser(userA)
        delay(40)
        syncManager.reconcileRemoteProjects(listOf(alicePlan), userA)
        val aliceReturned = repository.projects.first()
        assertTrue("Alice's plan must return on next sign-in", aliceReturned.any { it.id == alicePlan.id })
        assertTrue("Guest plan must still be present", aliceReturned.any { it.id == guestPlan.id })
        assertTrue("Alice must never see Bob's plan", aliceReturned.none { it.id == bobPlan.id })
    }

    // -------------------------------------------------------------------------
    // 6. SHARING: GUEST GATE & LOCAL-PLAN PROMOTION
    // -------------------------------------------------------------------------

    @Test
    fun check6_sharingRequiresSignInExplainsWhyAndWorksWhenSignedIn(): Unit = runBlocking {
        // Guest creates a plan and attempts to share -> repository rejects cleanly
        val guestPlan = repository.createProject("Guest Floor")
        val guestShareAttempt = repository.addCollaborator(guestPlan.id, "friend@example.com", CollaboratorRole.EDITOR)
        assertTrue("Guest must not be allowed to share", guestShareAttempt.isFailure)

        // Dialog explains why sharing needs sign-in and offers "Sign in with Google"
        var signInTriggered = false
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                ShareRequiresSignInDialog(
                    isSignedInButLocalPlan = false,
                    onPrimaryAction = { signInTriggered = true },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_signin_dialog_title").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in to share plans").assertIsDisplayed()
        composeRule.onNodeWithTag("share_signin_confirm_button").performClick()
        assertTrue(signInTriggered)

        // Signed-in user who kept a plan on device only cannot share it until promoted
        syncManager.startForUser(userA)
        delay(40)
        val localShareAttempt = repository.addCollaborator(guestPlan.id, "friend@example.com", CollaboratorRole.EDITOR)
        assertTrue("Local-only guest plan must be promoted before sharing", localShareAttempt.isFailure)

        // Promote single guest plan to account -> now sharing succeeds!
        val promoted = repository.migrateSingleGuestPlanToAccount(guestPlan.id, userA)
        assertNotNull(promoted)
        assertFalse(promoted!!.isLocalOnly)
        assertEquals(userA.uid, promoted.ownerId)

        val shareResult = repository.addCollaborator(guestPlan.id, "friend@example.com", CollaboratorRole.EDITOR)
        assertTrue("Signed-in owner must be able to share promoted plan", shareResult.isSuccess)
        val sharedProject = repository.getProject(guestPlan.id)!!
        assertTrue("friend@example.com" in sharedProject.memberEmails)
        assertEquals(SyncAction.SHARING, db.syncQueueDao().getForProject(guestPlan.id)?.action)
    }

    @Test
    fun check6b_shareScreenDirectGuestFallbackShowsSignInPrompt(): Unit = runBlocking {
        val guestPlan = repository.createProject("Guest Share Check")
        var signInTapped = false

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                ShareScreen(
                    projectId = guestPlan.id,
                    repository = repository,
                    onBack = {},
                    onRequestSignIn = { signInTapped = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_requires_signin_card").assertIsDisplayed()
        composeRule.onNodeWithTag("share_screen_sign_in_button").performClick()
        assertTrue(signInTapped)
    }

    // -------------------------------------------------------------------------
    // 7. KILLING THE APP MID-EDIT (AUTO-SAVE & EMERGENCY FLUSH)
    // -------------------------------------------------------------------------

    @Test
    fun check7_killingAppMidEditPreservesUnflushedAndMidDragEdits(): Unit = runBlocking {
        val plan = repository.createProject("Mid-Edit Recovery")
        val vm = EditorViewModel(plan.id, repository, prefs)
        awaitVmLoaded(vm)

        // 1. Draw a wall (debounced 450ms — NOT yet written to SQLite!)
        vm.commitWallStroke(
            listOf(StrokePointMm(0.0, 0.0), StrokePointMm(3200.0, 0.0)),
            endpointSnapToleranceMm = 20.0
        )
        val wallId = vm.uiState.value.project!!.walls.first().id

        // 2. Start dragging that wall mid-gesture (finger still down, endDragMutation NOT called!)
        vm.beginDragMutation()
        vm.dragWallBody(wallId, PointMm(0.0, 800.0), snapToleranceMm = 20.0)
        assertEquals(800.0, vm.uiState.value.project!!.walls.first().startMm.y, 1.0)

        // 3. Simulate app minimised / killed mid-edit BEFORE debounce fires
        val clearMethod = androidx.lifecycle.ViewModel::class.java.getDeclaredMethod("onCleared")
        clearMethod.isAccessible = true
        clearMethod.invoke(vm)

        // Give the IO emergencySaveScope a moment to commit the SQLite transaction
        withTimeout(3_000L) {
            while (true) {
                val p = repository.getProject(plan.id)
                if (p != null && p.walls.size == 1 && kotlin.math.abs(p.walls[0].startMm.y - 800.0) < 2.0) {
                    break
                }
                delay(20)
            }
        }

        // 4. Close DB completely & reopen from disk to prove zero data loss across process kill
        syncManager.close()
        db.close()

        val reopenedDb = buildDb(dbFile)
        val reopenedSync = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = reopenedDb.projectDao(),
            syncQueueDao = reopenedDb.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = reopenedDb.projectVersionDao()
        )
        val reopenedRepo = ProjectRepository(
            projectDao = reopenedDb.projectDao(),
            projectVersionDao = reopenedDb.projectVersionDao(),
            syncManager = reopenedSync,
            moshi = moshi
        )
        try {
            val recovered = reopenedRepo.getProject(plan.id)
            assertNotNull("Plan must survive mid-edit process kill", recovered)
            assertEquals(1, recovered!!.walls.size)
            assertEquals(800.0, recovered.walls[0].startMm.y, 1.0)
        } finally {
            reopenedSync.close()
            reopenedDb.close()
        }

        // Restore db/syncManager handles for @After
        db = buildDb(dbFile)
        syncManager = CloudSyncManager(
            context = context,
            firestore = FirebaseFirestore.getInstance(),
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi,
            projectVersionDao = db.projectVersionDao()
        )
    }

    // -------------------------------------------------------------------------
    // 8. ROOM MIGRATION 3 -> 4 PRESERVES ALL PRE-EXISTING PLANS
    // -------------------------------------------------------------------------

    @Test
    fun check8_roomMigration3To4PreservesExistingPlansAndHomeGuestBanner(): Unit = runBlocking {
        // Create a real v3 SQLite database on disk with an existing project row
        val v3File = File(context.cacheDir, "migration_v3_${UUID.randomUUID()}.db")
        try {
            val rawDb = SQLiteDatabase.openOrCreateDatabase(v3File, null)
            rawDb.version = 3
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS projects (
                    id TEXT NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    createdAt INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    payloadJson TEXT NOT NULL,
                    deletedAt INTEGER
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS sync_queue (
                    projectId TEXT NOT NULL PRIMARY KEY,
                    action TEXT NOT NULL,
                    enqueuedAt INTEGER NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                """
                CREATE TABLE IF NOT EXISTS project_versions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    projectId TEXT NOT NULL,
                    savedAt INTEGER NOT NULL,
                    summary TEXT NOT NULL,
                    wallCount INTEGER NOT NULL,
                    roomCount INTEGER NOT NULL,
                    itemCount INTEGER NOT NULL,
                    contentHash INTEGER NOT NULL,
                    payloadJson TEXT NOT NULL
                )
                """.trimIndent()
            )
            rawDb.execSQL(
                "CREATE INDEX IF NOT EXISTS index_project_versions_projectId_savedAt ON project_versions (projectId, savedAt)"
            )
            val legacyProject = Project(
                id = "legacy-existing-1",
                name = "Pre-Upgrade Floor Plan",
                walls = listOf(Wall(id = "lw1", startMm = PointMm(0.0, 0.0), endMm = PointMm(5000.0, 0.0)))
            )
            val json = moshi.adapter(Project::class.java).toJson(legacyProject)
            rawDb.execSQL(
                "INSERT INTO projects (id, name, createdAt, updatedAt, payloadJson, deletedAt) VALUES (?, ?, ?, ?, ?, NULL)",
                arrayOf<Any>(legacyProject.id, legacyProject.name, 100L, 200L, json)
            )
            rawDb.close()

            // Open with Room v4 + MIGRATION_3_4
            val migratedDb = Room.databaseBuilder(
                context,
                PlanSketchDatabase::class.java,
                v3File.absolutePath
            )
                .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
                .addMigrations(
                    PlanSketchDatabase.MIGRATION_1_2,
                    PlanSketchDatabase.MIGRATION_2_3,
                    PlanSketchDatabase.MIGRATION_3_4
                )
                .allowMainThreadQueries()
                .build()
            try {
                val migratedRow = migratedDb.projectDao().getProjectById("legacy-existing-1")
                assertNotNull("Existing v3 plan must never be lost on migration", migratedRow)
                assertEquals("Pre-Upgrade Floor Plan", migratedRow!!.name)
                assertEquals(ProjectStorageScope.LEGACY, migratedRow.storageScope)
                assertEquals("", migratedRow.accountUid)
            } finally {
                migratedDb.close()
            }
        } finally {
            v3File.delete()
            File("${v3File.path}-wal").delete()
            File("${v3File.path}-shm").delete()
        }

        // Also verify HomeScreen shows the guest mode banner & guest account menu when activeUser == null
        var signInFromHome = false
        val homeVm = HomeViewModel(repository, prefs)
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = homeVm,
                    onOpenProject = {},
                    onOpenShare = {},
                    onOpenSettings = {},
                    onSignOut = {},
                    onRequestSignIn = { signInFromHome = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_guest_mode_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_account_button").assertIsDisplayed()
        composeRule.onNodeWithTag("guest_banner_sign_in_button").performClick()
        assertTrue(signInFromHome)
    }
}
