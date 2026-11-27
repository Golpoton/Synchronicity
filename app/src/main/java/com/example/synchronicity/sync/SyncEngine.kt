package com.example.synchronicity.sync

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.example.synchronicity.data.local.SettingsRepository
import com.example.synchronicity.data.local.SyncedFileDao
import com.example.synchronicity.data.local.SyncedFileEntity
import com.example.synchronicity.data.model.FolderMapping
import com.example.synchronicity.data.model.MediaFilter
import com.example.synchronicity.data.model.SyncResultStatus
import com.example.synchronicity.data.smb.SmbClientManager
import com.example.synchronicity.data.smb.SmbUploadOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/** Live progress snapshot observed by the HomeScreen during an active sync run. */
data class SyncProgressState(
    val isRunning: Boolean = false,
    val phaseText: String = "",
    val currentFile: String = "",
    val processedCount: Int = 0,
    val totalCount: Int = 0
)

/**
 * Core synchronization orchestrator.
 *
 * Guarantees:
 * - Mutual exclusion via [syncMutex] so overlapping triggers never race.
 * - Runs only after verifying storage permission, configuration, and LAN/Wi-Fi eligibility.
 * - Incremental transfer: skips files already verified in Room with matching size & mtime.
 * - Safe auto-deletion: re-verifies remote existence & byte size directly on SMB immediately
 *   before deleting any local file, ensuring an unbacked-up file is never deleted.
 */
class SyncEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val syncedFileDao: SyncedFileDao,
    private val smbClientManager: SmbClientManager,
    private val networkMonitor: NetworkMonitor,
    private val notificationHelper: NotificationHelper
) {
    private val syncMutex = Mutex()

    private val _progressState = MutableStateFlow(SyncProgressState())
    val progressState: StateFlow<SyncProgressState> = _progressState.asStateFlow()

    /**
     * Executes a full incremental backup + safe cleanup cycle across all enabled folder mappings.
     *
     * @param isManual True when triggered explicitly by the user (records skipped-network notices).
     */
    suspend fun runSync(isManual: Boolean = false): SyncResultStatus = withContext(Dispatchers.IO) {
        if (!syncMutex.tryLock()) {
            return@withContext SyncResultStatus.SUCCESS
        }

        try {
            val now = System.currentTimeMillis()
            val settings = settingsRepository.getCurrentSettings()

            // 1. Verify "All Files Access" permission
            if (!Environment.isExternalStorageManager()) {
                val msg = "Chybí oprávnění Přístup ke všem souborům."
                settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                return@withContext SyncResultStatus.SKIPPED_PERMISSION
            }

            // 2. Verify server host and at least one enabled folder mapping with a target share
            val enabledMappings = settings.folderMappings.filter {
                it.enabled && it.effectiveShareName(settings.smbConfig.shareName).isNotBlank()
            }
            if (settings.smbConfig.host.isBlank() || enabledMappings.isEmpty()) {
                val msg = "Nastavte SMB server a alespoň jednu synchronizovanou složku."
                settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NO_CONFIG, msg, 0, 0, 0L)
                return@withContext SyncResultStatus.SKIPPED_NO_CONFIG
            }

            // 3. Enforce Wi-Fi / LAN (and optional Home SSID) restriction
            when (val netCheck = networkMonitor.checkSyncNetworkEligibility(settings)) {
                NetworkCheckResult.Allowed -> Unit
                NetworkCheckResult.NotOnLocalNetwork -> {
                    val msg = "Telefon není připojen k místní Wi-Fi/LAN síti."
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NETWORK, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_NETWORK
                }
                NetworkCheckResult.LocationServiceDisabled -> {
                    val msg = "Pro ověření domácí Wi-Fi (SSID) musí být v telefonu zapnutá Poloha (GPS)."
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_PERMISSION
                }
                NetworkCheckResult.LocationPermissionRequired -> {
                    val msg = "Pro ověření domácí Wi-Fi (SSID) chybí oprávnění k poloze."
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_PERMISSION
                }
                is NetworkCheckResult.WrongWifiSsid -> {
                    val actual = netCheck.currentSsid ?: "neznámá Wi-Fi"
                    val msg = "Připojeno k '$actual', čeká se na domácí '${netCheck.expectedSsid}'."
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NETWORK, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_NETWORK
                }
            }

            _progressState.value = SyncProgressState(
                isRunning = true,
                phaseText = "Skenování lokálních souborů…"
            )

            // Group mappings by target SMB share so each share reuses a single SMB session
            val mappingsByShare = enabledMappings.groupBy {
                it.effectiveShareName(settings.smbConfig.shareName)
            }

            var uploadedCount = 0
            var uploadedBytes = 0L
            var deletedCount = 0

            val pendingByShare = mappingsByShare.mapValues { (shareName, mappings) ->
                collectPendingFiles(shareName, mappings)
            }
            val totalPending = pendingByShare.values.sumOf { it.size }
            var globalProcessed = 0

            for ((shareName, shareMappings) in mappingsByShare) {
                val shareHandleResult = smbClientManager.openShareSession(settings.smbConfig, shareOverride = shareName)
                if (shareHandleResult.isFailure) {
                    val err = shareHandleResult.exceptionOrNull()?.localizedMessage
                        ?: "Nepodařilo se připojit k SMB sdílení '$shareName'."
                    settingsRepository.recordSyncResult(now, SyncResultStatus.ERROR, err, uploadedCount, deletedCount, uploadedBytes)
                    return@withContext SyncResultStatus.ERROR
                }

                shareHandleResult.getOrThrow().use { handle ->
                    val diskShare = handle.diskShare
                    val pendingItems = pendingByShare[shareName].orEmpty()

                    // Upload all new or modified files atomically
                    for (item in pendingItems) {
                        globalProcessed++
                        _progressState.value = SyncProgressState(
                            isRunning = true,
                            phaseText = "Nahrávání ($globalProcessed/$totalPending) → $shareName",
                            currentFile = item.file.name,
                            processedCount = globalProcessed - 1,
                            totalCount = totalPending
                        )

                        val capturedAtMs = PhotoMetadataHelper.extractCaptureTimestampMs(item.file)
                        val desiredRemotePath = PhotoMetadataHelper.computeRemoteRelativePath(
                            mapping = item.mapping,
                            rootDir = item.rootDir,
                            file = item.file,
                            capturedAtMs = capturedAtMs
                        )

                        val result = smbClientManager.uploadFileSafely(
                            diskShare = diskShare,
                            localFile = item.file,
                            desiredRelativePath = desiredRemotePath
                        )

                        syncedFileDao.upsert(
                            SyncedFileEntity(
                                id = item.existingEntityId ?: 0L,
                                mappingId = item.mapping.id,
                                localPath = item.file.absolutePath,
                                fileName = item.file.name,
                                fileSize = item.file.length(),
                                lastModifiedMs = item.file.lastModified(),
                                capturedAtMs = capturedAtMs,
                                remoteShare = shareName,
                                remotePath = result.finalRemotePath,
                                syncedAtMs = System.currentTimeMillis(),
                                verifiedOnServer = true
                            )
                        )

                        if (result.outcome == SmbUploadOutcome.UPLOADED) {
                            uploadedCount++
                            uploadedBytes += item.file.length()
                        }
                    }

                    // Auto-delete old files ONLY after double-verifying them directly on the SMB server
                    if (settings.autoDeleteEnabled) {
                        _progressState.value = SyncProgressState(
                            isRunning = true,
                            phaseText = "Kontrola starých zálohovaných souborů ($shareName)…"
                        )
                        val cutoffMs = System.currentTimeMillis() - (settings.autoDeleteAfterDays * 86_400_000L)
                        val pathsToRescan = mutableListOf<String>()

                        for (mapping in shareMappings) {
                            val candidates = syncedFileDao.getDeletionCandidates(mapping.id, cutoffMs)
                            for (candidate in candidates) {
                                if (candidate.remoteShare != shareName) continue
                                val localFile = File(candidate.localPath)
                                if (!localFile.exists()) {
                                    syncedFileDao.deleteById(candidate.id)
                                    continue
                                }
                                // Skip if the local file was modified since it was recorded
                                if (localFile.length() != candidate.fileSize) {
                                    continue
                                }
                                val existsRemotely = smbClientManager.verifyRemoteFileExists(
                                    diskShare = diskShare,
                                    remoteRelativePath = candidate.remotePath,
                                    expectedSize = candidate.fileSize
                                )
                                if (existsRemotely && localFile.delete()) {
                                    syncedFileDao.deleteById(candidate.id)
                                    pathsToRescan.add(localFile.absolutePath)
                                    deletedCount++
                                }
                            }
                        }

                        // Notify Android MediaStore so deleted photos disappear from Gallery immediately
                        if (pathsToRescan.isNotEmpty()) {
                            MediaScannerConnection.scanFile(
                                context,
                                pathsToRescan.toTypedArray(),
                                null,
                                null
                            )
                        }
                    }
                }
            }

            val finishTime = System.currentTimeMillis()
            val message = buildSuccessMessage(uploadedCount, deletedCount, uploadedBytes)
            settingsRepository.recordSyncResult(
                timestampMs = finishTime,
                status = SyncResultStatus.SUCCESS,
                message = message,
                syncedCount = uploadedCount,
                deletedCount = deletedCount,
                syncedBytes = uploadedBytes
            )

            notificationHelper.showSyncCompletedNotification(
                uploadedCount = uploadedCount,
                deletedCount = deletedCount,
                uploadedBytes = uploadedBytes
            )

            SyncResultStatus.SUCCESS
        } catch (t: Throwable) {
            val err = t.localizedMessage ?: "Neočekávaná chyba při synchronizaci."
            settingsRepository.recordSyncResult(
                timestampMs = System.currentTimeMillis(),
                status = SyncResultStatus.ERROR,
                message = err,
                syncedCount = 0,
                deletedCount = 0,
                syncedBytes = 0L
            )
            SyncResultStatus.ERROR
        } finally {
            _progressState.value = SyncProgressState()
            syncMutex.unlock()
        }
    }

    /** Walks mapped directories and returns files that are new or changed since the last verified sync. */
    private suspend fun collectPendingFiles(
        shareName: String,
        mappings: List<FolderMapping>
    ): List<PendingUploadItem> {
        val pending = mutableListOf<PendingUploadItem>()
        for (mapping in mappings) {
            val rootDir = File(mapping.localPath)
            if (!rootDir.exists() || !rootDir.isDirectory) continue

            rootDir.walkTopDown()
                .onEnter { dir -> !dir.name.startsWith(".") }
                .filter { file ->
                    if (PhotoMetadataHelper.shouldSkipFile(file)) return@filter false
                    when (mapping.mediaFilter) {
                        MediaFilter.PHOTOS_AND_VIDEOS -> PhotoMetadataHelper.isMediaFile(file)
                        MediaFilter.ALL_FILES -> true
                    }
                }
                .forEach { file ->
                    val existing = syncedFileDao.findByLocalPathAndMapping(file.absolutePath, mapping.id)
                    val alreadySynced = existing != null &&
                        existing.verifiedOnServer &&
                        existing.fileSize == file.length() &&
                        existing.lastModifiedMs == file.lastModified() &&
                        existing.remoteShare == shareName

                    if (!alreadySynced) {
                        pending.add(
                            PendingUploadItem(
                                mapping = mapping,
                                rootDir = rootDir,
                                file = file,
                                existingEntityId = existing?.id
                            )
                        )
                    }
                }
        }
        return pending
    }

    private fun buildSuccessMessage(
        uploadedCount: Int,
        deletedCount: Int,
        uploadedBytes: Long
    ): String {
        return when {
            uploadedCount == 0 && deletedCount == 0 ->
                "Všechna data jsou aktuální, žádný nový soubor."
            uploadedCount > 0 && deletedCount > 0 ->
                "Nahráno $uploadedCount (${NotificationHelper.formatSize(uploadedBytes)}), smazáno $deletedCount starých."
            uploadedCount > 0 ->
                "Nahráno $uploadedCount souborů (${NotificationHelper.formatSize(uploadedBytes)})."
            else ->
                "Smazáno $deletedCount starých zálohovaných souborů."
        }
    }

    private data class PendingUploadItem(
        val mapping: FolderMapping,
        val rootDir: File,
        val file: File,
        val existingEntityId: Long?
    )
}
