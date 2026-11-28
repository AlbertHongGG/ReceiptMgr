package com.receiptmgr.app.domain.service

import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerReceiptPayloadDto
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode

/**
 * 外部應用收據無頭批次傳輸介面 (Domain Port)。
 */
interface ReceiptTransport {

    suspend fun sendBatch(
        payloads: List<EquityTrackerReceiptPayloadDto>,
        exportMode: ExportMode = ExportMode.DEDUPLICATE
    ): BatchExportResult
}
