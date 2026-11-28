package com.receiptmgr.app.domain.service

import com.receiptmgr.app.data.storage.SessionDataSource
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.UpiProtocolException
import com.receiptmgr.app.domain.policy.NewInvoiceFilterPolicy
import com.receiptmgr.app.domain.policy.SyncPeriodResolver
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

/**
 * 每日自動同步、本地備份與匯入記帳軟體核心協調器 (Pure JVM Domain Orchestrator)。
 *
 * 執行管線：
 * 1. Preflight：檢查開關狀態與載具會話憑證有效性。
 * 2. FetchHeaders：透過 SyncPeriodResolver 強制同步目標雙月期別表頭並寫入本地 SQLite。
 * 3. IdentifyNewInvoices：透過 NewInvoiceFilterPolicy 篩選 >= baselineDate 且未匯出的新發票。
 * 4. SyncDetails & LocalBackup：節流抓齊完整品項明細並執行本地備份。
 * 5. BatchExport：透過 InvoiceExportService 無頭批次匯入記帳軟體，依逐筆回執標記已匯出。
 * 6. Record & Notify：持久化最近執行摘要並發送系統通知／通知日誌。
 */
class DailyInvoiceAutoSyncOrchestrator(
    private val autoSyncRepository: AutoSyncRepository,
    private val sessionDataSource: SessionDataSource,
    private val invoiceRepository: InvoiceRepository,
    private val detailSyncEngine: InvoiceDetailSyncEngine,
    private val exportRecordRepository: ExportRecordRepository,
    private val backupService: InvoiceBackupService,
    private val invoiceExportService: InvoiceExportService,
    private val systemNotifier: SystemNotifier,
    private val clock: Clock = Clock.systemDefaultZone()
) {

    private val executionMutex = Mutex()

    suspend fun execute(triggerSource: AutoSyncTriggerSource): AutoSyncRunResult = executionMutex.withLock {
        val config = autoSyncRepository.getCurrentConfig()

        // 1. Preflight：定時排程觸發時若已關閉則靜默略過
        if (triggerSource == AutoSyncTriggerSource.SCHEDULED && !config.enabled) {
            return@withLock AutoSyncRunResult.SkippedDisabled
        }

        val session = sessionDataSource.getSession()
        if (session == null || session.ssMe.isBlank() || session.isExpired) {
            val result = AutoSyncRunResult.SkippedSessionExpired("找不到有效的載具會話或憑證已過期")
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 2. FetchHeaders：拉取目標期別最新表頭（新期別前 7 天自動聯查上一期）
        val today = LocalDate.now(clock)
        val targetPeriods = SyncPeriodResolver.resolvePeriods(today)
        val fetchedHeaders = mutableListOf<InvoiceHeader>()
        var lastError: Throwable? = null
        var anyPeriodSucceeded = false

        for (period in targetPeriods) {
            invoiceRepository.getInvoiceHeaders(period = period, forceRefresh = true).fold(
                onSuccess = { summary ->
                    anyPeriodSucceeded = true
                    fetchedHeaders.addAll(summary.invoices)
                },
                onFailure = { err ->
                    lastError = err
                }
            )
        }

        if (!anyPeriodSucceeded) {
            val err = lastError
            val result = if (err is UpiProtocolException.SessionUnavailable) {
                AutoSyncRunResult.SkippedSessionExpired(err.message ?: "載具會話已失效")
            } else {
                AutoSyncRunResult.Failed(
                    reason = err?.message ?: "無法連線至財政部載具伺服器",
                    isRetryable = true
                )
            }
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 3. IdentifyNewInvoices：篩選 >= baselineDate 且未匯出的新發票
        val exportedInvNums = exportRecordRepository.exportedAt.value.keys
        val newInvoices = NewInvoiceFilterPolicy.filterNewUnexported(
            invoices = fetchedHeaders,
            exportedInvNums = exportedInvNums,
            baselineDate = config.baselineDate
        )

        if (newInvoices.isEmpty()) {
            val result = AutoSyncRunResult.NoNewInvoices(
                checkedPeriodCodes = targetPeriods.map { it.rocPeriodCode }
            )
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 4. SyncDetails & LocalBackup：等待完整品項明細同步落盤並執行本地快照備份
        val detailReport = detailSyncEngine.syncDetailsFor(newInvoices)
        if (detailReport.sessionExpired) {
            val result = AutoSyncRunResult.SkippedSessionExpired("同步品項明細時憑證已過期")
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        val syncedDetails = detailReport.syncedDetails
        if (syncedDetails.isEmpty()) {
            val result = AutoSyncRunResult.Failed(
                reason = "共發現 ${newInvoices.size} 筆新發票，但明細抓取皆失敗，將於下次自動重試",
                isRetryable = true
            )
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 執行本地 JSON 快照備份（SQLite 表頭與明細已落盤，快照失敗不阻斷記帳匯入）
        backupService.backupInvoices(syncedDetails)

        // 5. BatchExport：透過 ContentProvider 無頭批次匯入記帳軟體（自動排程嚴格去重）
        val batchExportResult = invoiceExportService.exportBatchToEquityTracker(
            details = syncedDetails,
            exportMode = ExportMode.DEDUPLICATE
        )

        val finalResult = if (batchExportResult.isFatal) {
            AutoSyncRunResult.Failed(
                reason = batchExportResult.fatalError ?: "匯入記帳軟體失敗",
                isRetryable = false
            )
        } else {
            val totalFailed = batchExportResult.failedCount + detailReport.failedInvNums.size
            if (totalFailed > 0) {
                val firstError = batchExportResult.items
                    .firstNotNullOfOrNull { (it.outcome as? com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome.Failed)?.reason }
                    ?: if (detailReport.failedInvNums.isNotEmpty()) "${detailReport.failedInvNums.size} 筆明細待重試" else "部分項目寫入失敗"

                AutoSyncRunResult.PartialSuccess(
                    importedCount = batchExportResult.importedCount,
                    alreadyExistedCount = batchExportResult.alreadyExistsCount,
                    failedCount = totalFailed,
                    errorSummary = firstError
                )
            } else {
                val totalAmount = syncedDetails.sumOf { it.amount.toLong() }
                AutoSyncRunResult.Success(
                    importedCount = batchExportResult.importedCount,
                    alreadyExistedCount = batchExportResult.alreadyExistsCount,
                    totalAmount = totalAmount
                )
            }
        }

        // 6. Record & Notify
        recordAndNotify(finalResult, triggerSource)
        return@withLock finalResult
    }

    private suspend fun recordAndNotify(
        result: AutoSyncRunResult,
        triggerSource: AutoSyncTriggerSource
    ) {
        val importedCount = when (result) {
            is AutoSyncRunResult.Success -> result.importedCount
            is AutoSyncRunResult.PartialSuccess -> result.importedCount
            else -> 0
        }
        val failedCount = when (result) {
            is AutoSyncRunResult.PartialSuccess -> result.failedCount
            is AutoSyncRunResult.Failed -> 1
            else -> 0
        }

        autoSyncRepository.saveLastRunRecord(
            AutoSyncRunRecord(
                executedAtEpochMillis = clock.millis(),
                triggerSource = triggerSource,
                status = result.status,
                summaryMessage = result.toSummaryMessage(),
                importedCount = importedCount,
                failedCount = failedCount
            )
        )
        systemNotifier.notifyAutoSyncResult(result, triggerSource)
    }
}
