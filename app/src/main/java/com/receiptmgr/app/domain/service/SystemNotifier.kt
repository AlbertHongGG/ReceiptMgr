package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource

/**
 * 系統通知發送器契約 (Domain Port)。
 * 專責背景執行完成後之系統通知列推播與通知日誌同步記錄。
 */
interface SystemNotifier {

    fun ensureChannelsCreated()

    fun notifyAutoSyncResult(
        result: AutoSyncRunResult,
        triggerSource: AutoSyncTriggerSource
    )
}
