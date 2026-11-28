package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import kotlinx.coroutines.flow.StateFlow

/**
 * 自動同步設定與執行紀錄倉儲契約 (Domain Port)。
 */
interface AutoSyncRepository {

    val configFlow: StateFlow<AutoSyncConfig>

    val lastRunRecordFlow: StateFlow<AutoSyncRunRecord?>

    suspend fun getCurrentConfig(): AutoSyncConfig

    suspend fun updateConfig(config: AutoSyncConfig)

    suspend fun saveLastRunRecord(record: AutoSyncRunRecord)
}
