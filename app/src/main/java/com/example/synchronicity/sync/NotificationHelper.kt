package com.example.synchronicity.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.synchronicity.MainActivity
import com.example.synchronicity.R
import java.util.Locale

/**
 * Manages notification channels and displays foreground progress & completion summary notifications.
 */
class NotificationHelper(private val context: Context) {

    /** Creates the progress and results notification channels if they do not exist yet. */
    fun ensureChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val resultsChannel = NotificationChannel(
            CHANNEL_SYNC_RESULTS,
            context.getString(R.string.notif_channel_results_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_results_desc)
        }

        val progressChannel = NotificationChannel(
            CHANNEL_SYNC_PROGRESS,
            context.getString(R.string.notif_channel_progress_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_progress_desc)
        }

        manager.createNotificationChannel(resultsChannel)
        manager.createNotificationChannel(progressChannel)
    }

    /** Builds an ongoing notification required when WorkManager runs in expedited/foreground mode. */
    fun buildForegroundNotification(
        message: String = context.getString(R.string.notif_fg_default_msg),
        processed: Int = 0,
        total: Int = 0
    ): Notification {
        ensureChannels()
        val title = if (total > 0) "Synchronicity ($processed/$total)" else "Synchronicity"
        val builder = NotificationCompat.Builder(context, CHANNEL_SYNC_PROGRESS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(createMainPendingIntent())
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.notif_action_pause),
                createPausePendingIntent()
            )

        if (total > 0) {
            builder.setProgress(total, processed.coerceIn(0, total), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    /** Updates the ongoing foreground progress notification if notification permission is granted. */
    fun updateForegroundProgress(processed: Int, total: Int, currentFile: String) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val text = if (currentFile.isNotBlank()) currentFile else context.getString(R.string.notif_fg_backing_up)
        val notification = buildForegroundNotification(
            message = text,
            processed = processed,
            total = total
        )
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_FOREGROUND, notification)
        }
    }

    /**
     * Shows a summary notification when at least one file was uploaded or deleted.
     * Silently skips if nothing changed or [Manifest.permission.POST_NOTIFICATIONS] is denied.
     */
    fun showSyncCompletedNotification(
        uploadedCount: Int,
        deletedCount: Int,
        uploadedBytes: Long
    ) {
        if (uploadedCount == 0 && deletedCount == 0) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannels()

        val parts = mutableListOf<String>()
        if (uploadedCount > 0) {
            parts.add(
                context.resources.getQuantityString(
                    R.plurals.notif_done_uploaded,
                    uploadedCount,
                    uploadedCount,
                    formatSize(uploadedBytes)
                )
            )
        }
        if (deletedCount > 0) {
            parts.add(
                context.resources.getQuantityString(
                    R.plurals.notif_done_deleted,
                    deletedCount,
                    deletedCount
                )
            )
        }
        val body = parts.joinToString(" • ")

        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC_RESULTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.notif_done_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(createMainPendingIntent())
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_RESULT, notification)
        }
    }

    private fun createPausePendingIntent(): PendingIntent {
        val intent = Intent(context, SyncActionReceiver::class.java).apply {
            action = SyncActionReceiver.ACTION_PAUSE_SYNC
        }
        return PendingIntent.getBroadcast(
            context,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createMainPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_SYNC_RESULTS = "sync_results"
        const val CHANNEL_SYNC_PROGRESS = "sync_progress"
        const val NOTIFICATION_ID_FOREGROUND = 1001
        const val NOTIFICATION_ID_RESULT = 1002

        /** Formats a byte count into a human-readable B / KB / MB / GB string. */
        fun formatSize(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.getDefault(), "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.getDefault(), "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.getDefault(), "%.2f GB", gb)
        }

        /** Formats an estimated remaining millisecond duration into a concise Czech string. */
        fun formatDuration(durationMs: Long): String {
            val totalSeconds = (durationMs / 1000L).coerceAtLeast(1L)
            if (totalSeconds < 60L) {
                return "~$totalSeconds s"
            }
            val totalMinutes = totalSeconds / 60L
            val remSeconds = totalSeconds % 60L
            if (totalMinutes < 60L) {
                return if (totalMinutes < 5L && remSeconds >= 10L) {
                    "~$totalMinutes min $remSeconds s"
                } else {
                    "~$totalMinutes min"
                }
            }
            val hours = totalMinutes / 60L
            val remMinutes = totalMinutes % 60L
            return if (remMinutes > 0L) "~$hours h $remMinutes min" else "~$hours h"
        }
    }
}
