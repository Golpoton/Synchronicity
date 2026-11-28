package com.golpoton.synchronicity.sync

import android.content.Context
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.golpoton.synchronicity.data.model.AppSettings
import com.golpoton.synchronicity.data.model.MediaFilter
import com.golpoton.synchronicity.data.model.SyncFrequencyMode
import java.util.concurrent.TimeUnit

/**
 * Configures WorkManager jobs for periodic backups, delayed MediaStore triggers, and manual runs.
 */
class SyncScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    /** Applies the active [AppSettings] schedule, or cancels background jobs if unconfigured. */
    fun applySchedule(settings: AppSettings) {
        val hasEnabledMappings = settings.folderMappings.any {
            it.enabled && it.effectiveShareName(settings.smbConfig.shareName).isNotBlank()
        }
        if (settings.isSyncPaused || settings.smbConfig.host.isBlank() || !hasEnabledMappings) {
            workManager.cancelUniqueWork(UNIQUE_PERIODIC_SYNC)
            workManager.cancelUniqueWork(UNIQUE_MEDIA_TRIGGER_SYNC)
            return
        }

        when (settings.frequencyMode) {
            SyncFrequencyMode.PERIODIC -> {
                workManager.cancelUniqueWork(UNIQUE_MEDIA_TRIGGER_SYNC)
                schedulePeriodic(intervalHours = settings.intervalHours.toLong())
            }

            SyncFrequencyMode.ON_NEW_FILE_DELAYED -> {
                scheduleMediaTriggerOnly(delayMinutes = settings.immediateDelayMinutes)
                // Keep a lightweight 6h fallback periodic job for non-MediaStore arbitrary files
                val hasGeneralFiles = settings.folderMappings.any {
                    it.enabled && it.mediaFilter == MediaFilter.ALL_FILES
                }
                if (hasGeneralFiles) {
                    schedulePeriodic(intervalHours = 6L)
                } else {
                    workManager.cancelUniqueWork(UNIQUE_PERIODIC_SYNC)
                }
            }
        }
    }

    private fun schedulePeriodic(intervalHours: Long) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build()

        val request = PeriodicWorkRequestBuilder<SyncWorker>(intervalHours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_SYNC,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /**
     * Schedules a one-shot job triggered when new images/videos appear in MediaStore,
     * waiting [delayMinutes] so short-lived temporary photos can be deleted before upload.
     */
    fun scheduleMediaTriggerOnly(delayMinutes: Int) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(delayMinutes.toLong(), TimeUnit.MINUTES)
            .setTriggerContentMaxDelay((delayMinutes + 10).toLong(), TimeUnit.MINUTES)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(SyncWorker.KEY_IS_MEDIA_TRIGGER to true))
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_MEDIA_TRIGGER_SYNC,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Enqueues an expedited one-off synchronization triggered explicitly by the user. */
    fun triggerManualSyncNow() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(workDataOf(SyncWorker.KEY_IS_MANUAL to true))
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_MANUAL_SYNC,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /** Cancels all active and scheduled WorkManager synchronization jobs. */
    fun cancelAllSyncWork() {
        workManager.cancelUniqueWork(UNIQUE_MANUAL_SYNC)
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_SYNC)
        workManager.cancelUniqueWork(UNIQUE_MEDIA_TRIGGER_SYNC)
    }

    companion object {
        private const val UNIQUE_PERIODIC_SYNC = "synchronicity_periodic_sync"
        private const val UNIQUE_MEDIA_TRIGGER_SYNC = "synchronicity_media_trigger_sync"
        private const val UNIQUE_MANUAL_SYNC = "synchronicity_manual_sync"
    }
}
