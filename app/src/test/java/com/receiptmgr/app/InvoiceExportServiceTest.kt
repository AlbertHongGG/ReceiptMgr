package com.receiptmgr.app

import com.receiptmgr.app.data.export.DefaultInvoiceExportService
import com.receiptmgr.app.data.repository.ExportRecordRepositoryImpl
import com.receiptmgr.app.data.storage.ExportRecordLocalDataSource
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportItemResult
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerReceiptPayloadDto
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.service.ReceiptTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceExportServiceTest {

    private val testAccountId = AccountId.from("/TEST001")

    private class FakeReceiptTransport(
        private val responder: (List<EquityTrackerReceiptPayloadDto>) -> BatchExportResult
    ) : ReceiptTransport {
        val sentBatches = mutableListOf<Pair<List<EquityTrackerReceiptPayloadDto>, ExportMode>>()

        override suspend fun sendBatch(
            payloads: List<EquityTrackerReceiptPayloadDto>,
            exportMode: ExportMode
        ): BatchExportResult {
            sentBatches.add(payloads to exportMode)
            return responder(payloads)
        }
    }

    private class FakeExportRecordLocalDataSource : ExportRecordLocalDataSource {
        val records = mutableMapOf<String, Long>()

        override suspend fun getAllExportRecords(target: ExportTarget): Map<String, Long> = records.toMap()

        override suspend fun upsertExportRecord(invNum: String, target: ExportTarget, timestamp: Long) {
            records[invNum] = timestamp
        }

        override suspend fun clearAll() {
            records.clear()
        }
    }

    private class FakeInvoiceLocalDataSource : InvoiceLocalDataSource {
        val details = mutableMapOf<String, InvoiceDetail>()

        override suspend fun getInvoicesByPeriod(accountId: AccountId, period: BillingPeriod): List<InvoiceHeader> = emptyList()
        override suspend fun upsertInvoices(accountId: AccountId, period: BillingPeriod, invoices: List<InvoiceHeader>) {}
        override suspend fun getPendingDetailInvoices(accountId: AccountId, period: BillingPeriod): List<Pair<String, String>> = emptyList()
        override suspend fun getInvoiceDetail(invNum: String): InvoiceDetail? = details[invNum]
        override suspend fun hasInvoiceDetail(invNum: String): Boolean = details.containsKey(invNum)
        override suspend fun saveInvoiceDetail(accountId: AccountId, detail: InvoiceDetail) {
            details[detail.invNum] = detail
        }
        override suspend fun getPeriodSummary(accountId: AccountId, period: BillingPeriod): PeriodInvoiceSummary? = null
        override suspend fun hasLocalArchive(accountId: AccountId, period: BillingPeriod): Boolean = false
        override suspend fun deleteInvoicesByAccount(accountId: AccountId) {}
        override suspend fun getAllInvoicesForBackup(): List<com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry> = emptyList()
        override suspend fun importBackupEntries(entries: List<com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry>) =
            com.receiptmgr.app.domain.model.backup.BackupImportSummary(0, 0, 0, 0, 0)
        override suspend fun getLocalBackupStats() = com.receiptmgr.app.domain.model.backup.LocalBackupStats()
        override suspend fun clearAll() {
            details.clear()
        }
    }

    private fun sampleDetail(invNum: String, seller: String, amount: Int) = InvoiceDetail(
        invNum = invNum,
        invPeriod = "11512",
        sellerName = seller,
        sellerBan = "22880011",
        sellerAddress = "",
        amount = amount,
        invDate = "2026-11-10",
        invoiceTime = "12:30:00",
        items = listOf(InvoiceLineItem(rowNum = 1, description = "品項A", quantity = "1", unitPrice = "$amount", amount = amount))
    )

    @Test
    fun testExportDetailSuccessMarksExported() = runBlocking {
        val transport = FakeReceiptTransport { payloads ->
            BatchExportResult(
                items = payloads.mapIndexed { idx, p ->
                    BatchExportItemResult(idx, p.idempotencyKey, ExportItemOutcome.Imported(p.items.size))
                }
            )
        }
        val exportRepo = ExportRecordRepositoryImpl(FakeExportRecordLocalDataSource(), CoroutineScope(Dispatchers.Unconfined))
        val service = DefaultInvoiceExportService(transport, FakeInvoiceLocalDataSource(), exportRepo)

        val detail = sampleDetail("AB12345678", "全聯福利中心", 95)
        assertFalse(exportRepo.isExported("AB12345678"))

        val outcome = service.exportToEquityTracker(detail)

        assertTrue(outcome is ExportItemOutcome.Imported)
        assertEquals(1, transport.sentBatches.size)
        assertEquals(ExportMode.FORCE_INSERT, transport.sentBatches.first().second)
        assertEquals("AB12345678", transport.sentBatches.first().first.first().idempotencyKey)
        assertEquals("TWD", transport.sentBatches.first().first.first().currency)
        assertTrue(exportRepo.isExported("AB12345678"))
    }

    @Test
    fun testExportDetailFailureDoesNotMarkExported() = runBlocking {
        val transport = FakeReceiptTransport {
            BatchExportResult(items = emptyList(), fatalError = "尚未安裝 EquityTracker")
        }
        val exportRepo = ExportRecordRepositoryImpl(FakeExportRecordLocalDataSource(), CoroutineScope(Dispatchers.Unconfined))
        val service = DefaultInvoiceExportService(transport, FakeInvoiceLocalDataSource(), exportRepo)

        val outcome = service.exportToEquityTracker(sampleDetail("AB12345678", "全聯福利中心", 95))

        assertTrue(outcome is ExportItemOutcome.Failed)
        assertFalse(exportRepo.isExported("AB12345678"))
    }

    @Test
    fun testBatchPartialSuccessOnlyMarksDeliveredInvoices() = runBlocking {
        val transport = FakeReceiptTransport { payloads ->
            BatchExportResult(
                items = listOf(
                    BatchExportItemResult(0, payloads[0].idempotencyKey, ExportItemOutcome.Imported(1)),
                    BatchExportItemResult(1, payloads[1].idempotencyKey, ExportItemOutcome.AlreadyExists),
                    BatchExportItemResult(2, payloads[2].idempotencyKey, ExportItemOutcome.Failed("SQLite busy"))
                )
            )
        }
        val exportRepo = ExportRecordRepositoryImpl(FakeExportRecordLocalDataSource(), CoroutineScope(Dispatchers.Unconfined))
        val service = DefaultInvoiceExportService(transport, FakeInvoiceLocalDataSource(), exportRepo)

        val details = listOf(
            sampleDetail("AA00000001", "商家1", 100),
            sampleDetail("AA00000002", "商家2", 200),
            sampleDetail("AA00000003", "商家3", 300)
        )

        val result = service.exportBatchToEquityTracker(details)

        assertEquals(1, result.importedCount)
        assertEquals(1, result.alreadyExistsCount)
        assertEquals(1, result.failedCount)
        assertTrue(exportRepo.isExported("AA00000001"))
        assertTrue(exportRepo.isExported("AA00000002"))
        assertFalse(exportRepo.isExported("AA00000003"))
    }

    @Test
    fun testExportHeaderUsesCachedDetailWhenAvailable() = runBlocking {
        val transport = FakeReceiptTransport { payloads ->
            BatchExportResult(
                items = payloads.mapIndexed { idx, p ->
                    BatchExportItemResult(idx, p.idempotencyKey, ExportItemOutcome.Imported(p.items.size))
                }
            )
        }
        val exportRepo = ExportRecordRepositoryImpl(FakeExportRecordLocalDataSource(), CoroutineScope(Dispatchers.Unconfined))
        val invoiceLocal = FakeInvoiceLocalDataSource()
        invoiceLocal.saveInvoiceDetail(
            testAccountId,
            InvoiceDetail(
                invNum = "CD99887766",
                invPeriod = "11512",
                sellerName = "家樂福",
                sellerBan = "12345678",
                sellerAddress = "",
                amount = 300,
                invDate = "2026-11-09",
                invoiceTime = "18:00:00",
                items = listOf(
                    InvoiceLineItem(rowNum = 1, description = "蘋果", quantity = "2", unitPrice = "50", amount = 100),
                    InvoiceLineItem(rowNum = 2, description = "牛排", quantity = "1", unitPrice = "200", amount = 200)
                )
            )
        )

        val service = DefaultInvoiceExportService(transport, invoiceLocal, exportRepo)
        val header = InvoiceHeader(
            invNum = "CD99887766",
            invPeriod = "11512",
            sellerName = "家樂福",
            amount = 300,
            invDate = "2026-11-09",
            invoiceTime = "18:00:00"
        )

        val outcome = service.exportToEquityTracker(testAccountId, header)

        assertTrue(outcome is ExportItemOutcome.Imported)
        val payload = transport.sentBatches.first().first.first()
        assertEquals("CD99887766", payload.idempotencyKey)
        assertEquals(2, payload.items.size)
        assertTrue(exportRepo.isExported("CD99887766"))
    }

    @Test
    fun testExportHeaderUsesFallbackWhenCacheMiss() = runBlocking {
        val transport = FakeReceiptTransport { payloads ->
            BatchExportResult(
                items = payloads.mapIndexed { idx, p ->
                    BatchExportItemResult(idx, p.idempotencyKey, ExportItemOutcome.Imported(p.items.size))
                }
            )
        }
        val exportRepo = ExportRecordRepositoryImpl(FakeExportRecordLocalDataSource(), CoroutineScope(Dispatchers.Unconfined))
        val service = DefaultInvoiceExportService(transport, FakeInvoiceLocalDataSource(), exportRepo)

        val header = InvoiceHeader(
            invNum = "EF11223344",
            invPeriod = "11512",
            sellerName = "路易莎咖啡",
            amount = 150,
            invDate = "2026-11-08",
            invoiceTime = "09:15:00"
        )

        val outcome = service.exportToEquityTracker(testAccountId, header)

        assertTrue(outcome is ExportItemOutcome.Imported)
        val payload = transport.sentBatches.first().first.first()
        assertEquals("EF11223344", payload.idempotencyKey)
        assertEquals("TWD", payload.currency)
        assertEquals(1, payload.items.size)
        assertEquals("路易莎咖啡", payload.items[0].name)
        assertEquals("150", payload.items[0].amount)
        assertTrue(exportRepo.isExported("EF11223344"))
    }
}
