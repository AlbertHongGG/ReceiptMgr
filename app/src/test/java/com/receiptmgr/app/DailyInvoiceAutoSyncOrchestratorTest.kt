package com.receiptmgr.app

import com.receiptmgr.app.data.sync.DetailSyncBatchReport
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.data.sync.SyncEngineStatus
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.autosync.AccountAutoSyncStatus
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.model.backup.AccountInvoiceDetail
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
import com.receiptmgr.app.domain.repository.AccountRepository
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

    private class FakeAccountRepo(accounts: List<CarrierAccount>) : AccountRepository {
        private val state = if (accounts.isEmpty()) {
            AccountRegistryState(isInitialized = true)
        } else {
            AccountRegistryState(
                accounts = accounts,
                activeAccountId = accounts.first().id,
                primaryAccountId = accounts.first().id,
                isInitialized = true
            )
        }
        override val accountsState: StateFlow<AccountRegistryState> = MutableStateFlow(state)
        override suspend fun getState(): AccountRegistryState = accountsState.value
        override suspend fun getAccount(accountId: AccountId): CarrierAccount? = accountsState.value.find(accountId)
        override suspend fun getActiveAccount(): CarrierAccount? = accountsState.value.activeAccount
        override suspend fun getPrimaryAccount(): CarrierAccount? = accountsState.value.primaryAccount
        override suspend fun login(command: LoginCommand, alias: String?): Result<CarrierAccount> =
            Result.failure(UnsupportedOperationException())
        override suspend fun switchActiveAccount(accountId: AccountId) {}
        override suspend fun setPrimaryAccount(accountId: AccountId) {}
        override suspend fun updateAlias(accountId: AccountId, alias: String) {}
        override suspend fun updateAutoSyncSetting(accountId: AccountId, enabled: Boolean, baselineDate: String?) {}
        override suspend fun markSessionInvalidated(accountId: AccountId) {}
        override suspend fun removeAccount(accountId: AccountId, mode: AccountRemovalMode) {}
        override suspend fun <T> withUiaTokenRotation(
            accountId: AccountId,
            block: suspend (accessToken: String) -> Result<Pair<T, String?>>
        ): Result<T> = Result.failure(UnsupportedOperationException())
    }

    private class FakeInvoiceRepo(
        var resultByAccountAndPeriod: (AccountId, BillingPeriod) -> Result<PeriodInvoiceSummary>
    ) : InvoiceRepository {
        override suspend fun getInvoiceHeaders(
            accountId: AccountId,
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<PeriodInvoiceSummary> = resultByAccountAndPeriod(accountId, period)

        override suspend fun getInvoiceDetail(
            accountId: AccountId,
            invNum: String,
            invDate: String,
            forceRefresh: Boolean
        ): Result<InvoiceDetail> = Result.failure(UnsupportedOperationException())

        override fun clearCacheForAccount(accountId: AccountId) {}
        override fun clearCache() {}
    }

    private class FakeDetailSyncEngine(
        var handler: (AccountId, List<InvoiceHeader>) -> DetailSyncBatchReport
    ) : InvoiceDetailSyncEngine {
        override fun scheduleBackgroundSync(accountId: AccountId, period: BillingPeriod) {}
        override suspend fun fetchDetailImmediately(accountId: AccountId, invNum: String, invDate: String): Result<InvoiceDetail> =
            Result.failure(UnsupportedOperationException())
        override suspend fun syncDetailsFor(accountId: AccountId, invoices: List<InvoiceHeader>): DetailSyncBatchReport =
            handler(accountId, invoices)
        override val syncStatus: StateFlow<SyncEngineStatus> = MutableStateFlow(SyncEngineStatus.Idle)
        override fun cancelForAccount(accountId: AccountId) {}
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
        val backedUp = mutableListOf<AccountInvoiceDetail>()
        override suspend fun backupInvoices(invoices: List<AccountInvoiceDetail>): Result<String> {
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
        var batchCallCount = 0
        override suspend fun exportToEquityTracker(detail: InvoiceDetail, exportMode: ExportMode): ExportItemOutcome =
            ExportItemOutcome.Imported(1)
        override suspend fun exportToEquityTracker(accountId: AccountId, header: InvoiceHeader, exportMode: ExportMode): ExportItemOutcome =
            ExportItemOutcome.Imported(1)
        override suspend fun exportBatchToEquityTracker(details: List<InvoiceDetail>, exportMode: ExportMode): BatchExportResult {
            batchCallCount++
            return batchResponder(details)
        }
    }

    private class FakeNotifier : SystemNotifier {
        val notified = mutableListOf<AutoSyncRunResult>()
        override fun ensureChannelsCreated() {}
        override fun notifyAutoSyncResult(result: AutoSyncRunResult, triggerSource: AutoSyncTriggerSource) {
            notified.add(result)
        }
    }

    private fun makeAccount(
        carrierCode: String,
        alias: String,
        baselineDate: String,
        expired: Boolean = false,
        autoSyncEnabled: Boolean = true
    ): CarrierAccount {
        val liat = if (expired) {
            (System.currentTimeMillis() / 1000L) - 200L * 86400L
        } else {
            System.currentTimeMillis() / 1000L
        }
        return CarrierAccount(
            id = AccountId.from(carrierCode),
            alias = alias,
            credentials = SessionCredentials(
                account = "0912345678",
                payload = SessionPayload(
                    ssMe = "valid_token",
                    liat = liat,
                    carrierCode = carrierCode
                ),
                rawPayloadJson = "{}"
            ),
            autoSyncEnabled = autoSyncEnabled,
            autoSyncBaselineDate = baselineDate
        )
    }

    private fun toDetails(targets: List<InvoiceHeader>): DetailSyncBatchReport {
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
                items = listOf(InvoiceLineItem(1, "品項", "1", "${h.amount}", h.amount))
            )
        }
        return DetailSyncBatchReport(syncedDetails = details, failedInvNums = emptyList())
    }

    @Test
    fun testScheduledRunSkipsWhenDisabled() = runBlocking {
        val notifier = FakeNotifier()
        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = FakeAutoSyncRepo(AutoSyncConfig(enabled = false)),
            accountRepository = FakeAccountRepo(listOf(makeAccount("/PER0001", "私人", "20261128"))),
            invoiceRepository = FakeInvoiceRepo { _, _ -> Result.failure(IllegalStateException("Should not call")) },
            detailSyncEngine = FakeDetailSyncEngine { _, _ -> DetailSyncBatchReport(emptyList(), emptyList()) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { BatchExportResult(emptyList()) },
            systemNotifier = notifier,
            clock = fixedClock,
            accountThrottleDelayMs = 0L
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertEquals(AutoSyncRunResult.SkippedDisabled, result)
        assertTrue(notifier.notified.isEmpty())
    }

    @Test
    fun testAllSessionsExpiredAbortsAndNotifies() = runBlocking {
        val autoSyncRepo = FakeAutoSyncRepo(AutoSyncConfig(enabled = true))
        val notifier = FakeNotifier()
        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = autoSyncRepo,
            accountRepository = FakeAccountRepo(listOf(makeAccount("/PER0001", "私人", "20261128", expired = true))),
            invoiceRepository = FakeInvoiceRepo { _, _ -> Result.failure(IllegalStateException("Should not call")) },
            detailSyncEngine = FakeDetailSyncEngine { _, _ -> DetailSyncBatchReport(emptyList(), emptyList()) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { BatchExportResult(emptyList()) },
            systemNotifier = notifier,
            clock = fixedClock,
            accountThrottleDelayMs = 0L
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertTrue(result is AutoSyncRunResult.SkippedSessionExpired)
        assertEquals(1, notifier.notified.size)
        assertNotNull(autoSyncRepo.lastRunRecordFlow.value)
    }

    @Test
    fun testMultiAccountMergesIntoSingleBatchWithPerAccountBaselinesAndAttribution() = runBlocking {
        val personal = makeAccount("/PER0001", "私人手機", baselineDate = "20261120")
        val work = makeAccount("/WRK0002", "公務機", baselineDate = "20261128")
        val disabled = makeAccount("/DIS0003", "停用帳號", baselineDate = "20261101", autoSyncEnabled = false)

        val backup = FakeBackupService()
        val notifier = FakeNotifier()
        val exportService = FakeExportService { details ->
            BatchExportResult(
                items = details.mapIndexed { idx, d ->
                    BatchExportItemResult(idx, d.invNum, ExportItemOutcome.Imported(d.items.size))
                }
            )
        }

        val headersByAccount = mapOf(
            personal.id to listOf(
                InvoiceHeader("PER0000001", "11512", "超商", amount = 120, invDate = "2026-11-25", invoiceTime = "10:00:00"),
                InvoiceHeader("PER0000002", "11512", "咖啡", amount = 80, invDate = "2026-11-10", invoiceTime = "09:00:00") // 早於 personal baseline
            ),
            work.id to listOf(
                InvoiceHeader("WRK0000001", "11512", "文具行", amount = 250, invDate = "2026-11-25", invoiceTime = "11:00:00"), // 早於 work baseline (防洪!)
                InvoiceHeader("WRK0000002", "11512", "高鐵", amount = 700, invDate = "2026-11-29", invoiceTime = "08:00:00")
            )
        )

        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = FakeAutoSyncRepo(AutoSyncConfig(enabled = true)),
            accountRepository = FakeAccountRepo(listOf(personal, work, disabled)),
            invoiceRepository = FakeInvoiceRepo { accountId, period ->
                assertTrue("停用帳號不應被查詢", accountId != disabled.id)
                Result.success(PeriodInvoiceSummary.fromInvoices(period, headersByAccount[accountId].orEmpty()))
            },
            detailSyncEngine = FakeDetailSyncEngine { _, targets -> toDetails(targets) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = backup,
            invoiceExportService = exportService,
            systemNotifier = notifier,
            clock = fixedClock,
            accountThrottleDelayMs = 0L
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.SCHEDULED)
        assertTrue(result is AutoSyncRunResult.Success)
        val success = result as AutoSyncRunResult.Success

        // 合併為單次 EquityTracker 批次請求，避免多次通知
        assertEquals(1, exportService.batchCallCount)
        assertEquals(2, success.importedCount)
        assertEquals(820L, success.totalAmount)
        assertEquals(listOf("PER0000001", "WRK0000002"), backup.backedUp.map { it.detail.invNum })
        assertEquals(listOf(personal.id, work.id), backup.backedUp.map { it.accountId })

        val perOutcome = success.accountOutcomes.first { it.accountId == personal.id }
        val wrkOutcome = success.accountOutcomes.first { it.accountId == work.id }
        assertEquals(1, perOutcome.importedCount)
        assertEquals(120L, perOutcome.totalAmount)
        assertEquals(1, wrkOutcome.importedCount)
        assertEquals(700L, wrkOutcome.totalAmount)
        assertTrue(success.toSummaryMessage().contains("私人手機 1 筆"))
        assertTrue(success.toSummaryMessage().contains("公務機 1 筆"))
    }

    @Test
    fun testFaultIsolationWhenOneAccountExpiredOtherStillImports() = runBlocking {
        val personal = makeAccount("/PER0001", "私人手機", baselineDate = "20261128", expired = false)
        val workExpired = makeAccount("/WRK0002", "公務機", baselineDate = "20261128", expired = true)
        val notifier = FakeNotifier()

        val orchestrator = DailyInvoiceAutoSyncOrchestrator(
            autoSyncRepository = FakeAutoSyncRepo(AutoSyncConfig(enabled = true)),
            accountRepository = FakeAccountRepo(listOf(personal, workExpired)),
            invoiceRepository = FakeInvoiceRepo { accountId, period ->
                assertEquals(personal.id, accountId)
                Result.success(
                    PeriodInvoiceSummary.fromInvoices(
                        period,
                        listOf(
                            InvoiceHeader("PER9999999", "11512", "便當店", amount = 110, invDate = "2026-11-29", invoiceTime = "12:00:00")
                        )
                    )
                )
            },
            detailSyncEngine = FakeDetailSyncEngine { _, targets -> toDetails(targets) },
            exportRecordRepository = FakeExportRecordRepo(),
            backupService = FakeBackupService(),
            invoiceExportService = FakeExportService { details ->
                BatchExportResult(
                    items = details.mapIndexed { idx, d ->
                        BatchExportItemResult(idx, d.invNum, ExportItemOutcome.Imported(1))
                    }
                )
            },
            systemNotifier = notifier,
            clock = fixedClock,
            accountThrottleDelayMs = 0L
        )

        val result = orchestrator.execute(AutoSyncTriggerSource.MANUAL)
        assertTrue(result is AutoSyncRunResult.PartialSuccess)
        val partial = result as AutoSyncRunResult.PartialSuccess
        assertEquals(1, partial.importedCount)
        assertEquals(1, partial.failedCount)
        assertEquals(
            AccountAutoSyncStatus.IMPORTED,
            partial.accountOutcomes.first { it.accountId == personal.id }.status
        )
        assertEquals(
            AccountAutoSyncStatus.SESSION_EXPIRED,
            partial.accountOutcomes.first { it.accountId == workExpired.id }.status
        )
        assertTrue(partial.toSummaryMessage().contains("公務機"))
    }
}
