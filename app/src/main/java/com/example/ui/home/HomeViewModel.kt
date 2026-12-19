package com.example.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.model.AuthUserInfo
import com.example.model.PlansSortOrder
import com.example.model.PlansViewMode
import com.example.model.Project
import com.example.model.SyncIndicatorState
import com.example.model.ThemeMode
import com.example.model.TrashedProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val projectRepository: ProjectRepository,
    private val prefsRepository: AppPreferencesRepository
) : ViewModel() {

    val projects: StateFlow<List<Project>> = projectRepository.projects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val trashedProjects: StateFlow<List<TrashedProject>> = projectRepository.trashedProjects
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val activeUser: StateFlow<AuthUserInfo?> = projectRepository.activeUser

    val syncStatus: StateFlow<SyncIndicatorState> = projectRepository.syncStatus
    val lastSyncError: StateFlow<String?> = projectRepository.lastSyncError
    val conflictNotice: StateFlow<String?> = projectRepository.conflictNotice

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val viewMode: StateFlow<PlansViewMode> = prefsRepository.plansViewMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = PlansViewMode.GRID
        )

    val sortOrder: StateFlow<PlansSortOrder> = prefsRepository.plansSortOrder
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = PlansSortOrder.LAST_EDITED
        )

    val myProjects: StateFlow<List<Project>> = combine(
        projectRepository.projects,
        projectRepository.activeUser
    ) { all, user ->
        if (user == null) all
        else all.filter { it.isLocalOnly || it.isOwnedBy(user.uid) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val sharedProjects: StateFlow<List<Project>> = combine(
        projectRepository.projects,
        projectRepository.activeUser
    ) { all, user ->
        if (user == null) emptyList()
        else all.filter { !it.isLocalOnly && !it.isOwnedBy(user.uid) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val filteredMyProjects: StateFlow<List<Project>> = combine(
        myProjects,
        _searchQuery,
        sortOrder
    ) { list, query, sort ->
        applySearchAndSort(list, query, sort)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val filteredSharedProjects: StateFlow<List<Project>> = combine(
        sharedProjects,
        _searchQuery,
        sortOrder
    ) { list, query, sort ->
        applySearchAndSort(list, query, sort)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val themeMode: StateFlow<ThemeMode> = prefsRepository.themeMode
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ThemeMode.SYSTEM
        )

    val hapticsEnabled: StateFlow<Boolean> = prefsRepository.hapticsEnabled
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun toggleViewMode() {
        val next = if (viewMode.value == PlansViewMode.GRID) PlansViewMode.LIST else PlansViewMode.GRID
        setViewMode(next)
    }

    fun setViewMode(mode: PlansViewMode) {
        viewModelScope.launch {
            prefsRepository.setPlansViewMode(mode)
        }
    }

    fun setSortOrder(order: PlansSortOrder) {
        viewModelScope.launch {
            prefsRepository.setPlansSortOrder(order)
        }
    }

    fun createProject(name: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val defaults = prefsRepository.defaultProjectSettings.first()
            val created = projectRepository.createProject(name, initialSettings = defaults)
            onCreated(created.id)
        }
    }

    fun renameProject(projectId: String, newName: String) {
        viewModelScope.launch {
            projectRepository.renameProject(projectId, newName)
        }
    }

    fun duplicateProject(projectId: String) {
        viewModelScope.launch {
            projectRepository.duplicateProject(projectId)
        }
    }

    fun moveToTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.moveProjectToTrash(projectId)
        }
    }

    fun restoreFromTrash(projectId: String) {
        viewModelScope.launch {
            projectRepository.restoreProjectFromTrash(projectId)
        }
    }

    fun permanentlyDelete(projectId: String) {
        viewModelScope.launch {
            projectRepository.permanentlyDeleteProject(projectId)
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            projectRepository.emptyTrash()
        }
    }

    fun triggerSync() {
        projectRepository.triggerSync()
    }

    fun consumeConflictNotice() {
        projectRepository.consumeConflictNotice()
    }

    fun cycleThemeMode() {
        val next = when (themeMode.value) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        viewModelScope.launch {
            prefsRepository.setThemeMode(next)
        }
    }

    private fun applySearchAndSort(
        list: List<Project>,
        query: String,
        sort: PlansSortOrder
    ): List<Project> {
        val q = query.trim()
        val filtered = if (q.isEmpty()) {
            list
        } else {
            list.filter { it.name.contains(q, ignoreCase = true) }
        }
        return when (sort) {
            PlansSortOrder.LAST_EDITED -> filtered.sortedWith(
                compareByDescending<Project> { it.updatedAt }.thenBy { it.name.lowercase() }
            )
            PlansSortOrder.NAME -> filtered.sortedWith(
                compareBy<Project> { it.name.lowercase() }.thenByDescending { it.updatedAt }
            )
            PlansSortOrder.DATE_CREATED -> filtered.sortedWith(
                compareByDescending<Project> { it.createdAt }.thenBy { it.name.lowercase() }
            )
        }
    }

    class Factory(
        private val projectRepository: ProjectRepository,
        private val prefsRepository: AppPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HomeViewModel(projectRepository, prefsRepository) as T
        }
    }
}
