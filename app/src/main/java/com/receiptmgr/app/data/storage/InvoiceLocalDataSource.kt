package com.receiptmgr.app.data.storage

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary

/**
 * 多載具發票本地持久化資料源介面契約 (InvoiceLocalDataSource)。
 * 所有表頭、待同步佇列與儲存操作均顯式以 [AccountId] 隔離。
 */
interface InvoiceLocalDataSource {

    suspend fun getInvoicesByPeriod(accountId: AccountId, period: BillingPeriod): List<InvoiceHeader>

    suspend fun upsertInvoices(accountId: AccountId, period: BillingPeriod, invoices: List<InvoiceHeader>)

    suspend fun getPendingDetailInvoices(accountId: AccountId, period: BillingPeriod): List<Pair<String, String>>

    suspend fun getInvoiceDetail(invNum: String): InvoiceDetail?

    suspend fun hasInvoiceDetail(invNum: String): Boolean

    suspend fun saveInvoiceDetail(accountId: AccountId, detail: InvoiceDetail)

    suspend fun getPeriodSummary(accountId: AccountId, period: BillingPeriod): PeriodInvoiceSummary?

    suspend fun hasLocalArchive(accountId: AccountId, period: BillingPeriod): Boolean

    /** 刪除指定帳號底下的所有發票、明細（級聯）、匯出紀錄（級聯）與期別中繼資料。 */
    suspend fun deleteInvoicesByAccount(accountId: AccountId)

    /** 讀取全帳號、全期別發票表頭、品項明細與匯出紀錄，供完整備份匯出使用。 */
    suspend fun getAllInvoicesForBackup(): List<BackupInvoiceEntry>

    /** 單一 ACID 事務智慧無損合併匯入備份資料（永不降級既有明細，聯集匯出紀錄）。 */
    suspend fun importBackupEntries(entries: List<BackupInvoiceEntry>): BackupImportSummary

    /** 查詢本地發票備份統計（總張數與已含明細張數）。 */
    suspend fun getLocalBackupStats(): LocalBackupStats

    suspend fun clearAll()
}
