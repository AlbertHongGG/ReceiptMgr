package com.receiptmgr.app.data.sync

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import kotlinx.coroutines.flow.StateFlow

/**
 * 背景同步引擎狀態
 */
sealed interface SyncEngineStatus {
    object Idle : SyncEngineStatus
    data class Syncing(
        val period: BillingPeriod,
        val totalPending: Int,
        val processedCount: Int
    ) : SyncEngineStatus
}

/**
 * 可等待批次明細同步結果報告（供每日自動排程管線使用）。
 */
data class DetailSyncBatchReport(
    val syncedDetails: List<InvoiceDetail>,
    val failedInvNums: List<String>,
    val sessionExpired: Boolean = false
)

/**
 * 載具發票消費品項背景同步引擎介面 (InvoiceDetailSyncEngine)。
 */
interface InvoiceDetailSyncEngine {

    /**
     * 排程執行指定期別之發票品項明細背景自動同步（UI 瀏覽期別時非同步預抓）
     */
    fun scheduleBackgroundSync(period: BillingPeriod)

    /**
     * 立即以 P0 最高優先權同步單筆發票 (使用者點入收據明細時調用)
     */
    suspend fun fetchDetailImmediately(invNum: String, invDate: String): Result<InvoiceDetail>

    /**
     * 可等待之節流批次明細同步（供背景排程 Worker 確保新發票明細落盤後再備份與匯出）。
     * 已存在於本地 SQLite 的明細將直接命中回傳；尚未下載者以 400ms 節流向財政部拉取並持久化。
     */
    suspend fun syncDetailsFor(invoices: List<InvoiceHeader>): DetailSyncBatchReport

    /**
     * 當前背景同步狀態流
     */
    val syncStatus: StateFlow<SyncEngineStatus>

    /**
     * 取消所有進行中之背景同步排程 (例如登出或切換使用者時)
     */
    fun cancelAll()
}
