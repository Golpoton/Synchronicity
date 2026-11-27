package com.example.synchronicity.sync

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.synchronicity.SynchronicityApp
import com.example.synchronicity.data.model.SyncFrequencyMode
import com.example.synchronicity.data.model.SyncResultStatus

/**
 * WorkManager worker executing [SyncEngine.runSync] in the background or as a foreground service.
 */
class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as SynchronicityApp
        val isManual = inputData.getBoolean(KEY_IS_MANUAL, false)
        val isMediaTrigger = inputData.getBoolean(KEY_IS_MEDIA_TRIGGER, false)

        // Promote manual sync runs to a foreground dataSync service so Android doesn't throttle them
        if (isManual) {
            runCatching {
                setForeground(
                    ForegroundInfo(
                        NotificationHelper.NOTIFICATION_ID_FOREGROUND,
                        app.container.notificationHelper.buildForegroundNotification(),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                )
            }
        }

        val status = app.container.syncEngine.runSync(isManual = isManual)

        // Re-arm the MediaStore ContentUri trigger for the next new photo/video
        if (isMediaTrigger) {
            val settings = app.container.settingsRepository.getCurrentSettings()
            if (settings.frequencyMode == SyncFrequencyMode.ON_NEW_FILE_DELAYED) {
                app.container.syncScheduler.scheduleMediaTriggerOnly(settings.immediateDelayMinutes)
            }
        }

        return when (status) {
            SyncResultStatus.ERROR -> Result.retry()
            else -> Result.success()
        }
    }

    companion object {
        const val KEY_IS_MANUAL = "is_manual"
        const val KEY_IS_MEDIA_TRIGGER = "is_media_trigger"
    }
}
