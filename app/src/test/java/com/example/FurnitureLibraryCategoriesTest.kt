package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import com.example.model.FurnitureCategory
import com.example.model.FurnitureItem
import com.example.model.FurnitureLibraryTab
import com.example.model.PointMm
import com.example.model.Project
import com.example.model.ThemeMode
import com.example.model.Wall
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class FurnitureLibraryCategoriesTest {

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
                    .setProjectId("plansketch-furn-test")
                    .build()
            )
        }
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
            prefsRepository.setHintsDismissed(true)
            prefsRepository.setFurnitureLibraryTab(FurnitureLibraryTab.BEDROOM)
        }
        viewModelStore = ViewModelStore()
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        syncManager.close()
        db.close()
    }

    private fun createEditorVm(projectId: String, keySuffix: String = ""): EditorViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return EditorViewModel(projectId, repository, prefsRepository) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)["vm_${projectId}_$keySuffix", EditorViewModel::class.java]
    }

    private suspend fun awaitVmLoaded(vm: EditorViewModel) {
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.project == null) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    @Test
    fun openEachFurnitureCategoryTabVerifyExclusiveItemsPlaceOneFromEachAndRememberLastTab(): Unit = runBlocking {
        val project = Project(
            id = "furn-tabs-plan",
            name = "Category Test Plan",
            walls = listOf(
                Wall(id = "w1", startMm = PointMm(0.0, 0.0), endMm = PointMm(5000.0, 0.0)),
                Wall(id = "w2", startMm = PointMm(5000.0, 0.0), endMm = PointMm(5000.0, 4000.0))
            )
        )
        repository.saveProject(project)
        val vm = createEditorVm(project.id, "first")
        awaitVmLoaded(vm)

        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(411.dp, 891.dp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val expectedByTab: List<Triple<FurnitureLibraryTab, List<FurnitureCategory>, FurnitureCategory>> = listOf(
            Triple(
                FurnitureLibraryTab.BEDROOM,
                listOf(FurnitureCategory.BED, FurnitureCategory.WARDROBE),
                FurnitureCategory.BED
            ),
            Triple(
                FurnitureLibraryTab.LIVING,
                listOf(FurnitureCategory.SOFA),
                FurnitureCategory.SOFA
            ),
            Triple(
                FurnitureLibraryTab.KITCHEN,
                listOf(FurnitureCategory.KITCHEN_UNIT, FurnitureCategory.WALL_CABINET, FurnitureCategory.SINK),
                FurnitureCategory.KITCHEN_UNIT
            ),
            Triple(
                FurnitureLibraryTab.DINING,
                listOf(FurnitureCategory.DINING_TABLE, FurnitureCategory.CHAIR),
                FurnitureCategory.DINING_TABLE
            ),
            Triple(
                FurnitureLibraryTab.BATHROOM,
                listOf(FurnitureCategory.TOILET, FurnitureCategory.BATH, FurnitureCategory.SINK),
                FurnitureCategory.BATH
            )
        )

        val placedCategories = mutableListOf<FurnitureCategory>()

        for ((tab, expectedItems, itemToPlace) in expectedByTab) {
            vm.setShowFurnitureLibrary(true)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("furniture_library_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("furniture_category_tabs").assertIsDisplayed()

            // Tap this category tab
            composeRule.onNodeWithTag("furniture_tab_${tab.name.lowercase()}")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("furniture_tab_${tab.name.lowercase()}").assertIsSelected()

            // Verify ONLY this category's items are shown
            for (cat in FurnitureCategory.entries) {
                val itemTag = "furniture_item_${cat.name.lowercase()}"
                if (cat in expectedItems) {
                    composeRule.onNodeWithTag(itemTag).performScrollTo().assertIsDisplayed()
                } else {
                    composeRule.onNodeWithTag(itemTag).assertDoesNotExist()
                }
            }

            // Place one item from this category tab
            val countBefore = vm.uiState.value.project!!.furniture.size
            composeRule.onNodeWithTag("furniture_item_${itemToPlace.name.lowercase()}")
                .performScrollTo()
                .performClick()
            composeRule.waitForIdle()

            val furnitureNow = vm.uiState.value.project!!.furniture
            assertEquals("Placing $itemToPlace from $tab must add 1 item", countBefore + 1, furnitureNow.size)
            assertEquals(itemToPlace, furnitureNow.last().category)
            placedCategories.add(furnitureNow.last().category)
        }

        assertEquals(
            listOf(
                FurnitureCategory.BED,
                FurnitureCategory.SOFA,
                FurnitureCategory.KITCHEN_UNIT,
                FurnitureCategory.DINING_TABLE,
                FurnitureCategory.BATH
            ),
            placedCategories
        )

        // Last tab used was BATHROOM — verify it is remembered on reopen AND persisted in DataStore
        vm.setShowFurnitureLibrary(true)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("furniture_tab_bathroom").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("furniture_item_toilet").assertIsDisplayed()
        composeRule.onNodeWithTag("furniture_item_bath").assertIsDisplayed()
        composeRule.onNodeWithTag("furniture_item_sink").assertIsDisplayed()
        composeRule.onNodeWithTag("furniture_item_bed").assertDoesNotExist()

        withTimeout(3_000L) {
            while (prefsRepository.furnitureLibraryTab.first() != FurnitureLibraryTab.BATHROOM) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }

        // Simulate opening another editor session -> still remembers BATHROOM tab
        val vmReopened = createEditorVm(project.id, "reopened")
        awaitVmLoaded(vmReopened)
        withTimeout(3_000L) {
            while (vmReopened.uiState.value.selectedFurnitureTab != FurnitureLibraryTab.BATHROOM) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
        assertEquals(FurnitureLibraryTab.BATHROOM, vmReopened.uiState.value.selectedFurnitureTab)

        // Drain any in-flight autosave before tearDown closes the in-memory Room DB
        withTimeout(5_000L) {
            while (vm.uiState.value.saveStatus != com.example.ui.editor.SaveStatus.SAVED) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
        }
    }

    @Test
    fun oldSavedPlanWithExistingFurnitureOpensUnchangedAndRendersCorrectly(): Unit = runBlocking {
        // Build a legacy saved project containing all 8 existing FurnitureCategory items
        // with custom names, positions, dimensions, rotations, colors, and lock flags.
        val legacyFurniture = listOf(
            FurnitureItem(id = "old_bed", category = FurnitureCategory.BED, name = "Master Bed", centerMm = PointMm(1200.0, 1400.0), widthMm = 1800.0, depthMm = 2100.0, rotationDeg = 90f, colorArgb = 0xFF334455, isLocked = true),
            FurnitureItem(id = "old_wardrobe", category = FurnitureCategory.WARDROBE, name = "Closet", centerMm = PointMm(400.0, 600.0), widthMm = 1600.0, depthMm = 650.0, rotationDeg = 0f),
            FurnitureItem(id = "old_sofa", category = FurnitureCategory.SOFA, name = "Sectional", centerMm = PointMm(3000.0, 1500.0), widthMm = 2400.0, depthMm = 1000.0, rotationDeg = 180f),
            FurnitureItem(id = "old_table", category = FurnitureCategory.DINING_TABLE, name = "Oak Table", centerMm = PointMm(3000.0, 3000.0), widthMm = 1800.0, depthMm = 950.0, rotationDeg = 45f),
            FurnitureItem(id = "old_kitchen", category = FurnitureCategory.KITCHEN_UNIT, name = "Counter", centerMm = PointMm(1000.0, 3600.0), widthMm = 2000.0, depthMm = 600.0),
            FurnitureItem(id = "old_toilet", category = FurnitureCategory.TOILET, name = "WC", centerMm = PointMm(4600.0, 600.0)),
            FurnitureItem(id = "old_bath", category = FurnitureCategory.BATH, name = "Tub", centerMm = PointMm(4400.0, 1600.0)),
            FurnitureItem(id = "old_sink", category = FurnitureCategory.SINK, name = "Kitchen Sink", centerMm = PointMm(1600.0, 3600.0))
        )
        val legacyProject = Project(
            id = "legacy-saved-plan",
            name = "Saved Apartment 2025",
            walls = listOf(
                Wall(id = "lw1", startMm = PointMm(0.0, 0.0), endMm = PointMm(5200.0, 0.0)),
                Wall(id = "lw2", startMm = PointMm(5200.0, 0.0), endMm = PointMm(5200.0, 4200.0)),
                Wall(id = "lw3", startMm = PointMm(5200.0, 4200.0), endMm = PointMm(0.0, 4200.0)),
                Wall(id = "lw4", startMm = PointMm(0.0, 4200.0), endMm = PointMm(0.0, 0.0))
            ),
            furniture = legacyFurniture
        )

        // Write raw JSON directly into Room (exactly as an existing pre-update saved plan exists on disk)
        val projectJson = moshi.adapter(Project::class.java).toJson(legacyProject)
        db.projectDao().upsertProject(
            ProjectEntity(
                id = legacyProject.id,
                name = legacyProject.name,
                createdAt = legacyProject.createdAt,
                updatedAt = legacyProject.updatedAt,
                payloadJson = projectJson
            )
        )

        val vm = createEditorVm(legacyProject.id, "legacy")
        awaitVmLoaded(vm)

        val loaded = vm.uiState.value.project!!
        assertEquals(legacyFurniture.size, loaded.furniture.size)
        for (orig in legacyFurniture) {
            val found = loaded.furniture.first { it.id == orig.id }
            assertEquals(orig.category, found.category)
            assertEquals(orig.name, found.name)
            assertEquals(orig.centerMm, found.centerMm)
            assertEquals(orig.widthMm, found.widthMm, 0.01)
            assertEquals(orig.depthMm, found.depthMm, 0.01)
            assertEquals(orig.rotationDeg, found.rotationDeg, 0.01f)
            assertEquals(orig.colorArgb, found.colorArgb)
            assertEquals(orig.isLocked, found.isLocked)
        }

        // Open in full EditorScreen UI and verify it renders cleanly without modifying existing furniture
        composeRule.setContent {
            PlanSketchTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(411.dp, 891.dp)) {
                    EditorScreen(
                        viewModel = vm,
                        onOpenShare = {},
                        onNavigateBack = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floor_plan_canvas").assertIsDisplayed()
        assertTrue(vm.uiState.value.project!!.furniture.map { it.id } == legacyFurniture.map { it.id })
    }
}
