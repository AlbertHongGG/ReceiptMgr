package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary

/**
 * 多載具發票帳務倉儲介面 (InvoiceRepository)。
 * 所有查詢與快取操作均以 [AccountId] 明確隔離。
 */
interface InvoiceRepository {

    suspend fun getInvoiceHeaders(
        accountId: AccountId,
        period: BillingPeriod,
        forceRefresh: Boolean = false
    ): Result<PeriodInvoiceSummary>

    suspend fun getInvoiceDetail(
        accountId: AccountId,
        invNum: String,
        invDate: String,
        forceRefresh: Boolean = false
    ): Result<InvoiceDetail>

    fun clearCacheForAccount(accountId: AccountId)

    fun clearCache()
}
