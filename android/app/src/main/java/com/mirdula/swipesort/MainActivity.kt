package com.mirdula.swipesort

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mirdula.swipesort.di.AppContainer
import com.mirdula.swipesort.ui.permission.MediaAccess
import com.mirdula.swipesort.ui.permission.MediaPermissions
import com.mirdula.swipesort.ui.permission.PermissionScreen
import com.mirdula.swipesort.ui.settings.SettingsScreen
import com.mirdula.swipesort.ui.swipe.SwipeScreen
import com.mirdula.swipesort.ui.swipe.SwipeViewModel
import com.mirdula.swipesort.ui.theme.SwipeSortTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as SwipeSortApp).container
        setContent {
            SwipeSortTheme {
                SwipeSortRoot(container)
            }
        }
    }
}

private object Routes {
    const val SWIPE = "swipe"
    const val SETTINGS = "settings"
}

@Composable
private fun SwipeSortRoot(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var access by remember { mutableStateOf(MediaPermissions.check(context)) }
    // Bumped when access may have changed so the gallery is reloaded (e.g. the user picked other photos).
    var accessVersion by remember { mutableIntStateOf(0) }
    val asked by container.settingsStore.permissionAsked.collectAsStateWithLifecycle(initialValue = false)
    val hapticsEnabled by container.settingsStore.hapticsEnabled.collectAsStateWithLifecycle(initialValue = true)

    fun recheck() {
        access = MediaPermissions.check(context)
        accessVersion++
    }

    // The user may change the permission in the phone's Settings while the app is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { recheck() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        scope.launch { container.settingsStore.setPermissionAsked() }
        recheck()
    }
    val requestAccess = { permissionLauncher.launch(MediaPermissions.toRequest()) }

    if (access == MediaAccess.NONE) {
        PermissionScreen(
            denied = asked,
            onAllow = requestAccess,
            onOpenSettings = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null),
                    ),
                )
            },
        )
        return
    }

    // Once per launch (full access only): forget kept/queued photos that no longer exist.
    LaunchedEffect(access) {
        if (access == MediaAccess.FULL) container.mediaRepository.pruneMissing()
    }

    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.SWIPE) {
        composable(Routes.SWIPE) {
            val viewModel: SwipeViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        SwipeViewModel(
                            source = container.mediaRepository,
                            reviewedDao = container.database.reviewedDao(),
                            pendingDao = container.database.pendingDao(),
                            createdAlbumDao = container.database.createdAlbumDao(),
                            recentAlbums = container.settingsStore,
                        )
                    }
                },
            )
            // Reload when access changes and when coming back from Settings.
            LaunchedEffect(accessVersion) { viewModel.refresh() }
            val state by viewModel.state.collectAsStateWithLifecycle()
            SwipeScreen(
                state = state,
                events = viewModel.events,
                limitedAccess = access == MediaAccess.LIMITED,
                hapticsEnabled = hapticsEnabled,
                onAction = viewModel::act,
                onUndo = viewModel::undo,
                onOpenAlbumPicker = viewModel::openAlbumPicker,
                onDismissAlbumPicker = viewModel::dismissAlbumPicker,
                albumForNewName = viewModel::albumForNewName,
                onChangeAccess = requestAccess,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onResetReviewed = { container.database.reviewedDao().clear() },
            )
        }
    }
}
