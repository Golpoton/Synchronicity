package com.golpoton.synchronicity

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.golpoton.synchronicity.ui.MainViewModel
import com.golpoton.synchronicity.ui.screens.HomeScreen
import com.golpoton.synchronicity.ui.screens.SettingsScreen
import com.golpoton.synchronicity.ui.screens.SettingsSection
import com.golpoton.synchronicity.ui.theme.SynchronicityTheme

/**
 * Single-activity Compose entry point hosting the Home and Settings destinations
 * as well as system permission launchers.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as? SynchronicityApp)?.container?.notificationHelper?.ensureChannels()
        enableEdgeToEdge()
        setContent {
            SynchronicityAppRoot()
        }
    }
}

private enum class AppRoute(val route: String) {
    HOME("home"),
    SETTINGS("settings")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SynchronicityAppRoot(
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Tracks which Settings sub-screen is currently open (null = main Settings hub list)
    var activeSettingsSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshEnvironmentStatus()
    }

    // Request both Fine and Coarse location together so Android 12+ grants precise SSID access
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshEnvironmentStatus()
    }

    val bgLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshEnvironmentStatus()
    }

    val openAllFilesSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            "package:${context.packageName}".toUri()
        )
        runCatching { context.startActivity(intent) }.onFailure {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    val openLocationSettings: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        }
    }

    // Opens the system prompt to exempt Synchronicity from Doze / background battery killing
    val openBatteryOptimizationSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            "package:${context.packageName}".toUri()
        )
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:${context.packageName}".toUri()
                    )
                )
            }
        }
    }

    // Refresh permissions and Wi-Fi SSID whenever the user returns from system Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshEnvironmentStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun navigateTo(route: AppRoute) {
        if (route == AppRoute.HOME) {
            activeSettingsSection = null
        }
        navController.navigate(route.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    SynchronicityTheme(themeMode = uiState.settings.themeMode) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route ?: AppRoute.HOME.route
        val isSettingsDetail = currentRoute == AppRoute.SETTINGS.route && activeSettingsSection != null
        val density = LocalDensity.current
        val containerSize = LocalWindowInfo.current.containerSize
        val windowWidthDp = with(density) { containerSize.width.toDp() }
        val windowHeightDp = with(density) { containerSize.height.toDp() }
        val useNavRail = windowWidthDp >= 600.dp
        val isCompactHeight = windowHeightDp > 0.dp && windowHeightDp < 500.dp

        Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    expandedHeight = if (isCompactHeight) 52.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                    navigationIcon = {
                        if (isSettingsDetail) {
                            IconButton(onClick = { activeSettingsSection = null }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.nav_back)
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = when {
                                isSettingsDetail -> stringResource(activeSettingsSection!!.titleRes)
                                currentRoute == AppRoute.SETTINGS.route -> stringResource(R.string.title_settings)
                                else -> stringResource(R.string.app_name)
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                )
            },
            bottomBar = {
                // Hide bottom bar on detail sub-screens and switch to a left rail on wide/landscape screens
                if (!isSettingsDetail && !useNavRail) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == AppRoute.HOME.route,
                            onClick = { navigateTo(AppRoute.HOME) },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_overview)) }
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoute.SETTINGS.route,
                            onClick = { navigateTo(AppRoute.SETTINGS) },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_settings)) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail && !isSettingsDetail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        NavigationRailItem(
                            selected = currentRoute == AppRoute.HOME.route,
                            onClick = { navigateTo(AppRoute.HOME) },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_overview)) }
                        )
                        NavigationRailItem(
                            selected = currentRoute == AppRoute.SETTINGS.route,
                            onClick = { navigateTo(AppRoute.SETTINGS) },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_settings)) }
                        )
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.HOME.route,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable(AppRoute.HOME.route) {
                        HomeScreen(
                            uiState = uiState,
                            onSyncNow = viewModel::triggerManualSyncNow,
                            onPauseSync = viewModel::pauseSync,
                            onResumeSync = viewModel::resumeSync,
                            onOpenSettings = { navigateTo(AppRoute.SETTINGS) },
                            onRequestStoragePermission = openAllFilesSettings,
                            onRequestNotificationPermission = {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        )
                    }

                    composable(AppRoute.SETTINGS.route) {
                        SettingsScreen(
                            uiState = uiState,
                            activeSection = activeSettingsSection,
                            onSelectSection = { activeSettingsSection = it },
                            onSaveSmbConfig = viewModel::saveSmbConfig,
                            onTestSmbConnection = viewModel::testSmbConnection,
                            onClearSmbTest = viewModel::clearSmbTestState,
                            onStartDiscovery = viewModel::startServerDiscovery,
                            onStopDiscovery = viewModel::stopServerDiscovery,
                            onBrowseSmb = viewModel::browseSmbLocation,
                            onCreateSmbFolder = viewModel::createSmbDirectory,
                            onUpsertFolderMapping = viewModel::upsertFolderMapping,
                            onToggleFolderMapping = viewModel::toggleFolderMapping,
                            onRemoveFolderMapping = viewModel::removeFolderMapping,
                            onUpdateFrequency = viewModel::updateFrequency,
                            onUpdateNetworkRestriction = viewModel::updateNetworkRestriction,
                            onUpdateAutoDelete = viewModel::updateAutoDelete,
                            onUpdateThemeMode = viewModel::updateThemeMode,
                            onUpdateAppLanguage = viewModel::updateAppLanguage,
                            onRequestStoragePermission = openAllFilesSettings,
                            onRequestNotificationPermission = {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            onRequestLocationPermission = {
                                locationLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onRequestBackgroundLocationPermission = {
                                bgLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                            },
                            onRequestBatteryOptimization = openBatteryOptimizationSettings,
                            onOpenLocationSettings = openLocationSettings,
                            onRefreshEnvironment = viewModel::refreshEnvironmentStatus
                        )
                    }
                }
            }
        }
    }
}
