package com.golpoton.synchronicity.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.SyncResultStatus
import com.golpoton.synchronicity.data.model.ThemeMode
import com.golpoton.synchronicity.sync.NotificationHelper
import com.golpoton.synchronicity.ui.MainUiState
import com.golpoton.synchronicity.ui.theme.SuccessGreenDark
import com.golpoton.synchronicity.ui.theme.SuccessGreenLight
import com.golpoton.synchronicity.ui.theme.WarningAmberDark
import com.golpoton.synchronicity.ui.theme.WarningAmberLight
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Main overview screen displaying overall backup health, Wi-Fi status,
 * last successful sync timestamp, a manual "Sync Now" trigger, and per-folder status cards.
 */
@Composable
fun HomeScreen(
    uiState: MainUiState,
    onSyncNow: () -> Unit,
    onPauseSync: () -> Unit,
    onResumeSync: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    val env = uiState.environment
    val progress = uiState.syncProgress
    val isDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val okColor = if (isDark) SuccessGreenDark else SuccessGreenLight
    val warnColor = if (isDark) WarningAmberDark else WarningAmberLight

    val hasValidMapping = settings.folderMappings.any {
        it.enabled && it.effectiveShareName(settings.smbConfig.shareName).isNotBlank()
    }
    val isAppConfigured = settings.smbConfig.host.isNotBlank() && hasValidMapping
    val permissionsReady = env.hasStoragePermission && env.hasNotificationPermission

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!env.hasStoragePermission || !env.hasNotificationPermission) {
                item {
                    PermissionBannerCard(
                        hasStorage = env.hasStoragePermission,
                        hasNotifications = env.hasNotificationPermission,
                        onGrantStorage = onRequestStoragePermission,
                        onGrantNotifications = onRequestNotificationPermission
                    )
                }
            }

            // Clean Status & Last Sync Hero Card
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OverallStatusBadge(
                                isRunning = progress.isRunning,
                                isPaused = settings.isSyncPaused,
                                isConfigured = isAppConfigured,
                                permissionsReady = permissionsReady,
                                lastStatus = settings.lastSyncStatus,
                                okColor = okColor,
                                warnColor = warnColor
                            )

                            NetworkBadge(
                                isOnWifi = env.isOnWifi,
                                ssid = env.currentWifiSsid
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.home_last_successful_sync),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (settings.lastSuccessfulSyncTimestampMs > 0L) {
                                    formatTimestamp(settings.lastSuccessfulSyncTimestampMs)
                                } else {
                                    stringResource(R.string.home_never_synced)
                                },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Hide previous run status messages (such as "Synchronizace pozastavena...") while syncing
                        if (!progress.isRunning && settings.lastSyncMessage.isNotBlank()) {
                            StatusMessageRow(
                                status = settings.lastSyncStatus,
                                message = settings.lastSyncMessage,
                                okColor = okColor,
                                warnColor = warnColor
                            )
                        }

                        AnimatedVisibility(visible = progress.isRunning) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = progress.phaseText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (progress.currentFile.isNotBlank()) {
                                    Text(
                                        text = progress.currentFile,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val remainingSummary = formatRemainingSummary(
                                    photos = progress.remainingPhotos,
                                    videos = progress.remainingVideos,
                                    others = progress.remainingOtherFiles
                                )
                                if (remainingSummary != null) {
                                    val etaLabel = progress.estimatedRemainingMs
                                        ?.let { NotificationHelper.formatDuration(it) }
                                        ?: stringResource(R.string.home_eta_calculating)
                                    Text(
                                        text = stringResource(R.string.home_remaining_eta, remainingSummary, etaLabel),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (progress.totalCount > 0) {
                                    LinearProgressIndicator(
                                        progress = {
                                            (progress.processedCount.toFloat() / progress.totalCount.toFloat())
                                                .coerceIn(0f, 1f)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }

                    if (progress.isRunning) {
                        OutlinedButton(
                            onClick = onPauseSync,
                            enabled = !progress.isPauseRequested,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    if (progress.isPauseRequested) R.string.home_pausing_sync else R.string.home_pause_sync
                                )
                            )
                        }
                    } else if (settings.isSyncPaused) {
                        Button(
                            onClick = onResumeSync,
                            enabled = isAppConfigured && env.hasStoragePermission,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.home_resume_sync))
                        }
                    } else {
                        Button(
                            onClick = onSyncNow,
                            enabled = isAppConfigured && env.hasStoragePermission,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.home_sync_now))
                        }
                    }
                }
            }
        }

        // Folder list header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.home_synced_folders),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FilledTonalButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.home_configure))
                }
            }
        }

        if (!isAppConfigured) {
            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = stringResource(
                                if (settings.smbConfig.host.isBlank()) {
                                    R.string.home_not_configured_title
                                } else {
                                    R.string.home_no_folders_title
                                }
                            ),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.home_empty_setup_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(onClick = onOpenSettings) {
                            Text(stringResource(R.string.home_open_settings))
                        }
                    }
                }
            }
        } else {
            items(settings.folderMappings, key = { it.id }) { mapping ->
                val isPreview = LocalInspectionMode.current
                val localExists = isPreview || !env.hasStoragePermission || File(mapping.localPath).exists()
                val folderOk = mapping.enabled &&
                    env.hasStoragePermission &&
                    localExists &&
                    settings.smbConfig.host.isNotBlank() &&
                    mapping.effectiveShareName(settings.smbConfig.shareName).isNotBlank() &&
                    settings.lastSyncStatus != SyncResultStatus.ERROR

                FolderMappingOverviewCard(
                    mapping = mapping,
                    serverHost = settings.smbConfig.host,
                    defaultShareName = settings.smbConfig.shareName,
                    isOk = folderOk,
                    localMissing = env.hasStoragePermission && !localExists,
                    okColor = okColor,
                    warnColor = warnColor
                )
            }
        }
        }
    }
}

/** Displays a high-level status badge (Running / Paused / OK / Missing permission / Error). */
@Composable
private fun OverallStatusBadge(
    isRunning: Boolean,
    isPaused: Boolean,
    isConfigured: Boolean,
    permissionsReady: Boolean,
    lastStatus: SyncResultStatus,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color
) {
    val (icon, labelRes, color) = when {
        isRunning -> Triple(Icons.Rounded.Sync, R.string.home_status_running, MaterialTheme.colorScheme.primary)
        isPaused -> Triple(Icons.Rounded.PauseCircleOutline, R.string.home_status_paused, warnColor)
        !permissionsReady -> Triple(Icons.Rounded.WarningAmber, R.string.home_status_missing_permissions, MaterialTheme.colorScheme.error)
        !isConfigured -> Triple(Icons.Rounded.WarningAmber, R.string.home_status_needs_setup, warnColor)
        lastStatus == SyncResultStatus.ERROR -> Triple(Icons.Rounded.ErrorOutline, R.string.home_status_last_failed, MaterialTheme.colorScheme.error)
        lastStatus == SyncResultStatus.SUCCESS -> Triple(Icons.Rounded.CheckCircle, R.string.home_status_all_good, okColor)
        else -> Triple(Icons.Rounded.CheckCircle, R.string.home_status_ready, okColor)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

/** Prompt card shown when All Files Access or notification permission is missing. */
@Composable
private fun PermissionBannerCard(
    hasStorage: Boolean,
    hasNotifications: Boolean,
    onGrantStorage: () -> Unit,
    onGrantNotifications: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = stringResource(R.string.home_perm_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (!hasStorage) {
                Text(
                    text = stringResource(R.string.home_perm_storage_desc),
                    style = MaterialTheme.typography.bodySmall
                )
                FilledTonalButton(onClick = onGrantStorage) {
                    Text(stringResource(R.string.home_perm_storage_btn))
                }
            }
            if (!hasNotifications) {
                Text(
                    text = stringResource(R.string.home_perm_notif_desc),
                    style = MaterialTheme.typography.bodySmall
                )
                FilledTonalButton(onClick = onGrantNotifications) {
                    Text(stringResource(R.string.home_perm_notif_btn))
                }
            }
        }
    }
}

/** Compact pill showing whether the device is on Wi-Fi and the resolved SSID. */
@Composable
private fun NetworkBadge(
    isOnWifi: Boolean,
    ssid: String?
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (isOnWifi) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isOnWifi) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = when {
                    !isOnWifi -> stringResource(R.string.home_network_offline_wifi)
                    !ssid.isNullOrBlank() -> ssid
                    else -> stringResource(R.string.home_network_wifi_active)
                },
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Renders the summary message from the latest sync run with matching semantic color. */
@Composable
private fun StatusMessageRow(
    status: SyncResultStatus,
    message: String,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color
) {
    val icon = when (status) {
        SyncResultStatus.SUCCESS -> Icons.Rounded.CheckCircle
        SyncResultStatus.PAUSED -> Icons.Rounded.PauseCircleOutline
        SyncResultStatus.ERROR -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.WarningAmber
    }
    val tint = when (status) {
        SyncResultStatus.SUCCESS -> okColor
        SyncResultStatus.ERROR -> MaterialTheme.colorScheme.error
        else -> warnColor
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = tint
        )
    }
}

/**
 * Displays a single folder mapping with full-width stacked local and server paths
 * and a green checkmark when ready and healthy.
 */
@Composable
private fun FolderMappingOverviewCard(
    mapping: FolderMapping,
    serverHost: String,
    defaultShareName: String,
    isOk: Boolean,
    localMissing: Boolean,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color
) {
    val context = LocalContext.current
    val effectiveShare = mapping.effectiveShareName(defaultShareName)
    val targetLabel = if (mapping.displayRemoteName == "/") {
        "\\\\$serverHost\\$effectiveShare"
    } else {
        "\\\\$serverHost\\$effectiveShare\\${mapping.displayRemoteName}"
    }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Left status icon (Green checkmark when OK)
            Icon(
                imageVector = when {
                    !mapping.enabled -> Icons.Rounded.PauseCircleOutline
                    isOk -> Icons.Rounded.CheckCircle
                    else -> Icons.Rounded.WarningAmber
                },
                contentDescription = stringResource(
                    when {
                        !mapping.enabled -> R.string.home_folder_status_paused
                        isOk -> R.string.home_folder_status_ok
                        else -> R.string.home_folder_status_attention
                    }
                ),
                tint = when {
                    !mapping.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    isOk -> okColor
                    else -> warnColor
                },
                modifier = Modifier.size(28.dp)
            )

            // Full-width stacked source and destination lines (never squished into narrow columns!)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = mapping.displayLocalName(context),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = targetLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!mapping.enabled) {
                    Text(
                        text = stringResource(R.string.home_folder_status_paused),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (localMissing) {
                    Text(
                        text = stringResource(R.string.home_folder_local_missing),
                        style = MaterialTheme.typography.labelSmall,
                        color = warnColor
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(timestampMs: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(timestampMs))
}

/** Formats remaining photo/video/other file counts using localized plural rules. */
@Composable
private fun formatRemainingSummary(photos: Int, videos: Int, others: Int): String? {
    val parts = buildList {
        if (photos > 0) {
            add(pluralStringResource(R.plurals.remaining_photos, photos, photos))
        }
        if (videos > 0) {
            add(pluralStringResource(R.plurals.remaining_videos, videos, videos))
        }
        if (others > 0) {
            add(pluralStringResource(R.plurals.remaining_other_files, others, others))
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString(", ")
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    com.golpoton.synchronicity.ui.theme.SynchronicityTheme(themeMode = ThemeMode.LIGHT) {
        Surface(color = MaterialTheme.colorScheme.background) {
            HomeScreen(
                uiState = MainUiState(
                    settings = com.golpoton.synchronicity.data.model.AppSettings(
                        smbConfig = com.golpoton.synchronicity.data.model.SmbConfig(
                            host = "192.168.1.50",
                            shareName = "NAS_Share"
                        ),
                        folderMappings = listOf(
                            FolderMapping(
                                localPath = "/storage/emulated/0/DCIM/Camera",
                                remoteShareName = "NAS_Share",
                                remoteRelativePath = "Photos/Phone"
                            ),
                            FolderMapping(
                                localPath = "/storage/9016-4EF8/DCIM/Camera",
                                remoteShareName = "Disk2",
                                remoteRelativePath = "Photos/SD_Card"
                            )
                        ),
                        lastSuccessfulSyncTimestampMs = 1_795_788_000_000L,
                        lastSyncStatus = SyncResultStatus.SUCCESS,
                        lastSyncMessage = "Uploaded 42 files (23.3 MB)."
                    ),
                    environment = com.golpoton.synchronicity.ui.EnvironmentStatus(
                        hasStoragePermission = true,
                        hasNotificationPermission = true,
                        isOnWifi = true,
                        currentWifiSsid = "Home-WiFi"
                    )
                ),
                onSyncNow = {},
                onPauseSync = {},
                onResumeSync = {},
                onOpenSettings = {},
                onRequestStoragePermission = {},
                onRequestNotificationPermission = {}
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true)
@Composable
private fun HomeScreenDarkPreview() {
    com.golpoton.synchronicity.ui.theme.SynchronicityTheme(themeMode = ThemeMode.DARK) {
        Surface(color = MaterialTheme.colorScheme.background) {
            HomeScreen(
                uiState = MainUiState(
                    settings = com.golpoton.synchronicity.data.model.AppSettings(
                        smbConfig = com.golpoton.synchronicity.data.model.SmbConfig(
                            host = "192.168.1.50",
                            shareName = "NAS_Share"
                        ),
                        folderMappings = listOf(
                            FolderMapping(
                                localPath = "/storage/emulated/0/DCIM/Camera",
                                remoteShareName = "NAS_Share",
                                remoteRelativePath = "Photos/Phone"
                            )
                        ),
                        lastSuccessfulSyncTimestampMs = 1_795_788_000_000L,
                        lastSyncStatus = SyncResultStatus.SUCCESS,
                        lastSyncMessage = "Uploaded 42 files (23.3 MB).",
                        themeMode = ThemeMode.DARK
                    ),
                    environment = com.golpoton.synchronicity.ui.EnvironmentStatus(
                        hasStoragePermission = true,
                        hasNotificationPermission = true,
                        isOnWifi = true,
                        currentWifiSsid = "Home-WiFi"
                    )
                ),
                onSyncNow = {},
                onPauseSync = {},
                onResumeSync = {},
                onOpenSettings = {},
                onRequestStoragePermission = {},
                onRequestNotificationPermission = {}
            )
        }
    }
}
