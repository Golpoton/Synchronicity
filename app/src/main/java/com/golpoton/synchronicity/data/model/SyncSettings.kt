package com.golpoton.synchronicity.data.model

/**
 * Controls how background synchronization is scheduled by WorkManager.
 */
enum class SyncFrequencyMode {
    /** Runs periodically at a fixed hour interval (e.g., every 5 hours). */
    PERIODIC,
    /** Triggers shortly after new media is created, waiting [AppSettings.immediateDelayMinutes] first. */
    ON_NEW_FILE_DELAYED
}

/** User-selectable UI theme preference. */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

/** User-selectable application display language preference. */
enum class AppLanguage {
    SYSTEM,
    EN,
    CS,
    DE,
    ES
}

/** Outcome of the most recent synchronization attempt. */
enum class SyncResultStatus {
    NEVER,
    SUCCESS,
    PAUSED,
    SKIPPED_NETWORK,
    SKIPPED_NO_CONFIG,
    SKIPPED_PERMISSION,
    ERROR
}

/**
 * Complete application configuration and last-sync telemetry persisted in DataStore.
 */
data class AppSettings(
    val smbConfig: SmbConfig = SmbConfig(),
    val folderMappings: List<FolderMapping> = emptyList(),
    val frequencyMode: SyncFrequencyMode = SyncFrequencyMode.PERIODIC,
    val intervalHours: Int = 5,
    val immediateDelayMinutes: Int = 5,
    val restrictToWifiSsid: Boolean = false,
    val allowedWifiSsid: String = "",
    val autoDeleteEnabled: Boolean = false,
    val autoDeleteAfterDays: Int = 90,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isSyncPaused: Boolean = false,
    val lastSyncTimestampMs: Long = 0L,
    val lastSuccessfulSyncTimestampMs: Long = 0L,
    val lastSyncStatus: SyncResultStatus = SyncResultStatus.NEVER,
    val lastSyncMessage: String = "",
    val lastSyncedCount: Int = 0,
    val lastDeletedCount: Int = 0,
    val lastSyncedBytes: Long = 0L
)
