package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.invoice.InvoiceDetail

/**
 * 發票本地備份服務契約 (Domain Port)。
 *
 * 現階段負責 App 內部結構化持久化與每日 JSON 快照備份，
 * 未來擴充外部匯出/匯入備份檔時可無痛擴展實作。
 */
interface InvoiceBackupService {

    /**
     * 針對本次同步取得的新發票執行本地備份。
     *
     * @param invoices 本次需備份之完整發票明細清單
     * @return 成功回傳備份檔案識別路徑，失敗回傳異常
     */
    suspend fun backupInvoices(invoices: List<InvoiceDetail>): Result<String>
}
