package com.example

import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.local.PlanSketchDatabase
import com.example.data.local.ProjectEntity
import com.example.data.sync.CloudSyncManager
import com.example.model.ArchitecturalPalette
import com.example.model.BoardBackgroundPreset
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.OpeningKind
import com.example.model.PlansSortOrder
import com.example.model.PlansViewMode
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ProjectSettings
import com.example.model.ThemeMode
import com.example.model.Wall
import com.example.model.WallOpening
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.home.PlanThumbnailCache
import com.example.ui.home.PlanThumbnailRenderer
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.example.model.Room as PlanRoom

/**
 * Full check-up suite for redesigned Plans List screen:
 * 1. Compact grid (2 per row on portrait phone, 3+ on wider screens) & list view toggle persisted across restarts
 * 2. Empty plan placeholder ("Empty plan") & large plan auto-fitted real preview + RAM/disk caching
 * 3. Editing a plan & returning to list + shared-user synced updates refresh thumbnail automatically
 * 4. Shared plan icon indicator & offline disk-cached thumbnail loading
 * 5. Dark & coloured board backgrounds (White, Cream, Mint, Dark, Blueprint, Custom HEX) in real thumbnails
 * 6. All actions in both views (Open, Rename, Duplicate, Share, Export, Delete with confirmation), Search & Sort
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
class PlansListRedesignCheckupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: PlanSketchDatabase
    private lateinit var repository: ProjectRepository
    private lateinit var prefsRepository: AppPreferencesRepository
    private lateinit var syncManager: CloudSyncManager
    private lateinit var viewModelStore: ViewModelStore
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:abcdef123456")
                    .setApiKey("AIzaSyTestFakeKeyForRobolectric123456")
                    .setProjectId("plansketch-home-redesign-test")
                    .build()
            )
        }
        PlanThumbnailCache.clearAll(context)
        db = Room.inMemoryDatabaseBuilder(context, PlanSketchDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val firestore = FirebaseFirestore.getInstance()
        syncManager = CloudSyncManager(
            context = context,
            firestore = firestore,
            projectDao = db.projectDao(),
            syncQueueDao = db.syncQueueDao(),
            moshi = moshi
        )
        repository = ProjectRepository(
            projectDao = db.projectDao(),
            projectVersionDao = db.projectVersionDao(),
            syncManager = syncManager,
            moshi = moshi
        )
        prefsRepository = AppPreferencesRepository(context, moshi)
        runBlocking {
            prefsRepository.setPlansViewMode(PlansViewMode.GRID)
            prefsRepository.setPlansSortOrder(PlansSortOrder.LAST_EDITED)
        }
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        runBlocking {
            prefsRepository.setPlansViewMode(PlansViewMode.GRID)
            prefsRepository.setPlansSortOrder(PlansSortOrder.LAST_EDITED)
        }
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        PlanThumbnailCache.clearAll(context)
        syncManager.close()
        db.close()
    }

    private fun createHomeVm(keySuffix: String = "default"): HomeViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(repository, prefsRepository) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["home_vm_$keySuffix", HomeViewModel::class.java]
    }

    private fun buildSampleRoomPlan(
        id: String,
        name: String,
        createdAt: Long = 1700000000000L,
        updatedAt: Long = 1700000000000L,
        preset: BoardBackgroundPreset = BoardBackgroundPreset.WHITE,
        customBgArgb: Long = preset.defaultColorArgb,
        wallColor: Long = ArchitecturalPalette.WALL_SLATE,
        roomColor: Long = ArchitecturalPalette.FLOOR_OAK,
        sharedEmail: String? = null
    ): Project {
        val w1 = Wall(id = "${id}_w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(4000.0, 0.0), thicknessMm = 180.0, colorArgb = wallColor)
        val w2 = Wall(id = "${id}_w2", startMm = PointMm(4000.0, 0.0), endMm = PointMm(4000.0, 3000.0), thicknessMm = 180.0, colorArgb = wallColor)
        val w3 = Wall(id = "${id}_w3", startMm = PointMm(4000.0, 3000.0), endMm = PointMm(0.0, 3000.0), thicknessMm = 180.0, colorArgb = wallColor)
        val w4 = Wall(id = "${id}_w4", startMm = PointMm(0.0, 3000.0), endMm = PointMm(0.0, 0.0), thicknessMm = 180.0, colorArgb = wallColor)
        val door = WallOpening(id = "${id}_d1", wallId = w1.id, kind = OpeningKind.DOOR, offsetAlongWallMm = 1200.0, widthMm = 900.0)
        val win = WallOpening(id = "${id}_win1", wallId = w2.id, kind = OpeningKind.WINDOW, offsetAlongWallMm = 1500.0, widthMm = 1200.0)
        val room = PlanRoom(
            id = "${id}_r1",
            name = "Living",
            polygonMm = listOf(PointMm(0.0, 0.0), PointMm(4000.0, 0.0), PointMm(4000.0, 3000.0), PointMm(0.0, 3000.0)),
            colorArgb = roomColor
        )
        val sofa = FurnitureItem(
            id = "${id}_f1",
            category = FurnitureCategory.SOFA,
            centerMm = PointMm(2000.0, 1500.0)
        )
        return Project(
            id = id,
            name = name,
            createdAt = createdAt,
            updatedAt = updatedAt,
            settings = ProjectSettings(
                boardBackgroundPreset = preset,
                boardBackgroundColorArgb = customBgArgb
            ),
            walls = listOf(w1, w2, w3, w4),
            openings = listOf(door, win),
            rooms = listOf(room),
            furniture = listOf(sofa),
            ownerId = "owner-1",
            ownerEmail = "owner@example.com",
            memberEmails = listOfNotNull("owner@example.com", sharedEmail),
            pendingRoles = if (sharedEmail != null) mapOf(sharedEmail to "editor") else emptyMap()
        )
    }

    private suspend fun insertWithExactTimestamps(project: Project) {
        val json = moshi.adapter(Project::class.java).toJson(project)
        db.projectDao().upsertProject(
            ProjectEntity(
                id = project.id,
                name = project.name,
                createdAt = project.createdAt,
                updatedAt = project.updatedAt,
                payloadJson = json
            )
        )
    }

    @Test
    fun checkup1_twoCardsPerRowOnPortraitPhone_gridListToggle_andViewModeRemembered(): Unit = runBlocking {
        val p1 = buildSampleRoomPlan("plan-1", "Alpha Loft", updatedAt = 3000L)
        val p2 = buildSampleRoomPlan("plan-2", "Beta Studio", updatedAt = 2000L)
        val p3 = buildSampleRoomPlan("plan-3", "Gamma Villa", updatedAt = 1000L)
        insertWithExactTimestamps(p1)
        insertWithExactTimestamps(p2)
        insertWithExactTimestamps(p3)

        val vm = createHomeVm("grid_list")
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(360.dp, 800.dp)) {
                    HomeScreen(
                        viewModel = vm,
                        onOpenProject = {},
                        onOpenShare = {},
                        onOpenSettings = {},
                        onSignOut = {}
                    )
                }
            }
        }

        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_plan-1").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("project_card_plan-2").fetchSemanticsNodes().isNotEmpty()
        }

        // Verify Grid view places 2 cards side-by-side on the same row on a 360dp portrait phone
        composeRule.onNodeWithTag("plans_grid_view").assertIsDisplayed()
        val b1 = composeRule.onNodeWithTag("project_card_plan-1").getUnclippedBoundsInRoot()
        val b2 = composeRule.onNodeWithTag("project_card_plan-2").getUnclippedBoundsInRoot()
        assertEquals("Cards 1 and 2 must sit on the same row in 2-col phone grid", b1.top.value, b2.top.value, 2f)
        assertTrue("Card 2 must be to the right of Card 1", b2.left >= b1.right)

        // Toggle to List view via top bar button
        composeRule.onNodeWithTag("toggle_view_mode_button").assertIsDisplayed().performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("plans_list_view").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("plans_list_view").assertIsDisplayed()
        composeRule.onNodeWithTag("project_row_plan-1").assertIsDisplayed()
        assertEquals(3, composeRule.onAllNodesWithText("1 room", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Simulate app restart: new HomeViewModel remembers LIST view from DataStore
        assertEquals(PlansViewMode.LIST, prefsRepository.plansViewMode.first())
        val restartedVm = createHomeVm("restarted")
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            restartedVm.viewMode.value == PlansViewMode.LIST
        }
        assertEquals(PlansViewMode.LIST, restartedVm.viewMode.value)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp")
    fun checkup1b_widerScreenShowsMoreThanTwoCardsPerRow(): Unit = runBlocking {
        val p1 = buildSampleRoomPlan("wide-1", "Unit 1", updatedAt = 4000L)
        val p2 = buildSampleRoomPlan("wide-2", "Unit 2", updatedAt = 3000L)
        val p3 = buildSampleRoomPlan("wide-3", "Unit 3", updatedAt = 2000L)
        insertWithExactTimestamps(p1)
        insertWithExactTimestamps(p2)
        insertWithExactTimestamps(p3)

        val vm = createHomeVm("wide")
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(1024.dp, 768.dp)) {
                    HomeScreen(
                        viewModel = vm,
                        onOpenProject = {},
                        onOpenShare = {},
                        onOpenSettings = {},
                        onSignOut = {}
                    )
                }
            }
        }
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_wide-3").fetchSemanticsNodes().isNotEmpty()
        }

        val b1 = composeRule.onNodeWithTag("project_card_wide-1").getUnclippedBoundsInRoot()
        val b2 = composeRule.onNodeWithTag("project_card_wide-2").getUnclippedBoundsInRoot()
        val b3 = composeRule.onNodeWithTag("project_card_wide-3").getUnclippedBoundsInRoot()
        assertEquals("Cards 1 & 2 on same row on tablet", b1.top.value, b2.top.value, 2f)
        assertEquals("Card 3 also on same row (>2 cols on wider screen)", b1.top.value, b3.top.value, 2f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun checkup2_emptyPlanPlaceholder_largePlanAutoFitAndCaching(): Unit = runBlocking {
        val emptyPlan = repository.createProject("Blank Sketch")
        assertTrue(PlanThumbnailRenderer.isProjectEmpty(emptyPlan))

        // Build a large 12-room multi-wing plan (18m x 12m) with 30+ walls, 18 furniture items, doors, windows
        val walls = mutableListOf<Wall>()
        val rooms = mutableListOf<PlanRoom>()
        val furniture = mutableListOf<FurnitureItem>()
        val openings = mutableListOf<WallOpening>()
        val cols = 4
        val rows = 3
        val cellW = 4500.0
        val cellH = 4000.0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x0 = c * cellW
                val y0 = r * cellH
                val x1 = x0 + cellW
                val y1 = y0 + cellH
                val topW = Wall(id = "lw_t_${r}_${c}", startMm = PointMm(x0, y0), endMm = PointMm(x1, y0), thicknessMm = 180.0, colorArgb = 0xFFDC2626L)
                val leftW = Wall(id = "lw_l_${r}_${c}", startMm = PointMm(x0, y0), endMm = PointMm(x0, y1), thicknessMm = 180.0, colorArgb = 0xFF1D4ED8L)
                walls.add(topW)
                walls.add(leftW)
                if (c == cols - 1) walls.add(Wall(id = "lw_r_${r}", startMm = PointMm(x1, y0), endMm = PointMm(x1, y1), thicknessMm = 180.0))
                if (r == rows - 1) walls.add(Wall(id = "lw_b_${c}", startMm = PointMm(x0, y1), endMm = PointMm(x1, y1), thicknessMm = 180.0))
                rooms.add(
                    PlanRoom(
                        id = "lr_${r}_${c}",
                        name = "Room ${r * cols + c + 1}",
                        polygonMm = listOf(PointMm(x0, y0), PointMm(x1, y0), PointMm(x1, y1), PointMm(x0, y1)),
                        colorArgb = ArchitecturalPalette.FLOOR_OAK
                    )
                )
                furniture.add(
                    FurnitureItem(
                        id = "lf_${r}_${c}",
                        category = FurnitureCategory.entries[(r * cols + c) % FurnitureCategory.entries.size],
                        centerMm = PointMm(x0 + cellW * 0.5, y0 + cellH * 0.5),
                        colorArgb = 0xFF0B6E66L
                    )
                )
                openings.add(WallOpening(id = "lo_${r}_${c}", wallId = topW.id, kind = OpeningKind.DOOR, offsetAlongWallMm = 1800.0, widthMm = 900.0))
            }
        }
        val largePlan = Project(
            id = "large-campus",
            name = "Large Office Floor",
            walls = walls,
            rooms = rooms,
            furniture = furniture,
            openings = openings
        )
        assertFalse(PlanThumbnailRenderer.isProjectEmpty(largePlan))

        // Render and cache large plan thumbnail
        val bmp = PlanThumbnailCache.getOrRender(context, largePlan, 320, 240)
        assertNotNull(bmp)
        assertEquals(320, bmp.width)
        assertEquals(256, bmp.height) // bucketSize(240) = 256

        // Corner stays background white (auto-fit padding), interior contains drawn coloured geometry
        assertEquals(AndroidColor.WHITE, bmp.getPixel(2, 2))
        var drawnPixels = 0
        for (y in 20 until bmp.height - 20 step 4) {
            for (x in 20 until bmp.width - 20 step 4) {
                val px = bmp.getPixel(x, y)
                if (px != AndroidColor.WHITE && px != 0xFFE6ECEB.toInt()) {
                    drawnPixels++
                }
            }
        }
        assertTrue("Large plan thumbnail must render visible drawn geometry, got $drawnPixels pixels", drawnPixels > 50)

        // Second call hits RAM cache immediately (returns identical Bitmap instance)
        val cachedBmp = PlanThumbnailCache.getOrRender(context, largePlan, 320, 240)
        assertTrue("Expected RAM cache hit returning exact cached Bitmap", cachedBmp === bmp)

        // Disk PNG cache file exists for offline reuse
        val cacheDir = File(context.cacheDir, "plan_thumbnails")
        val diskFiles = cacheDir.listFiles()?.filter { it.name.startsWith("large-campus_") }.orEmpty()
        assertEquals("Expected 1 cached PNG on disk for large-campus", 1, diskFiles.size)
        assertTrue(diskFiles.first().length() > 100L)

        // Verify empty plan UI shows "Empty plan" placeholder
        val vm = createHomeVm("empty_check")
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = vm,
                    onOpenProject = {},
                    onOpenShare = {},
                    onOpenSettings = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("empty_project_thumbnail_prompt_${emptyPlan.id}", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Empty plan", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun checkup3_editingPlanAndSharedUserSync_updateThumbnailAutomatically(): Unit = runBlocking {
        // 1. Save initial plan -> generate & cache thumbnail v1
        val v1 = buildSampleRoomPlan("live-plan", "Live Home", wallColor = ArchitecturalPalette.WALL_SLATE)
        repository.saveProject(v1)
        val fp1 = PlanThumbnailRenderer.computeFingerprint(v1)
        val bmp1 = PlanThumbnailCache.getOrRender(context, v1, 256, 192)
        assertNotNull(bmp1)

        // 2. Edit plan (recolour walls crimson + add bedroom furniture) and save -> returns to list
        val crimson = 0xFFDC2626L
        val v2 = v1.copy(
            walls = v1.walls.map { it.copy(colorArgb = crimson) },
            furniture = v1.furniture + FurnitureItem(
                id = "new_bed",
                category = FurnitureCategory.BED,
                centerMm = PointMm(1200.0, 2000.0),
                colorArgb = crimson
            )
        )
        val savedV2 = repository.saveProject(v2)
        val fp2 = PlanThumbnailRenderer.computeFingerprint(savedV2)
        assertNotEquals("Editing plan must produce a new thumbnail fingerprint", fp1, fp2)

        val bmp2 = PlanThumbnailCache.getOrRender(context, savedV2, 256, 192)
        assertFalse("Updated thumbnail must be a fresh Bitmap", bmp1 === bmp2)
        // Verify stale v1 disk file was pruned and only v2 remains
        val dir = File(context.cacheDir, "plan_thumbnails")
        val filesAfterEdit = dir.listFiles()?.filter { it.name.startsWith("live-plan_") }.orEmpty()
        assertEquals("Stale thumbnail file should be pruned on update", 1, filesAfterEdit.size)
        assertTrue(filesAfterEdit.first().name.contains(fp2))

        // 3. Simulate a shared user syncing a board background change into Room
        val syncedV3 = savedV2.copy(
            updatedAt = savedV2.updatedAt + 5000L,
            settings = savedV2.settings.copy(
                boardBackgroundPreset = BoardBackgroundPreset.BLUEPRINT,
                boardBackgroundColorArgb = BoardBackgroundPreset.BLUEPRINT.defaultColorArgb
            )
        )
        val json = moshi.adapter(Project::class.java).toJson(syncedV3)
        db.projectDao().upsertProject(
            ProjectEntity(
                id = syncedV3.id,
                name = syncedV3.name,
                createdAt = syncedV3.createdAt,
                updatedAt = syncedV3.updatedAt,
                payloadJson = json
            )
        )

        val observedFromRepo = repository.getProject("live-plan")!!
        val fp3 = PlanThumbnailRenderer.computeFingerprint(observedFromRepo)
        assertNotEquals("Shared user synced change must update thumbnail fingerprint", fp2, fp3)
        val bmp3 = PlanThumbnailCache.getOrRender(context, observedFromRepo, 256, 192)
        assertEquals("Synced blueprint background must appear in refreshed thumbnail", 0xFF0A2A54.toInt(), bmp3.getPixel(2, 2))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun checkup4_sharedPlanIcon_andOfflineDiskCacheReload(): Unit = runBlocking {
        val privatePlan = buildSampleRoomPlan("priv-1", "Private Flat", updatedAt = 2000L, sharedEmail = null)
        val sharedPlan = buildSampleRoomPlan("sh-1", "Shared Studio", updatedAt = 3000L, sharedEmail = "partner@example.com")
        repository.saveProject(privatePlan)
        repository.saveProject(sharedPlan)

        assertFalse(privatePlan.isSharedPlan("owner-1"))
        assertTrue(sharedPlan.isSharedPlan("owner-1"))

        // Render and write to disk cache, then evict RAM cache only to simulate offline cold restart
        val original = PlanThumbnailCache.getOrRender(context, sharedPlan, 256, 192)
        assertNotNull(original)
        // Evict RAM only (context = null keeps disk files!)
        PlanThumbnailCache.clearAll(context = null)
        val reloadedOffline = PlanThumbnailCache.getOrRender(context, sharedPlan, 256, 192)
        assertNotNull("Offline thumbnail must decode cleanly from disk cache", reloadedOffline)
        assertEquals(original.width, reloadedOffline.width)
        assertEquals(original.height, reloadedOffline.height)

        val vm = createHomeVm("shared_offline")
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = vm,
                    onOpenProject = {},
                    onOpenShare = {},
                    onOpenSettings = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_sh-1").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("plan_shared_icon_sh-1", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            "Private plan must not display shared icon",
            composeRule.onAllNodesWithTag("plan_shared_icon_priv-1", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun checkup5_darkAndColouredBoardBackgrounds_inRealThumbnails() {
        val cases = listOf(
            BoardBackgroundPreset.WHITE to 0xFFFFFFFFL,
            BoardBackgroundPreset.CREAM to 0xFFFAF6EEL,
            BoardBackgroundPreset.LIGHT_GREY to 0xFFECEFF1L,
            BoardBackgroundPreset.MINT to 0xFFEFF7F5L,
            BoardBackgroundPreset.DARK to 0xFF121B1AL,
            BoardBackgroundPreset.BLUEPRINT to 0xFF0A2A54L,
            BoardBackgroundPreset.CUSTOM to 0xFF2B193DL
        )

        for ((preset, expectedBg) in cases) {
            val plan = buildSampleRoomPlan(
                id = "bg_${preset.name}",
                name = "${preset.displayName} Plan",
                preset = preset,
                customBgArgb = expectedBg,
                wallColor = ArchitecturalPalette.WALL_SLATE
            )
            val bmp = PlanThumbnailRenderer.renderBitmap(plan, 256, 192)
            assertEquals("Corner pixel on ${preset.displayName} must match board background", expectedBg.toInt(), bmp.getPixel(2, 2))

            // On Blueprint & Dark boards, default WALL_SLATE must adapt to light ink so walls stay crisp
            if (preset == BoardBackgroundPreset.BLUEPRINT || preset == BoardBackgroundPreset.DARK) {
                var foundBrightWallPixel = false
                for (y in 12 until bmp.height - 12 step 2) {
                    for (x in 12 until bmp.width - 12 step 2) {
                        val px = bmp.getPixel(x, y)
                        val r = AndroidColor.red(px)
                        val g = AndroidColor.green(px)
                        val b = AndroidColor.blue(px)
                        if (r > 210 && g > 210 && b > 210) {
                            foundBrightWallPixel = true
                            break
                        }
                    }
                    if (foundBrightWallPixel) break
                }
                assertTrue("Expected bright adaptive wall strokes on ${preset.displayName}", foundBrightWallPixel)
            }
            bmp.recycle()
        }
    }

    @Test
    fun checkup6_menuActionsInBothViews_deleteConfirmation_searchAndSort(): Unit = runBlocking {
        val zeta = buildSampleRoomPlan("p_zeta", "Zeta Attic", createdAt = 1000L, updatedAt = 5000L)
        val alpha = buildSampleRoomPlan("p_alpha", "Alpha Garden", createdAt = 2000L, updatedAt = 2000L)
        val mid = buildSampleRoomPlan("p_mid", "Midtown Loft", createdAt = 3000L, updatedAt = 4000L)
        insertWithExactTimestamps(zeta)
        insertWithExactTimestamps(alpha)
        insertWithExactTimestamps(mid)

        var openedId: String? = null
        var sharedId: String? = null
        val vm = createHomeVm("actions_sort")

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                HomeScreen(
                    viewModel = vm,
                    onOpenProject = { openedId = it },
                    onOpenShare = { sharedId = it },
                    onOpenSettings = {},
                    onSignOut = {}
                )
            }
        }
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_card_p_zeta").fetchSemanticsNodes().isNotEmpty()
        }

        // 1. Verify sort order: Last edited (default) -> Zeta, Midtown, Alpha
        assertEquals(listOf("p_zeta", "p_mid", "p_alpha"), vm.filteredMyProjects.value.map { it.id })

        // Sort by Name -> Alpha, Midtown, Zeta
        composeRule.onNodeWithTag("plans_sort_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sort_option_name").performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.filteredMyProjects.value.map { it.id } == listOf("p_alpha", "p_mid", "p_zeta")
        }

        // Sort by Date created -> Midtown (3000), Alpha (2000), Zeta (1000)
        composeRule.onNodeWithTag("plans_sort_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sort_option_date_created").performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.filteredMyProjects.value.map { it.id } == listOf("p_mid", "p_alpha", "p_zeta")
        }

        // 2. Search by name -> only "Midtown Loft" matches
        composeRule.onNodeWithTag("plans_search_input").performTextInput("Midtown")
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.filteredMyProjects.value.map { it.id } == listOf("p_mid")
        }
        // Clear search
        composeRule.onNodeWithTag("plans_search_clear_button").performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.filteredMyProjects.value.size == 3
        }

        // 3. Verify ⋮ menu actions in Grid view (Open, Rename, Duplicate, Share, Export, Delete)
        composeRule.onNodeWithTag("project_menu_p_alpha").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_action_open_p_alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_action_rename_p_alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_action_duplicate_p_alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_action_share_p_alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_action_export_p_alpha").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_action_delete_p_alpha").assertIsDisplayed()
        // Tap Open from menu
        composeRule.onNodeWithTag("menu_action_open_p_alpha").performClick()
        composeRule.waitForIdle()
        assertEquals("p_alpha", openedId)

        // 4. Switch to List view, verify identical menu actions, test Share + Delete with confirmation
        composeRule.onNodeWithTag("toggle_view_mode_button").performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("project_row_p_zeta").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("project_menu_p_zeta").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_action_share_p_zeta").performClick()
        composeRule.waitForIdle()
        assertEquals("p_zeta", sharedId)

        // Delete with confirmation dialog
        composeRule.onNodeWithTag("project_menu_p_zeta").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("menu_action_delete_p_zeta").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delete_plan_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_delete_plan_button").performClick()
        composeRule.waitUntil(3000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.myProjects.value.none { it.id == "p_zeta" }
        }
        assertTrue("Deleted plan must move to Trash after confirmation", vm.trashedProjects.value.any { it.project.id == "p_zeta" })
    }
}
