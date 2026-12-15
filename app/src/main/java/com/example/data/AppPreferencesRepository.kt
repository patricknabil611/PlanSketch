package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.HandednessMode
import com.example.model.ProjectSettings
import com.example.model.SPenBarrelAction
import com.example.model.SPenDoubleTapAction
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
        val SPEN_ONLY_MODE = booleanPreferencesKey("spen_only_mode")
        val DEFAULT_PROJECT_SETTINGS_JSON = stringPreferencesKey("default_project_settings_json")
        val SPEN_BARREL_ACTION = stringPreferencesKey("spen_barrel_action")
        val SPEN_DOUBLE_TAP_ACTION = stringPreferencesKey("spen_double_tap_action")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val ONE_HANDED_MODE = booleanPreferencesKey("one_handed_mode")
        val HANDEDNESS_MODE = stringPreferencesKey("handedness_mode")
    }

    val themeMode: Flow<ThemeMode> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name
        runCatching { ThemeMode.valueOf(raw) }.getOrDefault(ThemeMode.SYSTEM)
    }

    val hintsDismissed: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.HINTS_DISMISSED] ?: false
    }

    /**
     * Defaults to true per S25 Ultra S Pen ergonomics:
     * Stylus draws/selects, Finger only pans/zooms. Users can toggle to Touch Draw anytime.
     */
    val sPenOnlyMode: Flow<Boolean> = context.planSketchPrefs.data.map { prefs ->
        prefs[Keys.SPEN_ONLY_MODE] ?: true
    }

    val sPenBarrelAction: Flow<SPenBarrelAction> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.SPEN_BARREL_ACTION] ?: SPenBarrelAction.TOGGLE_PAN_DRAW.name
        runCatching { SPenBarrelAction.valueOf(raw) }.getOrDefault(SPenBarrelAction.TOGGLE_PAN_DRAW)
    }

    val sPenDoubleTapAction: Flow<SPenDoubleTapAction> = context.planSketchPrefs.data.map { prefs ->
        val raw = prefs[Keys.SPEN_DOUBLE_TAP_ACTION] ?: SPenDoubleTapAction.SWITCH_LAST_TOOL.name
        runCatching { SPenDoubleTapAction.valueOf(raw) }.getOrDefault(SPenDoubleTapAction.SWITCH_LAST_TOOL)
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

    suspend fun setSPenOnlyMode(enabled: Boolean) {
        context.planSketchPrefs.edit { it[Keys.SPEN_ONLY_MODE] = enabled }
    }

    suspend fun setSPenBarrelAction(action: SPenBarrelAction) {
        context.planSketchPrefs.edit { it[Keys.SPEN_BARREL_ACTION] = action.name }
    }

    suspend fun setSPenDoubleTapAction(action: SPenDoubleTapAction) {
        context.planSketchPrefs.edit { it[Keys.SPEN_DOUBLE_TAP_ACTION] = action.name }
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
}
