package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader

/**
 * 發票外部系統匯出與連動記帳服務介面 (Domain Port)。
 */
interface InvoiceExportService {

    /**
     * 將單張發票完整明細傳輸至 EquityTracker 進行記帳。
     */
    suspend fun exportToEquityTracker(
        detail: InvoiceDetail,
        exportMode: ExportMode = ExportMode.FORCE_INSERT
    ): ExportItemOutcome

    /**
     * 將指定帳號之單張發票表頭傳輸至 EquityTracker 進行記帳（優先使用本地明細快取，無快取則以該帳號憑證即時補抓，失敗時表頭保底）。
     */
    suspend fun exportToEquityTracker(
        accountId: AccountId,
        header: InvoiceHeader,
        exportMode: ExportMode = ExportMode.FORCE_INSERT
    ): ExportItemOutcome

    /**
     * 將多張發票明細以無頭批次方式匯入 EquityTracker（原 Protocol v4 接口）。
     */
    suspend fun exportBatchToEquityTracker(
        details: List<InvoiceDetail>,
        exportMode: ExportMode = ExportMode.DEDUPLICATE
    ): BatchExportResult
}
