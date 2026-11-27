package com.example.synchronicity.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.synchronicity.SynchronicityApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Internal broadcast receiver handling the "Pozastavit" action button
 * on the foreground synchronization notification.
 */
class SyncActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_PAUSE_SYNC) return

        val pendingResult = goAsync()
        val app = context.applicationContext as? SynchronicityApp
        if (app == null) {
            pendingResult.finish()
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.settingsRepository.setSyncPaused(true)
                app.container.syncEngine.requestPause()
                app.container.syncScheduler.cancelAllSyncWork()
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE_SYNC = "com.example.synchronicity.action.PAUSE_SYNC"
    }
}
