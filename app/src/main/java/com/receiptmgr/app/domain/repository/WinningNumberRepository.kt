package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome

/**
 * 統一發票中獎號碼倉庫契約介面。
 */
interface WinningNumberRepository {
    suspend fun getWinningNumbers(
        period: BillingPeriod,
        forceRefresh: Boolean = false
    ): Result<WinningNumberFetchOutcome>
}
