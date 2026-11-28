package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.backup.BackupExportSummary
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import java.io.InputStream
import java.io.OutputStream

/**
 * 發票統一備份服務契約 (Domain Port)。
 * 涵蓋每日自動私有快照、完整檔案匯出與驗證合併匯入。
 */
interface InvoiceBackupService {

    /**
     * 針對背景自動同步取得的新發票寫入 App 私有目錄每日快照。
     */
    suspend fun backupInvoices(invoices: List<InvoiceDetail>): Result<String>

    /**
     * 取得目前本地 SQLite 發票備份統計。
     */
    suspend fun getLocalBackupStats(): LocalBackupStats

    /**
     * 將本地完整發票庫（表頭、品項、匯出紀錄）序列化為標準 JSON 寫入 [outputStream]。
     */
    suspend fun exportAllToStream(outputStream: OutputStream): Result<BackupExportSummary>

    /**
     * 自 [inputStream] 讀取並驗證備份檔，產生匯入預覽摘要（不寫入資料庫）。
     */
    suspend fun previewImportFromStream(inputStream: InputStream): Result<BackupImportPreview>

    /**
     * 將已驗證之 [archive] 以 ACID 智慧無損合併寫入本地資料庫並刷新快取。
     */
    suspend fun importArchive(archive: InvoiceBackupArchive): Result<BackupImportSummary>
}
