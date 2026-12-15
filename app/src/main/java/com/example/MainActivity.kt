package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.AppPreferencesRepository
import com.example.data.ProjectRepository
import com.example.data.firebase.GoogleAuthManager
import com.example.data.firebase.toAuthUserInfo
import com.example.data.local.PlanSketchDatabase
import com.example.data.sync.CloudSyncManager
import com.example.model.ThemeMode
import com.example.ui.auth.AuthScreen
import com.example.ui.editor.EditorScreen
import com.example.ui.editor.EditorViewModel
import com.example.ui.home.HomeScreen
import com.example.ui.home.HomeViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.share.ShareScreen
import com.example.ui.splash.SplashScreen
import com.example.ui.theme.PlanSketchTheme
import com.google.firebase.firestore.FirebaseFirestore
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.launch

const val ROUTE_HOME = "home"
const val ROUTE_EDITOR = "editor/{projectId}"
const val ROUTE_SHARE = "share/{projectId}"
const val ROUTE_SETTINGS = "settings"

class MainActivity : ComponentActivity() {
    private lateinit var cloudSyncManager: CloudSyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = PlanSketchDatabase.getInstance(applicationContext)
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val firestoreDatabaseId = getString(R.string.firestore_database_id)
        val firestore = FirebaseFirestore.getInstance(firestoreDatabaseId)
        val authManager = GoogleAuthManager(applicationContext)
        cloudSyncManager = CloudSyncManager(
            context = applicationContext,
            firestore = firestore,
            projectDao = database.projectDao(),
            syncQueueDao = database.syncQueueDao(),
            moshi = moshi
        )
        val projectRepository = ProjectRepository(
            projectDao = database.projectDao(),
            projectVersionDao = database.projectVersionDao(),
            syncManager = cloudSyncManager,
            moshi = moshi
        )
        val prefsRepository = AppPreferencesRepository(applicationContext)

        setContent {
            val themeMode by prefsRepository.themeMode.collectAsStateWithLifecycle(
                initialValue = ThemeMode.SYSTEM
            )
            val isDark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDark
                    controller.isAppearanceLightNavigationBars = !isDark
                }
            }

            val currentUser by authManager.authStateFlow().collectAsStateWithLifecycle(
                initialValue = authManager.currentUser
            )
            val appScope = rememberCoroutineScope()

            LaunchedEffect(Unit) {
                projectRepository.purgeExpiredTrash()
            }

            var showSplash by rememberSaveable { mutableStateOf(true) }

            PlanSketchTheme(themeMode = themeMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (currentUser == null) {
                        AuthScreen(authManager = authManager)
                    } else {
                        val user = currentUser!!
                        LaunchedEffect(user.uid) {
                            cloudSyncManager.startForUser(user.toAuthUserInfo())
                        }
                        key(user.uid) {
                            PlanSketchApp(
                                userUid = user.uid,
                                projectRepository = projectRepository,
                                prefsRepository = prefsRepository,
                                onSignOut = {
                                    appScope.launch {
                                        authManager.signOut {
                                            cloudSyncManager.stopForSignOut()
                                        }
                                    }
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(animationSpec = tween(durationMillis = 240))
                    ) {
                        SplashScreen(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::cloudSyncManager.isInitialized) {
            cloudSyncManager.close()
        }
    }
}

@Composable
private fun PlanSketchApp(
    userUid: String,
    projectRepository: ProjectRepository,
    prefsRepository: AppPreferencesRepository,
    onSignOut: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(route = ROUTE_HOME) {
            val factory = remember(userUid) {
                HomeViewModel.Factory(projectRepository, prefsRepository)
            }
            val homeViewModel: HomeViewModel = viewModel(
                key = "home_$userUid",
                factory = factory
            )
            HomeScreen(
                viewModel = homeViewModel,
                onOpenProject = { projectId ->
                    navController.navigate("editor/$projectId")
                },
                onOpenShare = { projectId ->
                    navController.navigate("share/$projectId")
                },
                onOpenSettings = {
                    navController.navigate(ROUTE_SETTINGS)
                },
                onSignOut = onSignOut
            )
        }

        composable(route = ROUTE_SETTINGS) {
            val factory = remember { SettingsViewModel.Factory(prefsRepository) }
            val settingsViewModel: SettingsViewModel = viewModel(factory = factory)
            val defaultSettings by settingsViewModel.defaultSettings.collectAsStateWithLifecycle()
            val themeMode by settingsViewModel.themeMode.collectAsStateWithLifecycle()
            val sPenBarrelAction by settingsViewModel.sPenBarrelAction.collectAsStateWithLifecycle()
            val sPenDoubleTapAction by settingsViewModel.sPenDoubleTapAction.collectAsStateWithLifecycle()
            val hapticsEnabled by settingsViewModel.hapticsEnabled.collectAsStateWithLifecycle()
            val oneHandedMode by settingsViewModel.oneHandedMode.collectAsStateWithLifecycle()
            val handednessMode by settingsViewModel.handednessMode.collectAsStateWithLifecycle()

            SettingsScreen(
                title = stringResource(R.string.settings_title_defaults),
                subtitle = "Applied automatically to new floor plans",
                settings = defaultSettings,
                themeMode = themeMode,
                isProjectScope = false,
                sPenBarrelAction = sPenBarrelAction,
                sPenDoubleTapAction = sPenDoubleTapAction,
                hapticsEnabled = hapticsEnabled,
                oneHandedMode = oneHandedMode,
                handednessMode = handednessMode,
                onUpdateSettings = settingsViewModel::updateDefaultSettings,
                onSelectThemeMode = settingsViewModel::setThemeMode,
                onSelectSPenBarrelAction = settingsViewModel::setSPenBarrelAction,
                onSelectSPenDoubleTapAction = settingsViewModel::setSPenDoubleTapAction,
                onToggleHaptics = settingsViewModel::setHapticsEnabled,
                onToggleOneHandedMode = settingsViewModel::setOneHandedMode,
                onSelectHandednessMode = settingsViewModel::setHandednessMode,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = ROUTE_SHARE,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
            ShareScreen(
                projectId = projectId,
                repository = projectRepository,
                onBack = { navController.popBackStack() }
            )
        }

        composable(
            route = ROUTE_EDITOR,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
            val factory = remember(userUid, projectId) {
                EditorViewModel.Factory(projectId, projectRepository, prefsRepository)
            }
            val editorViewModel: EditorViewModel = viewModel(
                key = "editor_${userUid}_$projectId",
                factory = factory
            )
            EditorScreen(
                viewModel = editorViewModel,
                onOpenShare = {
                    navController.navigate("share/$projectId")
                },
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
