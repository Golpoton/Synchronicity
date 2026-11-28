package com.golpoton.synchronicity.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.SynchronicityApp
import com.golpoton.synchronicity.data.model.AppLanguage
import com.golpoton.synchronicity.data.model.AppSettings
import com.golpoton.synchronicity.data.model.DiscoveredServer
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.SmbConfig
import com.golpoton.synchronicity.data.model.SyncFrequencyMode
import com.golpoton.synchronicity.data.model.ThemeMode
import com.golpoton.synchronicity.data.smb.SmbDirectoryEntry
import com.golpoton.synchronicity.data.smb.SmbShareInfo
import com.golpoton.synchronicity.sync.LocaleHelper
import com.golpoton.synchronicity.sync.SyncProgressState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Snapshot of runtime permissions, battery exemption, location toggle state, and active Wi-Fi status. */
data class EnvironmentStatus(
    val hasStoragePermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasFineLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = false,
    val isLocationServiceEnabled: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val isOnWifi: Boolean = false,
    val currentWifiSsid: String? = null,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM
)

/** Transient UI state for testing an SMB server connection in Settings. */
data class SmbTestState(
    val isTesting: Boolean = false,
    val isSuccess: Boolean? = null,
    val message: String = ""
)

/** State backing the remote SMB share & folder explorer dialog. */
data class SmbBrowserState(
    val isLoading: Boolean = false,
    val currentShare: String = "",
    val currentPath: String = "",
    val shares: List<SmbShareInfo> = emptyList(),
    val entries: List<SmbDirectoryEntry> = emptyList(),
    val error: String? = null
)

/** Unified UI state exposed by [MainViewModel] to Compose screens. */
data class MainUiState(
    val settings: AppSettings = AppSettings(),
    val syncProgress: SyncProgressState = SyncProgressState(),
    val totalSyncedCount: Int = 0,
    val totalSyncedBytes: Long = 0L,
    val environment: EnvironmentStatus = EnvironmentStatus(),
    val smbTestState: SmbTestState = SmbTestState(),
    val isDiscoveringServers: Boolean = false,
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val smbBrowserState: SmbBrowserState = SmbBrowserState()
)

/**
 * Shared ViewModel coordinating settings persistence, SMB discovery/browsing,
 * runtime permission checks, and manual/scheduled sync triggers.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SynchronicityApp
    private val container = app.container

    private val _environment = MutableStateFlow(EnvironmentStatus())
    private val _smbTestState = MutableStateFlow(SmbTestState())
    private val _isDiscovering = MutableStateFlow(false)
    private val _discoveredServers = MutableStateFlow<List<DiscoveredServer>>(emptyList())
    private val _smbBrowserState = MutableStateFlow(SmbBrowserState())

    private var discoveryJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(
        container.settingsRepository.settingsFlow,
        container.syncEngine.progressState,
        container.database.syncedFileDao().observeSyncedFileCount(),
        container.database.syncedFileDao().observeTotalSyncedBytes(),
        _environment,
        _smbTestState,
        _isDiscovering,
        _discoveredServers,
        _smbBrowserState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        MainUiState(
            settings = values[0] as AppSettings,
            syncProgress = values[1] as SyncProgressState,
            totalSyncedCount = values[2] as Int,
            totalSyncedBytes = values[3] as Long,
            environment = values[4] as EnvironmentStatus,
            smbTestState = values[5] as SmbTestState,
            isDiscoveringServers = values[6] as Boolean,
            discoveredServers = values[7] as List<DiscoveredServer>,
            smbBrowserState = values[8] as SmbBrowserState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    init {
        refreshEnvironmentStatus()
        viewModelScope.launch {
            val current = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(current)
        }
    }

    /** Re-checks all runtime permissions, GPS state, and active Wi-Fi SSID. */
    fun refreshEnvironmentStatus() {
        viewModelScope.launch {
            val hasStorage = Environment.isExternalStorageManager()
            val hasNotif = ContextCompat.checkSelfPermission(
                app,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            val hasFineLoc = container.networkMonitor.hasFineLocationPermission()
            val hasBgLoc = container.networkMonitor.hasBackgroundLocationPermission()
            val isLocEnabled = container.networkMonitor.isLocationServiceEnabled()
            val powerManager = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val ignoringBattery = powerManager?.isIgnoringBatteryOptimizations(app.packageName) == true

            val isOnWifi = container.networkMonitor.isOnWifiOrEthernet()
            val ssid = container.networkMonitor.getCurrentWifiSsid()
            val appLanguage = LocaleHelper.getSelectedLanguage(app)

            _environment.value = EnvironmentStatus(
                hasStoragePermission = hasStorage,
                hasNotificationPermission = hasNotif,
                hasFineLocationPermission = hasFineLoc,
                hasBackgroundLocationPermission = hasBgLoc,
                isLocationServiceEnabled = isLocEnabled,
                isIgnoringBatteryOptimizations = ignoringBattery,
                isOnWifi = isOnWifi,
                currentWifiSsid = ssid,
                appLanguage = appLanguage
            )
        }
    }

    /** Enqueues an immediate foreground sync job (clearing any pause state first). */
    fun triggerManualSyncNow() {
        viewModelScope.launch {
            container.settingsRepository.setSyncPaused(false)
            container.syncEngine.clearPauseRequest()
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
            container.syncScheduler.triggerManualSyncNow()
        }
    }

    /** Interrupts any active sync run safely and pauses scheduled background syncs until resumed. */
    fun pauseSync() {
        viewModelScope.launch {
            container.settingsRepository.setSyncPaused(true)
            container.syncEngine.requestPause()
            container.syncScheduler.cancelAllSyncWork()
        }
    }

    /** Resumes synchronization from where it stopped and re-enables scheduled background backups. */
    fun resumeSync() {
        triggerManualSyncNow()
    }

    /** Persists updated SMB server credentials and refreshes WorkManager schedules. */
    fun saveSmbConfig(config: SmbConfig) {
        viewModelScope.launch {
            container.settingsRepository.updateSmbConfig(config)
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
        }
    }

    /** Tests connectivity and authentication against the given [SmbConfig]. */
    fun testSmbConnection(config: SmbConfig) {
        viewModelScope.launch {
            _smbTestState.value = SmbTestState(
                isTesting = true,
                message = app.getString(R.string.smb_test_in_progress)
            )
            val result = container.smbClientManager.testConnection(config)
            _smbTestState.value = result.fold(
                onSuccess = { msg -> SmbTestState(isTesting = false, isSuccess = true, message = msg) },
                onFailure = { err ->
                    SmbTestState(
                        isTesting = false,
                        isSuccess = false,
                        message = err.localizedMessage ?: app.getString(R.string.smb_test_failed)
                    )
                }
            )
        }
    }

    fun clearSmbTestState() {
        _smbTestState.value = SmbTestState()
    }

    /** Begins LAN SMB discovery (mDNS + TCP 445 scan). */
    fun startServerDiscovery() {
        discoveryJob?.cancel()
        _discoveredServers.value = emptyList()
        _isDiscovering.value = true
        discoveryJob = viewModelScope.launch {
            try {
                container.lanServerDiscovery.discoverSmbServers().collect { list ->
                    _discoveredServers.value = list
                }
            } finally {
                _isDiscovering.value = false
            }
        }
    }

    fun stopServerDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _isDiscovering.value = false
    }

    /**
     * Loads either top-level SMB shares (when [shareName] is blank) or directory entries
     * inside [shareName]/[relativePath].
     */
    fun browseSmbLocation(config: SmbConfig, shareName: String, relativePath: String) {
        viewModelScope.launch {
            val cleanShare = shareName.trim()
            if (cleanShare.isEmpty()) {
                _smbBrowserState.value = SmbBrowserState(
                    isLoading = true,
                    currentShare = "",
                    currentPath = "",
                    error = null
                )
                val result = container.smbClientManager.listShares(config)
                _smbBrowserState.value = result.fold(
                    onSuccess = { shares ->
                        SmbBrowserState(
                            isLoading = false,
                            currentShare = "",
                            currentPath = "",
                            shares = shares,
                            entries = emptyList(),
                            error = null
                        )
                    },
                    onFailure = { err ->
                        SmbBrowserState(
                            isLoading = false,
                            currentShare = "",
                            currentPath = "",
                            error = err.localizedMessage ?: app.getString(R.string.smb_error_list_shares)
                        )
                    }
                )
            } else {
                _smbBrowserState.value = _smbBrowserState.value.copy(
                    isLoading = true,
                    currentShare = cleanShare,
                    currentPath = relativePath,
                    error = null
                )
                val result = container.smbClientManager.listEntries(config, cleanShare, relativePath)
                _smbBrowserState.value = result.fold(
                    onSuccess = { entries ->
                        _smbBrowserState.value.copy(
                            isLoading = false,
                            currentShare = cleanShare,
                            currentPath = relativePath,
                            entries = entries,
                            error = null
                        )
                    },
                    onFailure = { err ->
                        _smbBrowserState.value.copy(
                            isLoading = false,
                            currentShare = cleanShare,
                            currentPath = relativePath,
                            entries = emptyList(),
                            error = err.localizedMessage ?: app.getString(R.string.smb_error_list_entries)
                        )
                    }
                )
            }
        }
    }

    /** Creates a new subdirectory on the remote SMB share and refreshes the current listing. */
    fun createSmbDirectory(config: SmbConfig, shareName: String, parentPath: String, newFolderName: String) {
        val cleaned = newFolderName.trim().replace("/", "").replace("\\", "")
        if (cleaned.isEmpty() || shareName.isBlank()) return
        val fullRel = if (parentPath.trim('/').isEmpty()) cleaned else "${parentPath.trim('/')}/$cleaned"
        viewModelScope.launch {
            _smbBrowserState.value = _smbBrowserState.value.copy(isLoading = true, error = null)
            val created = container.smbClientManager.createDirectory(config, shareName, fullRel)
            if (created.isSuccess) {
                browseSmbLocation(config, shareName, parentPath)
            } else {
                _smbBrowserState.value = _smbBrowserState.value.copy(
                    isLoading = false,
                    error = created.exceptionOrNull()?.localizedMessage
                        ?: app.getString(R.string.smb_error_create_folder)
                )
            }
        }
    }

    /** Inserts or updates a folder mapping rule and re-applies WorkManager schedules. */
    fun upsertFolderMapping(mapping: FolderMapping) {
        viewModelScope.launch {
            val current = container.settingsRepository.getCurrentSettings().folderMappings.toMutableList()
            val index = current.indexOfFirst { it.id == mapping.id }
            if (index >= 0) {
                current[index] = mapping
            } else {
                current.add(mapping)
            }
            container.settingsRepository.updateFolderMappings(current)
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
        }
    }

    /** Enables or pauses an existing folder mapping rule. */
    fun toggleFolderMapping(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val updatedList = container.settingsRepository.getCurrentSettings().folderMappings.map {
                if (it.id == id) it.copy(enabled = enabled) else it
            }
            container.settingsRepository.updateFolderMappings(updatedList)
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
        }
    }

    /** Removes a folder mapping rule and purges its synced file index from Room. */
    fun removeFolderMapping(id: String) {
        viewModelScope.launch {
            val updatedList = container.settingsRepository.getCurrentSettings().folderMappings.filterNot { it.id == id }
            container.settingsRepository.updateFolderMappings(updatedList)
            container.database.syncedFileDao().deleteByMappingId(id)
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
        }
    }

    fun updateFrequency(mode: SyncFrequencyMode, intervalHours: Int, delayMinutes: Int) {
        viewModelScope.launch {
            container.settingsRepository.updateFrequency(mode, intervalHours, delayMinutes)
            val updated = container.settingsRepository.getCurrentSettings()
            container.syncScheduler.applySchedule(updated)
        }
    }

    fun updateNetworkRestriction(restrictToSsid: Boolean, ssid: String) {
        viewModelScope.launch {
            container.settingsRepository.updateNetworkRestriction(restrictToSsid, ssid)
            refreshEnvironmentStatus()
        }
    }

    fun updateAutoDelete(enabled: Boolean, afterDays: Int) {
        viewModelScope.launch {
            container.settingsRepository.updateAutoDelete(enabled, afterDays)
        }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            container.settingsRepository.updateThemeMode(mode)
        }
    }

    fun updateAppLanguage(language: AppLanguage) {
        LocaleHelper.setAppLanguage(app, language)
        _environment.value = _environment.value.copy(appLanguage = language)
    }
}
