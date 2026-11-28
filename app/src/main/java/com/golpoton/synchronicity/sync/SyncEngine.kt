package com.golpoton.synchronicity.sync

import android.content.Context
import android.media.MediaScannerConnection
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.PowerManager
import com.golpoton.synchronicity.R
import com.golpoton.synchronicity.data.local.SettingsRepository
import com.golpoton.synchronicity.data.local.SyncedFileDao
import com.golpoton.synchronicity.data.local.SyncedFileEntity
import com.golpoton.synchronicity.data.model.FolderMapping
import com.golpoton.synchronicity.data.model.MediaFilter
import com.golpoton.synchronicity.data.model.SyncResultStatus
import com.golpoton.synchronicity.data.smb.SmbClientManager
import com.golpoton.synchronicity.data.smb.SmbUploadOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Live progress snapshot observed by the HomeScreen during an active sync run. */
data class SyncProgressState(
    val isRunning: Boolean = false,
    val isPauseRequested: Boolean = false,
    val phaseText: String = "",
    val currentFile: String = "",
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val remainingPhotos: Int = 0,
    val remainingVideos: Int = 0,
    val remainingOtherFiles: Int = 0,
    val estimatedRemainingMs: Long? = null
)

private enum class PendingMediaKind {
    PHOTO,
    VIDEO,
    OTHER
}

private class SyncPausedException(message: String) : CancellationException(message)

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
    private val pauseRequested = AtomicBoolean(false)

    private val _progressState = MutableStateFlow(SyncProgressState())
    val progressState: StateFlow<SyncProgressState> = _progressState.asStateFlow()

    /** Signals any active sync run to pause safely at the next chunk/file boundary. */
    fun requestPause() {
        pauseRequested.set(true)
        if (_progressState.value.isRunning) {
            _progressState.value = _progressState.value.copy(
                isPauseRequested = true,
                phaseText = context.getString(R.string.sync_pausing)
            )
        }
    }

    /** Clears any pending pause flag before resuming synchronization. */
    fun clearPauseRequest() {
        pauseRequested.set(false)
    }

    /**
     * Executes a full incremental backup + safe cleanup cycle across all enabled folder mappings.
     *
     * @param isManual True when triggered explicitly by the user (records skipped-network notices).
     * @param onTransferStarted Optional hook invoked before network transfers begin (used by [SyncWorker]
     *   to promote background runs to a foreground service so Android does not kill long backups).
     */
    suspend fun runSync(
        isManual: Boolean = false,
        onTransferStarted: suspend () -> Unit = {}
    ): SyncResultStatus = withContext(Dispatchers.IO) {
        if (!syncMutex.tryLock()) {
            return@withContext SyncResultStatus.SUCCESS
        }

        var wakeLock: PowerManager.WakeLock? = null
        var wifiLock: WifiManager.WifiLock? = null
        var uploadedCount = 0
        var uploadedBytes = 0L
        var deletedCount = 0

        try {
            val now = System.currentTimeMillis()
            val settings = settingsRepository.getCurrentSettings()

            if (settings.isSyncPaused || pauseRequested.get()) {
                settingsRepository.recordSyncResult(
                    timestampMs = now,
                    status = SyncResultStatus.PAUSED,
                    message = context.getString(R.string.sync_is_paused),
                    syncedCount = 0,
                    deletedCount = 0,
                    syncedBytes = 0L
                )
                return@withContext SyncResultStatus.PAUSED
            }

            // 1. Verify "All Files Access" permission
            if (!Environment.isExternalStorageManager()) {
                val msg = context.getString(R.string.sync_missing_storage_perm)
                settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                return@withContext SyncResultStatus.SKIPPED_PERMISSION
            }

            // 2. Verify server host and at least one enabled folder mapping with a target share
            val enabledMappings = settings.folderMappings.filter {
                it.enabled && it.effectiveShareName(settings.smbConfig.shareName).isNotBlank()
            }
            if (settings.smbConfig.host.isBlank() || enabledMappings.isEmpty()) {
                val msg = context.getString(R.string.sync_missing_config)
                settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NO_CONFIG, msg, 0, 0, 0L)
                return@withContext SyncResultStatus.SKIPPED_NO_CONFIG
            }

            // 3. Enforce Wi-Fi / LAN (and optional Home SSID) restriction
            when (val netCheck = networkMonitor.checkSyncNetworkEligibility(settings)) {
                NetworkCheckResult.Allowed -> Unit
                NetworkCheckResult.NotOnLocalNetwork -> {
                    val msg = context.getString(R.string.sync_not_on_local_network)
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NETWORK, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_NETWORK
                }
                NetworkCheckResult.LocationServiceDisabled -> {
                    val msg = context.getString(R.string.sync_location_disabled)
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_PERMISSION
                }
                NetworkCheckResult.LocationPermissionRequired -> {
                    val msg = context.getString(R.string.sync_location_perm_missing)
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_PERMISSION, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_PERMISSION
                }
                is NetworkCheckResult.WrongWifiSsid -> {
                    val actual = netCheck.currentSsid ?: context.getString(R.string.sync_unknown_wifi)
                    val msg = context.getString(R.string.sync_wrong_wifi, actual, netCheck.expectedSsid)
                    if (isManual) {
                        settingsRepository.recordSyncResult(now, SyncResultStatus.SKIPPED_NETWORK, msg, 0, 0, 0L)
                    }
                    return@withContext SyncResultStatus.SKIPPED_NETWORK
                }
            }

            _progressState.value = SyncProgressState(
                isRunning = true,
                phaseText = context.getString(R.string.sync_scanning_files)
            )

            // Group mappings by target SMB share so each share reuses a single SMB session
            val mappingsByShare = enabledMappings.groupBy {
                it.effectiveShareName(settings.smbConfig.shareName)
            }

            val pendingByShare = mappingsByShare.mapValues { (shareName, mappings) ->
                collectPendingFiles(shareName, mappings)
            }
            checkPauseOrCancel()
            val allPending = pendingByShare.values.flatten()
            val totalPending = allPending.size
            var remainingPhotos = allPending.count { it.kind == PendingMediaKind.PHOTO }
            var remainingVideos = allPending.count { it.kind == PendingMediaKind.VIDEO }
            var remainingOther = allPending.count { it.kind == PendingMediaKind.OTHER }
            var remainingPhotoBytes = allPending.filter { it.kind == PendingMediaKind.PHOTO }.sumOf { it.fileSize }
            var remainingVideoBytes = allPending.filter { it.kind == PendingMediaKind.VIDEO }.sumOf { it.fileSize }
            var remainingOtherBytes = allPending.filter { it.kind == PendingMediaKind.OTHER }.sumOf { it.fileSize }

            var measuredPhotoCount = 0
            var measuredPhotoMs = 0L
            var measuredVideoCount = 0
            var measuredVideoMs = 0L
            var measuredOtherCount = 0
            var measuredOtherMs = 0L
            var measuredBytesTotal = 0L
            var measuredDurationTotalMs = 0L

            fun computeEstimatedRemainingMs(): Long? {
                if (remainingPhotos == 0 && remainingVideos == 0 && remainingOther == 0) return 0L
                val bytesPerMs = if (measuredDurationTotalMs > 0L && measuredBytesTotal > 0L) {
                    measuredBytesTotal.toDouble() / measuredDurationTotalMs.toDouble()
                } else {
                    null
                }

                var totalEst = 0.0
                var hasAnyEstimate = false

                if (remainingPhotos > 0) {
                    if (measuredPhotoCount > 0) {
                        totalEst += remainingPhotos * (measuredPhotoMs.toDouble() / measuredPhotoCount)
                        hasAnyEstimate = true
                    } else if (bytesPerMs != null && bytesPerMs > 0.0) {
                        totalEst += remainingPhotoBytes / bytesPerMs
                        hasAnyEstimate = true
                    }
                }
                if (remainingVideos > 0) {
                    if (measuredVideoCount > 0) {
                        totalEst += remainingVideos * (measuredVideoMs.toDouble() / measuredVideoCount)
                        hasAnyEstimate = true
                    } else if (bytesPerMs != null && bytesPerMs > 0.0) {
                        totalEst += remainingVideoBytes / bytesPerMs
                        hasAnyEstimate = true
                    }
                }
                if (remainingOther > 0) {
                    if (measuredOtherCount > 0) {
                        totalEst += remainingOther * (measuredOtherMs.toDouble() / measuredOtherCount)
                        hasAnyEstimate = true
                    } else if (bytesPerMs != null && bytesPerMs > 0.0) {
                        totalEst += remainingOtherBytes / bytesPerMs
                        hasAnyEstimate = true
                    }
                }

                return if (hasAnyEstimate) totalEst.toLong().coerceAtLeast(1000L) else null
            }

            var globalProcessed = 0
            var lastNotificationUpdateMs = 0L

            if (totalPending > 0) {
                _progressState.value = SyncProgressState(
                    isRunning = true,
                    isPauseRequested = pauseRequested.get(),
                    phaseText = context.resources.getQuantityString(
                        R.plurals.sync_preparing_transfer,
                        totalPending,
                        totalPending
                    ),
                    processedCount = 0,
                    totalCount = totalPending,
                    remainingPhotos = remainingPhotos,
                    remainingVideos = remainingVideos,
                    remainingOtherFiles = remainingOther,
                    estimatedRemainingMs = null
                )
            }

            // Only hold CPU/Wi-Fi locks and promote to a foreground service if there is work to perform.
            if (totalPending > 0 || settings.autoDeleteEnabled) {
                onTransferStarted()
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = powerManager?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Synchronicity:SyncWakeLock"
                )?.apply {
                    setReferenceCounted(false)
                    // 6-hour safety cap so a crash/anr can never leave a wake lock held indefinitely
                    acquire(6 * 60 * 60 * 1000L)
                }

                val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wifiLock = wifiManager?.createWifiLock(
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
                    "Synchronicity:SyncWifiLock"
                )?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }

            for ((shareName, shareMappings) in mappingsByShare) {
                val shareHandleResult = smbClientManager.openShareSession(settings.smbConfig, shareOverride = shareName)
                if (shareHandleResult.isFailure) {
                    val err = shareHandleResult.exceptionOrNull()?.localizedMessage
                        ?: context.getString(R.string.sync_share_connect_error, shareName)
                    settingsRepository.recordSyncResult(now, SyncResultStatus.ERROR, err, uploadedCount, deletedCount, uploadedBytes)
                    return@withContext SyncResultStatus.ERROR
                }

                shareHandleResult.getOrThrow().use { handle ->
                    val diskShare = handle.diskShare
                    val pendingItems = pendingByShare[shareName].orEmpty()

                    // Upload all new or modified files atomically
                    for (item in pendingItems) {
                        checkPauseOrCancel()

                        globalProcessed++
                        _progressState.value = SyncProgressState(
                            isRunning = true,
                            isPauseRequested = pauseRequested.get(),
                            phaseText = context.getString(
                                R.string.sync_uploading_progress,
                                globalProcessed,
                                totalPending,
                                shareName
                            ),
                            currentFile = item.file.name,
                            processedCount = globalProcessed - 1,
                            totalCount = totalPending,
                            remainingPhotos = remainingPhotos,
                            remainingVideos = remainingVideos,
                            remainingOtherFiles = remainingOther,
                            estimatedRemainingMs = computeEstimatedRemainingMs()
                        )

                        val nowMs = System.currentTimeMillis()
                        if (globalProcessed == 1 || globalProcessed == totalPending || nowMs - lastNotificationUpdateMs >= 1500L) {
                            lastNotificationUpdateMs = nowMs
                            notificationHelper.updateForegroundProgress(
                                processed = globalProcessed - 1,
                                total = totalPending,
                                currentFile = item.file.name
                            )
                        }

                        val capturedAtMs = PhotoMetadataHelper.extractCaptureTimestampMs(item.file)
                        val desiredRemotePath = PhotoMetadataHelper.computeRemoteRelativePath(
                            mapping = item.mapping,
                            rootDir = item.rootDir,
                            file = item.file,
                            capturedAtMs = capturedAtMs
                        )

                        val coroutineCtx = currentCoroutineContext()
                        val uploadStartMs = System.currentTimeMillis()
                        val result = smbClientManager.uploadFileSafely(
                            diskShare = diskShare,
                            localFile = item.file,
                            desiredRelativePath = desiredRemotePath,
                            shouldAbort = {
                                pauseRequested.get() || !coroutineCtx.let {
                                    runCatching { it.ensureActive() }.isSuccess
                                }
                            }
                        )
                        val uploadElapsedMs = (System.currentTimeMillis() - uploadStartMs).coerceAtLeast(1L)
                        checkPauseOrCancel()

                        syncedFileDao.upsert(
                            SyncedFileEntity(
                                id = item.existingEntityId ?: 0L,
                                mappingId = item.mapping.id,
                                localPath = item.file.absolutePath,
                                fileName = item.file.name,
                                fileSize = item.fileSize,
                                lastModifiedMs = item.file.lastModified(),
                                capturedAtMs = capturedAtMs,
                                remoteShare = shareName,
                                remotePath = result.finalRemotePath,
                                syncedAtMs = System.currentTimeMillis(),
                                verifiedOnServer = true
                            )
                        )

                        // Decrement remaining counts and update per-category timing averages
                        when (item.kind) {
                            PendingMediaKind.PHOTO -> {
                                remainingPhotos = (remainingPhotos - 1).coerceAtLeast(0)
                                remainingPhotoBytes = (remainingPhotoBytes - item.fileSize).coerceAtLeast(0L)
                            }
                            PendingMediaKind.VIDEO -> {
                                remainingVideos = (remainingVideos - 1).coerceAtLeast(0)
                                remainingVideoBytes = (remainingVideoBytes - item.fileSize).coerceAtLeast(0L)
                            }
                            PendingMediaKind.OTHER -> {
                                remainingOther = (remainingOther - 1).coerceAtLeast(0)
                                remainingOtherBytes = (remainingOtherBytes - item.fileSize).coerceAtLeast(0L)
                            }
                        }

                        if (result.outcome == SmbUploadOutcome.UPLOADED) {
                            uploadedCount++
                            uploadedBytes += item.fileSize
                            measuredBytesTotal += item.fileSize
                            measuredDurationTotalMs += uploadElapsedMs
                            when (item.kind) {
                                PendingMediaKind.PHOTO -> {
                                    measuredPhotoCount++
                                    measuredPhotoMs += uploadElapsedMs
                                }
                                PendingMediaKind.VIDEO -> {
                                    measuredVideoCount++
                                    measuredVideoMs += uploadElapsedMs
                                }
                                PendingMediaKind.OTHER -> {
                                    measuredOtherCount++
                                    measuredOtherMs += uploadElapsedMs
                                }
                            }
                        }
                    }

                    // Auto-delete old files ONLY after double-verifying them directly on the SMB server
                    if (settings.autoDeleteEnabled) {
                        _progressState.value = SyncProgressState(
                            isRunning = true,
                            phaseText = context.getString(R.string.sync_checking_old_files, shareName)
                        )
                        val cutoffMs = System.currentTimeMillis() - (settings.autoDeleteAfterDays * 86_400_000L)
                        val pathsToRescan = mutableListOf<String>()

                        for (mapping in shareMappings) {
                            checkPauseOrCancel()
                            val candidates = syncedFileDao.getDeletionCandidates(mapping.id, cutoffMs)
                            for (candidate in candidates) {
                                checkPauseOrCancel()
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
        } catch (_: SyncPausedException) {
            withContext(NonCancellable) {
                settingsRepository.recordSyncResult(
                    timestampMs = System.currentTimeMillis(),
                    status = SyncResultStatus.PAUSED,
                    message = buildPausedMessage(uploadedCount, uploadedBytes),
                    syncedCount = uploadedCount,
                    deletedCount = deletedCount,
                    syncedBytes = uploadedBytes
                )
            }
            SyncResultStatus.PAUSED
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                val pausedByUser = pauseRequested.get() ||
                    runCatching { settingsRepository.getCurrentSettings().isSyncPaused }.getOrDefault(false)
                settingsRepository.recordSyncResult(
                    timestampMs = System.currentTimeMillis(),
                    status = if (pausedByUser) SyncResultStatus.PAUSED else SyncResultStatus.ERROR,
                    message = if (pausedByUser) {
                        buildPausedMessage(uploadedCount, uploadedBytes)
                    } else {
                        context.getString(R.string.sync_interrupted_by_system)
                    },
                    syncedCount = uploadedCount,
                    deletedCount = deletedCount,
                    syncedBytes = uploadedBytes
                )
            }
            throw ce
        } catch (t: Throwable) {
            val err = t.localizedMessage ?: context.getString(R.string.sync_unexpected_error)
            settingsRepository.recordSyncResult(
                timestampMs = System.currentTimeMillis(),
                status = SyncResultStatus.ERROR,
                message = err,
                syncedCount = uploadedCount,
                deletedCount = deletedCount,
                syncedBytes = uploadedBytes
            )
            SyncResultStatus.ERROR
        } finally {
            runCatching {
                if (wifiLock?.isHeld == true) wifiLock.release()
            }
            runCatching {
                if (wakeLock?.isHeld == true) wakeLock.release()
            }
            _progressState.value = SyncProgressState()
            syncMutex.unlock()
        }
    }

    private suspend fun checkPauseOrCancel() {
        if (pauseRequested.get()) {
            throw SyncPausedException(context.getString(R.string.sync_paused_by_user))
        }
        currentCoroutineContext().ensureActive()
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
                    if (pauseRequested.get()) {
                        throw SyncPausedException(context.getString(R.string.sync_paused_by_user))
                    }
                    val existing = syncedFileDao.findByLocalPathAndMapping(file.absolutePath, mapping.id)
                    val alreadySynced = existing != null &&
                        existing.verifiedOnServer &&
                        existing.fileSize == file.length() &&
                        existing.lastModifiedMs == file.lastModified() &&
                        existing.remoteShare == shareName

                    if (!alreadySynced) {
                        val kind = when {
                            PhotoMetadataHelper.isImageFile(file) -> PendingMediaKind.PHOTO
                            PhotoMetadataHelper.isVideoFile(file) -> PendingMediaKind.VIDEO
                            else -> PendingMediaKind.OTHER
                        }
                        pending.add(
                            PendingUploadItem(
                                mapping = mapping,
                                rootDir = rootDir,
                                file = file,
                                fileSize = file.length(),
                                kind = kind,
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
                context.getString(R.string.sync_result_up_to_date)
            uploadedCount > 0 && deletedCount > 0 ->
                context.getString(
                    R.string.sync_result_uploaded_and_deleted,
                    uploadedCount,
                    NotificationHelper.formatSize(uploadedBytes),
                    deletedCount
                )
            uploadedCount > 0 ->
                context.resources.getQuantityString(
                    R.plurals.sync_result_uploaded_only,
                    uploadedCount,
                    uploadedCount,
                    NotificationHelper.formatSize(uploadedBytes)
                )
            else ->
                context.resources.getQuantityString(
                    R.plurals.sync_result_deleted_only,
                    deletedCount,
                    deletedCount
                )
        }
    }

    private fun buildPausedMessage(uploadedCount: Int, uploadedBytes: Long): String {
        return if (uploadedCount > 0) {
            context.resources.getQuantityString(
                R.plurals.sync_result_paused_uploaded,
                uploadedCount,
                uploadedCount,
                NotificationHelper.formatSize(uploadedBytes)
            )
        } else {
            context.getString(R.string.sync_paused_by_user)
        }
    }

    private data class PendingUploadItem(
        val mapping: FolderMapping,
        val rootDir: File,
        val file: File,
        val fileSize: Long,
        val kind: PendingMediaKind,
        val existingEntityId: Long?
    )
}
