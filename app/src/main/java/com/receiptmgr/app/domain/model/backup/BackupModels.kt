package com.receiptmgr.app.domain.model.backup

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import kotlinx.serialization.Serializable

/**
 * 綁定帳號歸屬之發票完整明細值物件（供多帳號自動同步私有快照使用）。
 */
data class AccountInvoiceDetail(
    val accountId: AccountId,
    val detail: InvoiceDetail
)

/**
 * 備份檔中非敏感帳號中繼資料（嚴格排除任何密碼、Token 與 ss_me）。
 */
@Serializable
data class BackupAccountMeta(
    val accountId: String,
    val alias: String = "",
    val barcode: String
)

/**
 * 單張發票之外部匯出紀錄備份模型。
 */
@Serializable
data class BackupExportRecord(
    val target: String = ExportTarget.EQUITY_TRACKER.name,
    val exportedAtEpochMillis: Long
)

/**
 * 備份檔中單張發票完整封裝（帳號歸屬 + 表頭 + 明細狀態 + 品項 + 匯出紀錄）。
 */
@Serializable
data class BackupInvoiceEntry(
    val accountId: String,
    val invNum: String,
    val invPeriod: String,
    val sellerName: String,
    val sellerBan: String = "",
    val sellerAddress: String = "",
    val buyerBan: String = "",
    val amount: Int,
    val invDate: String,
    val invoiceTime: String = "",
    val cardNo: String = "",
    val hasDetail: Boolean = false,
    val items: List<InvoiceLineItem> = emptyList(),
    val exportRecords: List<BackupExportRecord> = emptyList()
)

/**
 * ReceiptMgr 多帳號統一版本化備份封存檔案契約 (Canonical Schema v2)。
 * 同時供「使用者手動完整匯出／匯入」與「每日自動同步私有快照」共用。
 */
@Serializable
data class InvoiceBackupArchive(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersion: String = "",
    val exportedAtEpochMillis: Long,
    val accounts: List<BackupAccountMeta> = emptyList(),
    val invoiceCount: Int,
    val invoices: List<BackupInvoiceEntry>
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
    }
}

/**
 * 本機 SQLite 備份現況統計（供設定頁精簡顯示）。
 */
data class LocalBackupStats(
    val totalInvoices: Int = 0,
    val detailedInvoices: Int = 0
)

/**
 * 匯出備份執行結果摘要。
 */
data class BackupExportSummary(
    val exportedInvoices: Int,
    val detailedInvoices: Int
)

/**
 * 匯入備份前之預覽摘要（供使用者確認後才寫入資料庫）。
 */
data class BackupImportPreview(
    val archive: InvoiceBackupArchive,
    val accountCount: Int,
    val totalInvoices: Int,
    val detailedInvoices: Int,
    val startPeriodLabel: String?,
    val endPeriodLabel: String?
)

/**
 * 匯入備份 ACID 智慧合併結果摘要。
 */
data class BackupImportSummary(
    val totalInArchive: Int,
    val newlyAddedCount: Int,
    val detailsUpgradedCount: Int,
    val skippedExistingCount: Int,
    val exportRecordsRestored: Int
) {
    fun toCompactToastMessage(): String {
        val parts = mutableListOf<String>()
        if (newlyAddedCount > 0) parts.add("新增 $newlyAddedCount 筆")
        if (detailsUpgradedCount > 0) parts.add("補齊明細 $detailsUpgradedCount 筆")
        if (parts.isEmpty()) {
            return "備份已同步（$skippedExistingCount 筆皆已存在）"
        }
        return "匯入完成：${parts.joinToString(" · ")}"
    }
}
