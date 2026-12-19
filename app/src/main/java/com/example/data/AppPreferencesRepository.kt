package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.FurnitureLibraryTab
import com.example.model.HandednessMode
import com.example.model.PlansSortOrder
import com.example.model.PlansViewMode
import com.example.model.ProjectSettings
import com.example.model.ThemeMode
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.planSketchPrefs: DataStore<Preferences> by preferencesDataStore(name = "plansketch_prefs")

class AppPreferencesRepository(
    private val context: Context,
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
) {
    private val settingsAdapter = moshi.adapter(ProjectSettings::class.java)

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HINTS_DISMISSED = booleanPreferencesKey("hints_dismissed")
        val DEFAULT_PROJECT_SETTINGS_JSON = stringPreferencesKey("default_project_settings_json")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val ONE_HANDED_MODE = booleanPreferencesKey("one_handed_mode")
        val HANDEDNESS_MODE = stringPreferencesKey("handedness_mode")
        val FURNITURE_LIBRARY_TAB = stringPreferencesKey("furniture_library_tab")
        val RECENT_COLORS = stringPreferencesKey("recent_colors_csv")
        val PLANS_VIEW_MODE = stringPreferencesKey("plans_view_mode")
        val PLANS_SORT_ORDER = stringPreferencesKey("plans_sort_order")
        val IS_GUEST_MODE = booleanPreferencesKey("is_guest_mode")
    }

    val isGuestMode: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.IS_GUEST_MODE] ?: false
    }

    val themeMode: Flow<ThemeMode> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

    val hintsDismissed: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.HINTS_DISMISSED] ?: false
    }

    val hapticsEnabled: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.HAPTICS_ENABLED] ?: true
    }

    val oneHandedMode: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.ONE_HANDED_MODE] ?: true
    }

    val handednessMode: Flow<HandednessMode> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.HANDEDNESS_MODE] ?: HandednessMode.RIGHT.name
        runCatching { HandednessMode.valueOf(raw) }.getOrDefault(HandednessMode.RIGHT)
    }

    val furnitureLibraryTab: Flow<FurnitureLibraryTab> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.FURNITURE_LIBRARY_TAB] ?: FurnitureLibraryTab.BEDROOM.name
        runCatching { FurnitureLibraryTab.valueOf(raw) }.getOrDefault(FurnitureLibraryTab.BEDROOM)
    }

    val recentColors: Flow<List<Long>> = context.planSketchPrefs.data.map { prefs ->
        val csv = prefs[Keys.RECENT_COLORS].orEmpty()
        if (csv.isBlank()) emptyList()
        else csv.split(",")
            .mapNotNull { token -> token.trim().toLongOrNull(16) }
            .distinct()
            .take(8)
    }

    val plansViewMode: Flow<PlansViewMode> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.PLANS_VIEW_MODE] ?: PlansViewMode.GRID.name
        runCatching { PlansViewMode.valueOf(raw) }.getOrDefault(PlansViewMode.GRID)
    }

    val plansSortOrder: Flow<PlansSortOrder> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.PLANS_SORT_ORDER] ?: PlansSortOrder.LAST_EDITED.name
        runCatching { PlansSortOrder.valueOf(raw) }.getOrDefault(PlansSortOrder.LAST_EDITED)
    }

    /**
     * Global default settings applied automatically to newly created projects.
     */
    val defaultProjectSettings: Flow<ProjectSettings> = context.planSketchPrefs.data.map { prefs ->
        val json = prefs[Keys.DEFAULT_PROJECT_SETTINGS_JSON]
        if (json.isNullOrBlank()) {
            ProjectSettings()
        } else {
            runCatching { settingsAdapter.fromJson(json) }.getOrNull() ?: ProjectSettings()
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.planSketchPrefs.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setHintsDismissed(dismissed: Boolean) {
        context.planSketchPrefs.edit { it[Keys.HINTS_DISMISSED] = dismissed }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.planSketchPrefs.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setOneHandedMode(enabled: Boolean) {
        context.planSketchPrefs.edit { it[Keys.ONE_HANDED_MODE] = enabled }
    }

    suspend fun setHandednessMode(mode: HandednessMode) {
        context.planSketchPrefs.edit { it[Keys.HANDEDNESS_MODE] = mode.name }
    }

    suspend fun setDefaultProjectSettings(settings: ProjectSettings) {
        val json = settingsAdapter.toJson(settings)
        context.planSketchPrefs.edit { it[Keys.DEFAULT_PROJECT_SETTINGS_JSON] = json }
    }

    suspend fun setFurnitureLibraryTab(tab: FurnitureLibraryTab) {
        context.planSketchPrefs.edit { it[Keys.FURNITURE_LIBRARY_TAB] = tab.name }
    }

    suspend fun addRecentColor(colorArgb: Long) {
        val opaque = com.example.model.ArchitecturalPalette.opaqueOf(colorArgb)
        context.planSketchPrefs.edit { prefs ->
            val current = prefs[Keys.RECENT_COLORS].orEmpty()
                .split(",")
                .mapNotNull { it.trim().toLongOrNull(16) }
            val updated = (listOf(opaque) + current.filterNot { it == opaque }).take(8)
            prefs[Keys.RECENT_COLORS] = updated.joinToString(",") { it.toString(16) }
        }
    }

    suspend fun setPlansViewMode(mode: PlansViewMode) {
        context.planSketchPrefs.edit { it[Keys.PLANS_VIEW_MODE] = mode.name }
    }

    suspend fun setPlansSortOrder(order: PlansSortOrder) {
        context.planSketchPrefs.edit { it[Keys.PLANS_SORT_ORDER] = order.name }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.planSketchPrefs.edit { it[Keys.IS_GUEST_MODE] = enabled }
    }
}
