package com.mirdula.swipesort

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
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
import com.mirdula.swipesort.ui.common.BrandLoader
import com.mirdula.swipesort.ui.permission.MediaAccess
import com.mirdula.swipesort.ui.permission.MediaPermissions
import com.mirdula.swipesort.ui.permission.PermissionScreen
import com.mirdula.swipesort.ui.review.ReviewScreen
import com.mirdula.swipesort.ui.review.ReviewViewModel
import com.mirdula.swipesort.ui.settings.SettingsScreen
import com.mirdula.swipesort.ui.swipe.SwipeScreen
import com.mirdula.swipesort.ui.swipe.SwipeViewModel
import com.mirdula.swipesort.ui.theme.DarkBackground
import com.mirdula.swipesort.ui.theme.SwipeSortTheme
import com.mirdula.swipesort.ui.timeline.TimelineScreen
import com.mirdula.swipesort.ui.trash.TrashScreen
import com.mirdula.swipesort.ui.trash.TrashViewModel
import com.mirdula.swipesort.ui.viewer.ViewerScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as SwipeSortApp).container
        setContent {
            SwipeSortTheme {
                Box(Modifier.fillMaxSize()) {
                    SwipeSortRoot(container)
                    LaunchLoader()
                }
            }
        }
    }
}

/** Brand screen shown briefly over the app on a fresh start (not after rotation). Always dark. */
@Composable
private fun LaunchLoader() {
    var visible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(LOADER_MILLIS)
        visible = false
    }
    AnimatedVisibility(visible = visible, enter = EnterTransition.None, exit = fadeOut()) {
        LightStatusBarIcons()
        // Surface also stops touches from reaching the screen underneath.
        Surface(Modifier.fillMaxSize(), color = DarkBackground) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                BrandLoader(Modifier.fillMaxSize(), ink = LoaderInk)
                Text(
                    text = "UTILITIES",
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 6.sp),
                    color = LoaderInkSoft,
                )
            }
        }
    }
}

/** White status and navigation bar icons while the dark loader is up, then back as they were. */
@Composable
private fun LightStatusBarIcons() {
    val view = LocalView.current
    DisposableEffect(view) {
        val bars = WindowCompat.getInsetsController((view.context as Activity).window, view)
        val status = bars.isAppearanceLightStatusBars
        val navigation = bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = status
            bars.isAppearanceLightNavigationBars = navigation
        }
    }
}

// The milk diary loader's colours, inverted for a dark screen.
private val LoaderInk = Color(0xFFE2E2E0)
private val LoaderInkSoft = Color(0xFF9A9AA0)

private const val LOADER_MILLIS = 1200L

private object Routes {
    const val SWIPE = "swipe"
    const val SETTINGS = "settings"
    const val REVIEW = "review"
    const val TRASH = "trash"
    const val TIMELINE = "timeline"
    const val VIEWER = "viewer"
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
    val includeVideos by container.settingsStore.includeVideos.collectAsStateWithLifecycle(initialValue = true)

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

    val swipeFactory = remember {
        viewModelFactory {
            initializer {
                SwipeViewModel(
                    source = container.mediaRepository,
                    reviewedDao = container.database.reviewedDao(),
                    pendingDao = container.database.pendingDao(),
                    createdAlbumDao = container.database.createdAlbumDao(),
                    recentAlbums = container.settingsStore,
                )
            }
        }
    }

    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = Routes.SWIPE) {
        composable(Routes.SWIPE) {
            val viewModel: SwipeViewModel = viewModel(factory = swipeFactory)
            // Reload when access changes and when coming back from Settings.
            LaunchedEffect(accessVersion) { viewModel.refresh() }
            // Settings switch "Include videos".
            LaunchedEffect(includeVideos) { viewModel.setIncludeVideos(includeVideos) }
            val state by viewModel.state.collectAsStateWithLifecycle()
            SwipeScreen(
                state = state,
                events = viewModel.events,
                limitedAccess = access == MediaAccess.LIMITED,
                hapticsEnabled = hapticsEnabled,
                onAction = viewModel::act,
                onMoveGroup = viewModel::moveGroup,
                onUndo = viewModel::undo,
                onOpenAlbumPicker = viewModel::openAlbumPicker,
                onDismissAlbumPicker = viewModel::dismissAlbumPicker,
                albumForNewName = viewModel::albumForNewName,
                onSetFilter = viewModel::setFilter,
                onLoadFilterAlbums = viewModel::loadFilterAlbums,
                onOpenTimeline = {
                    viewModel.loadTimeline()
                    navController.navigate(Routes.TIMELINE)
                },
                onOpenViewer = { navController.navigate(Routes.VIEWER) },
                onChangeAccess = requestAccess,
                onOpenReview = { navController.navigate(Routes.REVIEW) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                settings = container.settingsStore,
                versionName = remember {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                },
                keptCount = { container.database.reviewedDao().count() },
                onResetReviewed = { container.database.reviewedDao().clear() },
                onOpenTrash = { navController.navigate(Routes.TRASH) },
                onBack = { navController.popBackStack() },
            )
        }
        // Timeline and viewer share the swipe screen's ViewModel (same stack, same filter).
        composable(Routes.TIMELINE) { entry ->
            val owner = remember(entry) { navController.getBackStackEntry(Routes.SWIPE) }
            val viewModel: SwipeViewModel = viewModel(viewModelStoreOwner = owner, factory = swipeFactory)
            val groups by viewModel.timeline.collectAsStateWithLifecycle()
            val state by viewModel.state.collectAsStateWithLifecycle()
            TimelineScreen(
                groups = groups,
                selected = state.filter.month,
                onPick = { month ->
                    viewModel.setFilter(state.filter.copy(month = month))
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.VIEWER) { entry ->
            val owner = remember(entry) { navController.getBackStackEntry(Routes.SWIPE) }
            val viewModel: SwipeViewModel = viewModel(viewModelStoreOwner = owner, factory = swipeFactory)
            // The photo that was on top when the viewer opened.
            val item = remember { viewModel.state.value.cards.firstOrNull() }
            ViewerScreen(item = item, onClose = { navController.popBackStack() })
        }
        composable(Routes.REVIEW) {
            val viewModel: ReviewViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        ReviewViewModel(
                            source = container.mediaRepository,
                            pendingDao = container.database.pendingDao(),
                            trashedDao = container.database.trashedDao(),
                            createdAlbumDao = container.database.createdAlbumDao(),
                            mover = container.mediaActions,
                            deletePermanently = { container.settingsStore.deletePermanently.first() },
                            recordStats = container.settingsStore::addStats,
                        )
                    }
                },
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            // While Apply is running, the system Back button must not leave the screen.
            BackHandler(enabled = state.applying) {}
            ReviewScreen(
                state = state,
                actions = container.mediaActions,
                onUnmark = viewModel::unmark,
                onApply = viewModel::apply,
                onClaimConfirm = viewModel::claimConfirm,
                onConfirmResult = viewModel::onConfirmResult,
                onDismissResult = viewModel::dismissResult,
                onOpenTrash = { navController.navigate(Routes.TRASH) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.TRASH) {
            val viewModel: TrashViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        TrashViewModel(
                            source = container.mediaRepository,
                            trashedDao = container.database.trashedDao(),
                        )
                    }
                },
            )
            val state by viewModel.state.collectAsStateWithLifecycle()
            TrashScreen(
                state = state,
                actions = container.mediaActions,
                onRestore = viewModel::restore,
                onRestoreAll = viewModel::restoreAll,
                onClaimConfirm = viewModel::claimConfirm,
                onConfirmResult = viewModel::onConfirmResult,
                onMessageShown = viewModel::messageShown,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
