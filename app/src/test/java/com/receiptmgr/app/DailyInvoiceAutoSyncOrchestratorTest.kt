package com.receiptmgr.app

import com.receiptmgr.app.data.storage.SessionDataSource
import com.receiptmgr.app.data.sync.DetailSyncBatchReport
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.data.sync.SyncEngineStatus
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportItemResult
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.service.DailyInvoiceAutoSyncOrchestrator
import com.receiptmgr.app.domain.service.InvoiceBackupService
import com.receiptmgr.app.domain.service.InvoiceExportService
import com.receiptmgr.app.domain.service.SystemNotifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class DailyInvoiceAutoSyncOrchestratorTest {

    private val fixedClock = Clock.fixed(Instant.parse("2026-11-28T16:00:00Z"), ZoneId.of("Asia/Taipei"))

    private class FakeAutoSyncRepo(initial: AutoSyncConfig) : AutoSyncRepository {
        override val configFlow = MutableStateFlow(initial)
        override val lastRunRecordFlow = MutableStateFlow<AutoSyncRunRecord?>(null)
        override suspend fun getCurrentConfig(): AutoSyncConfig = configFlow.value
        override suspend fun updateConfig(config: AutoSyncConfig) { configFlow.value = config }
        override suspend fun saveLastRunRecord(record: AutoSyncRunRecord) { lastRunRecordFlow.value = record }
    }

    private class FakeSessionDataSource(var session: SessionCredentials?) : SessionDataSource {
        override suspend fun getSession(): SessionCredentials? = session
        override suspend fun saveSession(credentials: SessionCredentials) { session = credentials }
        override suspend fun clearSession() { session = null }
    }

    private class FakeInvoiceRepo(
        var resultByPeriod: (BillingPeriod) -> Result<PeriodInvoiceSummary>
    ) : InvoiceRepository {
        override suspend fun getInvoiceHeaders(period: BillingPeriod, forceRefresh: Boolean): Result<PeriodInvoiceSummary> =
            resultByPeriod(period)

        override suspend fun getInvoiceDetail(invNum: String, invDate: String, forceRefresh: Boolean): Result<InvoiceDetail> =
            Result.failure(UnsupportedOperationException())

        override fun clearCache() {}
    }

    private class FakeDetailSyncEngine(
        var handler: (List<InvoiceHeader>) -> DetailSyncBatchReport
    ) : InvoiceDetailSyncEngine {
        override fun scheduleBackgroundSync(period: BillingPeriod) {}
        override suspend fun fetchDetailImmediately(invNum: String, invDate: String): Result<InvoiceDetail> =
            Result.failure(UnsupportedOperationException())
        override suspend fun syncDetailsFor(invoices: List<InvoiceHeader>): DetailSyncBatchReport = handler(invoices)
        override val syncStatus: StateFlow<SyncEngineStatus> = MutableStateFlow(SyncEngineStatus.Idle)
        override fun cancelAll() {}
    }

    private class FakeExportRecordRepo(initial: Set<String> = emptySet()) : ExportRecordRepository {
        override val exportedAt = MutableStateFlow(initial.associateWith { 1L })
        override suspend fun markExported(invNum: String, target: ExportTarget, timestamp: Long) {
            exportedAt.value = exportedAt.value + (invNum to timestamp)
        }
        override fun isExported(invNum: String, target: ExportTarget): Boolean = exportedAt.value.containsKey(invNum)
        override suspend fun reload() {}
        override suspend fun clearAll() { exportedAt.value = emptyMap() }
    }

    private class FakeBackupService : InvoiceBackupService {
        val backedUp = mutableListOf<InvoiceDetail>()
        override suspend fun backupInvoices(invoices: List<InvoiceDetail>): Result<String> {
            backedUp.addAll(invoices)
            return Result.success("/tmp/backup.json")
        }
        override suspend fun getLocalBackupStats() = com.receiptmgr.app.domain.model.backup.LocalBackupStats()
        override suspend fun exportAllToStream(outputStream: java.io.OutputStream) =
            Result.success(com.receiptmgr.app.domain.model.backup.BackupExportSummary(0, 0))
        override suspend fun previewImportFromStream(inputStream: java.io.InputStream) =
            Result.failure<com.receiptmgr.app.domain.model.backup.BackupImportPreview>(UnsupportedOperationException())
        override suspend fun importArchive(archive: com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive) =
            Result.success(com.receiptmgr.app.domain.model.backup.BackupImportSummary(0, 0, 0, 0, 0))
    }

    private class FakeExportService(
        var batchResponder: (List<InvoiceDetail>) -> BatchExportResult
    ) : InvoiceExportService {
        override suspend fun exportToEquityTracker(detail: InvoiceDetail, exportMode: ExportMode): ExportItemOutcome =
            ExportItemOutcome.Imported(1)
        override suspend fun exportToEquityTracker(header: InvoiceHeader, exportMode: ExportMode): ExportItemOutcome =
            ExportItemOutcome.Imported(1)
        override suspend fun exportBatchToEquityTracker(details: List<InvoiceDetail>, exportMode: ExportMode): BatchExportResult =
            batchResponder(details)
    }

    private class FakeNotifier : SystemNotifier {
        val notified = mutableListOf<AutoSyncRunResult>()
        override fun ensureChannelsCreated() {}
        override fun notifyAutoSyncResult(result: AutoSyncRunResult, triggerSource: AutoSyncTriggerSource) {
            notified.add(result)
        }
    }

    private fun validSession(): SessionCredentials {
        val nowSec = System.currentTimeMillis() / 1000L
        return SessionCredentials(
            account = "0912345678",
            payload = SessionPayload(
                ssMe = "valid_token",
                liat = nowSec,
                carrierCode = "/ABC1234"
            ),
            rawPayloadJson = "{}"
        )
    }

    private fun expiredSession(): SessionCredentials {
        val expiredLiatSec = (System.currentTimeMillis() / 1000L) - 200L * 86400L
        return SessionCredentials(
            account = "0912345678",
            payload = SessionPayload(
                ssMe = "valid_token",
                liat = expiredLiatSec,
                carrierCode = "/ABC1234"
            ),
            rawPayloadJson = "{}"
        )
    }

    @Test
    fun testScheduledRunSkipsWhenDisabled() = runBlocking {
        val notifier = FakeNotifier()
        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = FakeAutoSyncRepo(AutoSyncConfig(enabled = false)),
            sessionDataSource = FakeSessionDataSource(validSession()),
            invoiceRepository = FakeInvoiceRepo { Result.failure(IllegalStateException("Should not call")) },
            detailSyncEngine = FakeDetailSyncEngine { DetailSyncBatchReport(emptyList(), emptyList()) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { BatchExportResult(emptyList()) },
            systemNotifier = notifier,
            clock = fixedClock
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertEquals(AutoSyncRunResult.SkippedDisabled, result)
        assertTrue(notifier.notified.isEmpty())
    }

    @Test
    fun testSessionExpiredAbortsAndNotifies() = runBlocking {
        val autoSyncRepo = FakeAutoSyncRepo(AutoSyncConfig(enabled = true, baselineDate = "20261128"))
        val notifier = FakeNotifier()
        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = autoSyncRepo,
            sessionDataSource = FakeSessionDataSource(expiredSession()),
            invoiceRepository = FakeInvoiceRepo { Result.failure(IllegalStateException("Should not call")) },
            detailSyncEngine = FakeDetailSyncEngine { DetailSyncBatchReport(emptyList(), emptyList()) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { BatchExportResult(emptyList()) },
            systemNotifier = notifier,
            clock = fixedClock
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertTrue(result is AutoSyncRunResult.SkippedSessionExpired)
        assertEquals(1, notifier.notified.size)
        assertNotNull(autoSyncRepo.lastRunRecordFlow.value)
    }

    @Test
    fun testFullSuccessBacksUpAndExportsOnlyNewInvoicesAfterBaseline() = runBlocking {
        val autoSyncRepo = FakeAutoSyncRepo(AutoSyncConfig(enabled = true, baselineDate = "20261128"))
        val backup = FakeBackupService()
        val notifier = FakeNotifier()
        val headers = listOf(
            InvoiceHeader("OLD0000001", "11512", "舊商家", amount = 50, invDate = "2026-11-20", invoiceTime = "10:00:00"),
            InvoiceHeader("NEW0000002", "11512", "超商", amount = 120, invDate = "2026-11-29", invoiceTime = "00:05:00")
        )

        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = autoSyncRepo,
            sessionDataSource = FakeSessionDataSource(validSession()),
            invoiceRepository = FakeInvoiceRepo { period ->
                Result.success(PeriodInvoiceSummary.fromInvoices(period, headers))
            },
            detailSyncEngine = FakeDetailSyncEngine { targets ->
                val details = targets.map { h ->
                    InvoiceDetail(
                        invNum = h.invNum,
                        invPeriod = h.invPeriod,
                        sellerName = h.sellerName,
                        sellerBan = "",
                        sellerAddress = "",
                        amount = h.amount,
                        invDate = h.invDate,
                        invoiceTime = h.invoiceTime,
                        items = listOf(InvoiceLineItem(1, "咖啡", "1", "120", 120))
                    )
                }
                DetailSyncBatchReport(syncedDetails = details, failedInvNums = emptyList())
            },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = backup,
            invoiceExportService = FakeExportService { details ->
                BatchExportResult(
                    items = details.mapIndexed { idx, d ->
                        BatchExportItemResult(idx, d.invNum, ExportItemOutcome.Imported(d.items.size))
                    }
                )
            },
            systemNotifier = notifier,
            clock = fixedClock
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertTrue(result is AutoSyncRunResult.Success)
        val success = result as AutoSyncRunResult.Success
        assertEquals(1, success.importedCount)
        assertEquals(120L, success.totalAmount)
        assertEquals(listOf("NEW0000002"), backup.backedUp.map { it.invNum })
        assertEquals(1, notifier.notified.size)
    }

    @Test
    fun testPartialFailureReportsPartialSuccess() = runBlocking {
        val autoSyncRepo = FakeAutoSyncRepo(AutoSyncConfig(enabled = true, baselineDate = "20261128"))
        val notifier = FakeNotifier()
        val headers = listOf(
            InvoiceHeader("NEW0000001", "11512", "商家1", amount = 100, invDate = "2026-11-29", invoiceTime = "00:05:00"),
            InvoiceHeader("NEW0000002", "11512", "商家2", amount = 200, invDate = "2026-11-29", invoiceTime = "00:10:00")
        )

        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = autoSyncRepo,
            sessionDataSource = FakeSessionDataSource(validSession()),
            invoiceRepository = FakeInvoiceRepo { period ->
                Result.success(PeriodInvoiceSummary.fromInvoices(period, headers))
            },
            detailSyncEngine = FakeDetailSyncEngine { targets ->
                val details = targets.map { h ->
                    InvoiceDetail(
                        invNum = h.invNum,
                        invPeriod = h.invPeriod,
                        sellerName = h.sellerName,
                        sellerBan = "",
                        sellerAddress = "",
                        amount = h.amount,
                        invDate = h.invDate,
                        invoiceTime = h.invoiceTime
                    )
                }
                DetailSyncBatchReport(syncedDetails = details, failedInvNums = emptyList())
            },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { details ->
                BatchExportResult(
                    items = listOf(
                        BatchExportItemResult(0, details[0].invNum, ExportItemOutcome.Imported(1)),
                        BatchExportItemResult(1, details[1].invNum, ExportItemOutcome.Failed("寫入異常"))
                    )
                )
            },
            systemNotifier = notifier,
            clock = fixedClock
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.MANUAL)
        assertTrue(result is AutoSyncRunResult.PartialSuccess)
        val partial = result as AutoSyncRunResult.PartialSuccess
        assertEquals(1, partial.importedCount)
        assertEquals(1, partial.failedCount)
    }
}
