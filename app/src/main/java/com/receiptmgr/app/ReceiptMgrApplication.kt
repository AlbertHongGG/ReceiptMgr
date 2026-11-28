package com.receiptmgr.app

import android.app.Application
import com.receiptmgr.app.di.AppContainer
import com.receiptmgr.app.di.DefaultAppContainer
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ReceiptMgrApplication : Application() {

    lateinit var appContainer: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appContainer = DefaultAppContainer(this)
        // 強制初始化全域通知控制器與系統通知頻道
        NotificationController.init(appContainer.notificationController)
        appContainer.systemNotifier.ensureChannelsCreated()

        // 啟動時確保已啟用的每日排程與 WorkManager 狀態一致
        appScope.launch {
            val config = appContainer.autoSyncRepository.getCurrentConfig()
            if (config.enabled) {
                appContainer.autoSyncScheduler.scheduleDaily(config)
            }
        }
    }
}
