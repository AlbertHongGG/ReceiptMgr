package com.receiptmgr.app.domain.service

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
     * 將單張發票表頭傳輸至 EquityTracker 進行記帳（優先使用本地明細快取，無快取則保底合成）。
     */
    suspend fun exportToEquityTracker(
        header: InvoiceHeader,
        exportMode: ExportMode = ExportMode.FORCE_INSERT
    ): ExportItemOutcome

    /**
     * 將多張發票明細以無頭批次方式匯入 EquityTracker。
     */
    suspend fun exportBatchToEquityTracker(
        details: List<InvoiceDetail>,
        exportMode: ExportMode = ExportMode.DEDUPLICATE
    ): BatchExportResult
}
