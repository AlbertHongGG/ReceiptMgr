package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome

/**
 * 統一發票中獎號碼倉庫契約介面。
 * 本地共用單一開獎資料庫，遠端查詢直接使用呼叫端指定之 [accountId]（當前登入帳號）。
 */
interface WinningNumberRepository {
    suspend fun getWinningNumbers(
        accountId: AccountId,
        period: BillingPeriod,
        forceRefresh: Boolean = false
    ): Result<WinningNumberFetchOutcome>
}
