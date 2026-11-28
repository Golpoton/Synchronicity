package com.golpoton.synchronicity.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.golpoton.synchronicity.data.model.AppSettings
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.SmbConfig
import com.golpoton.synchronicity.data.model.SyncFrequencyMode
import com.golpoton.synchronicity.data.model.SyncResultStatus
import com.golpoton.synchronicity.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "synchronicity_settings")

/**
 * Reactive Preferences DataStore repository managing all user settings and last-sync status.
 */
class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val SMB_HOST = stringPreferencesKey("smb_host")
        val SMB_PORT = intPreferencesKey("smb_port")
        val SMB_SHARE = stringPreferencesKey("smb_share")
        val SMB_USER = stringPreferencesKey("smb_user")
        val SMB_PASS_ENC = stringPreferencesKey("smb_pass_enc")
        val SMB_ANONYMOUS = booleanPreferencesKey("smb_anonymous")

        val FOLDER_MAPPINGS = stringPreferencesKey("folder_mappings_json")

        val FREQUENCY_MODE = stringPreferencesKey("frequency_mode")
        val INTERVAL_HOURS = intPreferencesKey("interval_hours")
        val IMMEDIATE_DELAY_MINUTES = intPreferencesKey("immediate_delay_minutes")

        val RESTRICT_TO_WIFI_SSID = booleanPreferencesKey("restrict_to_wifi_ssid")
        val ALLOWED_WIFI_SSID = stringPreferencesKey("allowed_wifi_ssid")

        val AUTO_DELETE_ENABLED = booleanPreferencesKey("auto_delete_enabled")
        val AUTO_DELETE_AFTER_DAYS = intPreferencesKey("auto_delete_after_days")

        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IS_SYNC_PAUSED = booleanPreferencesKey("is_sync_paused")

        val LAST_SYNC_TS = longPreferencesKey("last_sync_ts")
        val LAST_SUCCESS_SYNC_TS = longPreferencesKey("last_success_sync_ts")
        val LAST_SYNC_STATUS = stringPreferencesKey("last_sync_status")
        val LAST_SYNC_MESSAGE = stringPreferencesKey("last_sync_message")
        val LAST_SYNCED_COUNT = intPreferencesKey("last_synced_count")
        val LAST_DELETED_COUNT = intPreferencesKey("last_deleted_count")
        val LAST_SYNCED_BYTES = longPreferencesKey("last_synced_bytes")
    }

    /** Stream emitting updated [AppSettings] whenever any preference changes. */
    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        val mappingsJson = prefs[Keys.FOLDER_MAPPINGS].orEmpty()
        val mappings = if (mappingsJson.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<FolderMapping>>(mappingsJson) }
                .getOrDefault(emptyList())
        }

        val freqMode = runCatching {
            SyncFrequencyMode.valueOf(prefs[Keys.FREQUENCY_MODE] ?: SyncFrequencyMode.PERIODIC.name)
        }.getOrDefault(SyncFrequencyMode.PERIODIC)

        val themeMode = runCatching {
            ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)

        val syncStatus = runCatching {
            SyncResultStatus.valueOf(prefs[Keys.LAST_SYNC_STATUS] ?: SyncResultStatus.NEVER.name)
        }.getOrDefault(SyncResultStatus.NEVER)

        AppSettings(
            smbConfig = SmbConfig(
                host = prefs[Keys.SMB_HOST].orEmpty(),
                port = prefs[Keys.SMB_PORT] ?: 445,
                shareName = prefs[Keys.SMB_SHARE].orEmpty(),
                username = prefs[Keys.SMB_USER].orEmpty(),
                password = CryptoHelper.decrypt(prefs[Keys.SMB_PASS_ENC].orEmpty()),
                anonymous = prefs[Keys.SMB_ANONYMOUS] ?: false
            ),
            folderMappings = mappings,
            frequencyMode = freqMode,
            intervalHours = (prefs[Keys.INTERVAL_HOURS] ?: 5).coerceIn(1, 72),
            immediateDelayMinutes = (prefs[Keys.IMMEDIATE_DELAY_MINUTES] ?: 5).coerceIn(1, 60),
            restrictToWifiSsid = prefs[Keys.RESTRICT_TO_WIFI_SSID] ?: false,
            allowedWifiSsid = prefs[Keys.ALLOWED_WIFI_SSID].orEmpty(),
            autoDeleteEnabled = prefs[Keys.AUTO_DELETE_ENABLED] ?: false,
            autoDeleteAfterDays = (prefs[Keys.AUTO_DELETE_AFTER_DAYS] ?: 90).coerceAtLeast(1),
            themeMode = themeMode,
            isSyncPaused = prefs[Keys.IS_SYNC_PAUSED] ?: false,
            lastSyncTimestampMs = prefs[Keys.LAST_SYNC_TS] ?: 0L,
            lastSuccessfulSyncTimestampMs = prefs[Keys.LAST_SUCCESS_SYNC_TS] ?: 0L,
            lastSyncStatus = syncStatus,
            lastSyncMessage = prefs[Keys.LAST_SYNC_MESSAGE].orEmpty(),
            lastSyncedCount = prefs[Keys.LAST_SYNCED_COUNT] ?: 0,
            lastDeletedCount = prefs[Keys.LAST_DELETED_COUNT] ?: 0,
            lastSyncedBytes = prefs[Keys.LAST_SYNCED_BYTES] ?: 0L
        )
    }

    /** Reads a one-shot snapshot of the current [AppSettings]. */
    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    /** Saves SMB endpoint and credentials (password encrypted before write). */
    suspend fun updateSmbConfig(config: SmbConfig) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SMB_HOST] = config.host.trim()
            prefs[Keys.SMB_PORT] = config.port.coerceIn(1, 65535)
            prefs[Keys.SMB_SHARE] = config.shareName.trim()
            prefs[Keys.SMB_USER] = config.username.trim()
            prefs[Keys.SMB_PASS_ENC] = CryptoHelper.encrypt(config.password)
            prefs[Keys.SMB_ANONYMOUS] = config.anonymous
        }
    }

    /** Persists the JSON-serialized list of [FolderMapping] rules. */
    suspend fun updateFolderMappings(mappings: List<FolderMapping>) {
        val encoded = json.encodeToString(mappings)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.FOLDER_MAPPINGS] = encoded
        }
    }

    /** Updates synchronization schedule mode and timing parameters. */
    suspend fun updateFrequency(mode: SyncFrequencyMode, intervalHours: Int, delayMinutes: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.FREQUENCY_MODE] = mode.name
            prefs[Keys.INTERVAL_HOURS] = intervalHours.coerceIn(1, 72)
            prefs[Keys.IMMEDIATE_DELAY_MINUTES] = delayMinutes.coerceIn(1, 60)
        }
    }

    /** Updates whether sync is restricted to a specific home Wi-Fi SSID. */
    suspend fun updateNetworkRestriction(restrictToSsid: Boolean, ssid: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.RESTRICT_TO_WIFI_SSID] = restrictToSsid
            prefs[Keys.ALLOWED_WIFI_SSID] = ssid.trim()
        }
    }

    /** Updates automatic deletion of old verified files and retention days. */
    suspend fun updateAutoDelete(enabled: Boolean, afterDays: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.AUTO_DELETE_ENABLED] = enabled
            prefs[Keys.AUTO_DELETE_AFTER_DAYS] = afterDays.coerceAtLeast(1)
        }
    }

    /** Updates the preferred UI color theme. */
    suspend fun updateThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    /** Persists whether synchronization is currently paused by the user. */
    suspend fun setSyncPaused(paused: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.IS_SYNC_PAUSED] = paused
            // Clear stale "Synchronizace pozastavena..." status text as soon as the user resumes
            if (!paused && prefs[Keys.LAST_SYNC_STATUS] == SyncResultStatus.PAUSED.name) {
                prefs[Keys.LAST_SYNC_STATUS] = SyncResultStatus.NEVER.name
                prefs[Keys.LAST_SYNC_MESSAGE] = ""
            }
        }
    }

    /** Records the outcome and summary counters of a sync execution. */
    suspend fun recordSyncResult(
        timestampMs: Long,
        status: SyncResultStatus,
        message: String,
        syncedCount: Int,
        deletedCount: Int,
        syncedBytes: Long
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LAST_SYNC_TS] = timestampMs
            if (status == SyncResultStatus.SUCCESS) {
                prefs[Keys.LAST_SUCCESS_SYNC_TS] = timestampMs
            }
            prefs[Keys.LAST_SYNC_STATUS] = status.name
            prefs[Keys.LAST_SYNC_MESSAGE] = message
            prefs[Keys.LAST_SYNCED_COUNT] = syncedCount
            prefs[Keys.LAST_DELETED_COUNT] = deletedCount
            prefs[Keys.LAST_SYNCED_BYTES] = syncedBytes
        }
    }
}
