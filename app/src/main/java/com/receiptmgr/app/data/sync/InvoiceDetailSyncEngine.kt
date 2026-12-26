package com.receiptmgr.app.data.sync

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import kotlinx.coroutines.flow.StateFlow

/**
 * 背景同步引擎狀態
 */
sealed interface SyncEngineStatus {
    data object Idle : SyncEngineStatus
    data class Syncing(
        val accountId: AccountId,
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
 * 所有同步方法均顯式綁定 [AccountId]，確保多帳號前後台併發零干擾。
 */
interface InvoiceDetailSyncEngine {

    /**
     * 排程執行指定帳號與期別之發票品項明細背景自動同步（UI 瀏覽期別時非同步預抓）
     */
    fun scheduleBackgroundSync(accountId: AccountId, period: BillingPeriod)

    /**
     * 立即以 P0 最高優先權同步指定帳號之單筆發票 (使用者點入收據明細時調用)
     */
    suspend fun fetchDetailImmediately(
        accountId: AccountId,
        invNum: String,
        invDate: String
    ): Result<InvoiceDetail>

    /**
     * 可等待之節流批次明細同步（供背景排程 Worker 確保指定帳號新發票明細落盤後再備份與匯出）。
     */
    suspend fun syncDetailsFor(
        accountId: AccountId,
        invoices: List<InvoiceHeader>
    ): DetailSyncBatchReport

    val syncStatus: StateFlow<SyncEngineStatus>

    /** 取消指定帳號進行中之背景同步任務（移除帳號時使用）。 */
    fun cancelForAccount(accountId: AccountId)

    /** 取消所有進行中之背景同步排程。 */
    fun cancelAll()
}
