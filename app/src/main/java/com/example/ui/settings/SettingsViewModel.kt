package com.example.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.model.HandednessMode
import com.example.model.ProjectSettings
import com.example.model.SPenBarrelAction
import com.example.model.SPenDoubleTapAction
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val prefsRepository: AppPreferencesRepository
) : ViewModel() {

    val defaultSettings: StateFlow<ProjectSettings> = prefsRepository.defaultProjectSettings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ProjectSettings()
        )

    val themeMode: StateFlow<ThemeMode> = prefsRepository.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ThemeMode.SYSTEM
        )

    val sPenBarrelAction: StateFlow<SPenBarrelAction> = prefsRepository.sPenBarrelAction
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SPenBarrelAction.TOGGLE_PAN_DRAW
        )

    val sPenDoubleTapAction: StateFlow<SPenDoubleTapAction> = prefsRepository.sPenDoubleTapAction
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = SPenDoubleTapAction.SWITCH_LAST_TOOL
        )

    val hapticsEnabled: StateFlow<Boolean> = prefsRepository.hapticsEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val oneHandedMode: StateFlow<Boolean> = prefsRepository.oneHandedMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val handednessMode: StateFlow<HandednessMode> = prefsRepository.handednessMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = HandednessMode.RIGHT
        )

    fun updateDefaultSettings(transform: (ProjectSettings) -> ProjectSettings) {
        val next = transform(defaultSettings.value)
        viewModelScope.launch {
            prefsRepository.setDefaultProjectSettings(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepository.setThemeMode(mode)
        }
    }

    fun setSPenBarrelAction(action: SPenBarrelAction) {
        viewModelScope.launch {
            prefsRepository.setSPenBarrelAction(action)
        }
    }

    fun setSPenDoubleTapAction(action: SPenDoubleTapAction) {
        viewModelScope.launch {
            prefsRepository.setSPenDoubleTapAction(action)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setHapticsEnabled(enabled)
        }
    }

    fun setOneHandedMode(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepository.setOneHandedMode(enabled)
        }
    }

    fun setHandednessMode(mode: HandednessMode) {
        viewModelScope.launch {
            prefsRepository.setHandednessMode(mode)
        }
    }

    class Factory(
        private val prefsRepository: AppPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(prefsRepository) as T
        }
    }
}
