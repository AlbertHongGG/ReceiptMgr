package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerReceiptPayloadDto

/**
 * 外部應用收據無頭批次傳輸介面 (Domain Port)。
 * 支援同步送達回執 (ACK)，供手動匯出與背景自動排程統一使用。
 */
interface ReceiptTransport {

    suspend fun sendBatch(
        payloads: List<EquityTrackerReceiptPayloadDto>,
        notifyTargetApp: Boolean = false
    ): BatchExportResult
}
