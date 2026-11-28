package com.golpoton.synchronicity

import android.app.Application
import android.content.Context
import com.golpoton.synchronicity.data.local.AppDatabase
import com.golpoton.synchronicity.data.local.SettingsRepository
import com.golpoton.synchronicity.data.smb.LanServerDiscovery
import com.golpoton.synchronicity.data.smb.SmbClientManager
import com.golpoton.synchronicity.sync.NetworkMonitor
import com.golpoton.synchronicity.sync.NotificationHelper
import com.golpoton.synchronicity.sync.SyncEngine
import com.golpoton.synchronicity.sync.SyncScheduler

/**
 * Simple manual dependency-injection container shared across Activities, ViewModels, and Workers.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.getInstance(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val smbClientManager: SmbClientManager by lazy { SmbClientManager(appContext) }
    val lanServerDiscovery: LanServerDiscovery by lazy { LanServerDiscovery(appContext) }
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(appContext) }
    val notificationHelper: NotificationHelper by lazy { NotificationHelper(appContext) }
    val syncScheduler: SyncScheduler by lazy { SyncScheduler(appContext) }

    val syncEngine: SyncEngine by lazy {
        SyncEngine(
            context = appContext,
            settingsRepository = settingsRepository,
            syncedFileDao = database.syncedFileDao(),
            smbClientManager = smbClientManager,
            networkMonitor = networkMonitor,
            notificationHelper = notificationHelper
        )
    }
}

/**
 * Application entry point that initializes notification channels on startup.
 */
class SynchronicityApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.notificationHelper.ensureChannels()
    }
}
