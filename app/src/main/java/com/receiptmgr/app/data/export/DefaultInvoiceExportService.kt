package com.receiptmgr.app.data.export

import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerPayloadMapper
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.service.InvoiceExportService
import com.receiptmgr.app.domain.service.ReceiptTransport

/**
 * 預設發票外部匯出服務實作 (純 JVM 邏輯，不依賴 Android Context)。
 */
class DefaultInvoiceExportService(
    private val transport: ReceiptTransport,
    private val invoiceLocalDataSource: InvoiceLocalDataSource,
    private val exportRecordRepository: ExportRecordRepository
) : InvoiceExportService {

    override suspend fun exportToEquityTracker(detail: InvoiceDetail): ExportItemOutcome {
        val batchResult = exportBatchToEquityTracker(listOf(detail))
        if (batchResult.fatalError != null) {
            return ExportItemOutcome.Failed(batchResult.fatalError)
        }
        return batchResult.items.firstOrNull()?.outcome
            ?: ExportItemOutcome.Failed("未收到記帳軟體回執")
    }

    override suspend fun exportToEquityTracker(header: InvoiceHeader): ExportItemOutcome {
        val cachedDetail = invoiceLocalDataSource.getInvoiceDetail(header.invNum)
        val detailToExport = cachedDetail ?: InvoiceDetail(
            invNum = header.invNum,
            invPeriod = header.invPeriod,
            sellerName = header.sellerName,
            sellerBan = header.sellerBan,
            sellerAddress = header.sellerAddress,
            amount = header.amount,
            invDate = header.invDate,
            invoiceTime = header.invoiceTime,
            cardNo = header.cardNo,
            items = emptyList()
        )
        return exportToEquityTracker(detailToExport)
    }

    override suspend fun exportBatchToEquityTracker(details: List<InvoiceDetail>): BatchExportResult {
        if (details.isEmpty()) {
            return BatchExportResult(items = emptyList())
        }

        val payloads = details.map { EquityTrackerPayloadMapper.toDto(it) }
        val result = transport.sendBatch(payloads)

        if (result.fatalError == null) {
            for (itemResult in result.items) {
                val detail = details.getOrNull(itemResult.index) ?: continue
                if (itemResult.outcome.isDelivered) {
                    exportRecordRepository.markExported(detail.invNum, ExportTarget.EQUITY_TRACKER)
                }
            }
        }

        return result
    }
}
