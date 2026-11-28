package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig

/**
 * 每日自動同步排程器契約 (Domain Port)。
 * 將背景排程實作 (WorkManager) 與領域及 UI 層徹底解耦。
 */
interface AutoSyncScheduler {

    /**
     * 依 [config] 註冊或更新每日定期排程。
     */
    fun scheduleDaily(config: AutoSyncConfig)

    /**
     * 取消既有的每日定期排程。
     */
    fun cancelDaily()

    /**
     * 立即觸發一次手動背景同步任務（用於設定頁立即執行與測試）。
     */
    fun triggerImmediate()
}
