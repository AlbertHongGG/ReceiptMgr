package com.receiptmgr.app.domain.service

import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.autosync.AccountAutoSyncOutcome
import com.receiptmgr.app.domain.model.autosync.AccountAutoSyncStatus
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.model.backup.AccountInvoiceDetail
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.UpiProtocolException
import com.receiptmgr.app.domain.policy.NewInvoiceFilterPolicy
import com.receiptmgr.app.domain.policy.SyncPeriodResolver
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate

/**
 * 多載具帳號每日自動同步、本地備份與匯入 EquityTracker 核心協調器 (Pure JVM Domain Orchestrator)。
 *
 * 執行管線：
 * 1. Preflight：檢查全域排程開關並取得所有啟用自動記帳的載具帳號。
 * 2. Sequential Fan-Out（含故障隔離）：逐帳號同步表頭、以各帳號專屬 baselineDate 篩選未匯出新發票並補齊品項明細。
 * 3. Backup & Single Batch Export：合併所有帳號待匯出新發票寫入本地快照，再以單次批次呼叫原 EquityTracker Protocol v4 接口。
 * 4. Attribution & Notify：依逐筆回執歸帳回原帳號統計、持久化執行摘要並推播彙整通知。
 */
class DailyInvoiceAutoSyncOrchestrator(
    private val autoSyncRepository: AutoSyncRepository,
    private val accountRepository: AccountRepository,
    private val invoiceRepository: InvoiceRepository,
    private val detailSyncEngine: InvoiceDetailSyncEngine,
    private val exportRecordRepository: ExportRecordRepository,
    private val backupService: InvoiceBackupService,
    private val invoiceExportService: InvoiceExportService,
    private val systemNotifier: SystemNotifier,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val accountThrottleDelayMs: Long = DEFAULT_ACCOUNT_THROTTLE_MS
) {

    companion object {
        private const val DEFAULT_ACCOUNT_THROTTLE_MS = 500L
    }

    private sealed interface AccountSyncStage {
        data class ReadyForExport(
            val account: CarrierAccount,
            val syncedDetails: List<InvoiceDetail>,
            val detailFailedCount: Int
        ) : AccountSyncStage

        data class Finished(
            val outcome: AccountAutoSyncOutcome,
            val isRetryable: Boolean = false
        ) : AccountSyncStage
    }

    private data class PendingExportItem(
        val account: CarrierAccount,
        val detail: InvoiceDetail
    )

    private val executionMutex = Mutex()

    suspend fun execute(triggerSource: AutoSyncTriggerSource): AutoSyncRunResult = executionMutex.withLock {
        val config = autoSyncRepository.getCurrentConfig()
        if (triggerSource == AutoSyncTriggerSource.SCHEDULED && !config.enabled) {
            return@withLock AutoSyncRunResult.SkippedDisabled
        }

        val enabledAccounts = accountRepository.getState().autoSyncEnabledAccounts
        if (enabledAccounts.isEmpty()) {
            val result = AutoSyncRunResult.SkippedNoAccounts
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        val today = LocalDate.now(clock)
        val targetPeriods = SyncPeriodResolver.resolvePeriods(today)
        val exportedInvNums = exportRecordRepository.exportedAt.value.keys

        val readyStages = mutableListOf<AccountSyncStage.ReadyForExport>()
        val finishedByAccount = LinkedHashMap<AccountId, AccountAutoSyncOutcome>()
        var anyRetryableFailure = false

        enabledAccounts.forEachIndexed { idx, account ->
            if (idx > 0 && accountThrottleDelayMs > 0L) {
                delay(accountThrottleDelayMs)
            }

            when (val stage = syncSingleAccount(account, targetPeriods, exportedInvNums)) {
                is AccountSyncStage.ReadyForExport -> {
                    if (stage.detailFailedCount > 0) {
                        anyRetryableFailure = true
                    }
                    readyStages.add(stage)
                }

                is AccountSyncStage.Finished -> {
                    if (stage.isRetryable) {
                        anyRetryableFailure = true
                    }
                    finishedByAccount[account.id] = stage.outcome
                }
            }
        }

        // 若所有帳號皆無待匯出明細，直接依各帳號結果彙整
        if (readyStages.isEmpty()) {
            val orderedOutcomes = enabledAccounts.mapNotNull { finishedByAccount[it.id] }
            val result = buildNoExportAggregateResult(
                targetPeriods = targetPeriods,
                outcomes = orderedOutcomes,
                anyRetryableFailure = anyRetryableFailure
            )
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 合併所有帳號待匯出新明細：本地快照備份 + 單次呼叫 EquityTracker Protocol v4
        val pendingItems = readyStages.flatMap { stage ->
            stage.syncedDetails.map { detail -> PendingExportItem(stage.account, detail) }
        }
        val detailFailedByAccount = readyStages.associate { it.account.id to it.detailFailedCount }

        backupService.backupInvoices(
            pendingItems.map { AccountInvoiceDetail(it.account.id, it.detail) }
        )

        val batchExportResult = invoiceExportService.exportBatchToEquityTracker(
            details = pendingItems.map { it.detail },
            exportMode = ExportMode.DEDUPLICATE
        )

        if (batchExportResult.isFatal) {
            val fatalReason = batchExportResult.fatalError ?: "匯入記帳軟體失敗"
            for (stage in readyStages) {
                finishedByAccount[stage.account.id] = AccountAutoSyncOutcome(
                    accountId = stage.account.id,
                    accountDisplayName = stage.account.displayName,
                    status = AccountAutoSyncStatus.FAILED,
                    failedCount = stage.syncedDetails.size + stage.detailFailedCount,
                    errorMessage = fatalReason
                )
            }
            val orderedOutcomes = enabledAccounts.mapNotNull { finishedByAccount[it.id] }
            val result = AutoSyncRunResult.Failed(
                reason = fatalReason,
                isRetryable = false,
                accountOutcomes = orderedOutcomes
            )
            recordAndNotify(result, triggerSource)
            return@withLock result
        }

        // 依回執 index 精準歸帳回各原帳號
        val importedByAccount = HashMap<AccountId, Int>()
        val existedByAccount = HashMap<AccountId, Int>()
        val exportFailedByAccount = HashMap<AccountId, Int>()
        val amountByAccount = HashMap<AccountId, Long>()
        val firstErrorByAccount = HashMap<AccountId, String>()

        for (itemResult in batchExportResult.items) {
            val pending = pendingItems.getOrNull(itemResult.index) ?: continue
            val accId = pending.account.id
            when (val outcome = itemResult.outcome) {
                is ExportItemOutcome.Imported -> {
                    importedByAccount[accId] = (importedByAccount[accId] ?: 0) + 1
                    amountByAccount[accId] = (amountByAccount[accId] ?: 0L) + pending.detail.amount.toLong()
                }

                is ExportItemOutcome.AlreadyExists -> {
                    existedByAccount[accId] = (existedByAccount[accId] ?: 0) + 1
                }

                is ExportItemOutcome.Failed -> {
                    exportFailedByAccount[accId] = (exportFailedByAccount[accId] ?: 0) + 1
                    firstErrorByAccount.putIfAbsent(accId, outcome.reason)
                }
            }
        }

        for (stage in readyStages) {
            val accId = stage.account.id
            val imported = importedByAccount[accId] ?: 0
            val existed = existedByAccount[accId] ?: 0
            val exportFailed = exportFailedByAccount[accId] ?: 0
            val detailFailed = detailFailedByAccount[accId] ?: 0
            val totalFailed = exportFailed + detailFailed
            val totalAmount = amountByAccount[accId] ?: 0L

            val errorMsg = firstErrorByAccount[accId]
                ?: if (detailFailed > 0) "$detailFailed 筆明細待重試" else null

            val status = when {
                totalFailed == 0 -> AccountAutoSyncStatus.IMPORTED
                imported > 0 || existed > 0 -> AccountAutoSyncStatus.PARTIAL_SUCCESS
                else -> AccountAutoSyncStatus.FAILED
            }

            finishedByAccount[accId] = AccountAutoSyncOutcome(
                accountId = accId,
                accountDisplayName = stage.account.displayName,
                status = status,
                importedCount = imported,
                alreadyExistedCount = existed,
                failedCount = totalFailed,
                totalAmount = totalAmount,
                errorMessage = errorMsg
            )
        }

        val orderedOutcomes = enabledAccounts.mapNotNull { finishedByAccount[it.id] }
        val totalImported = orderedOutcomes.sumOf { it.importedCount }
        val totalExisted = orderedOutcomes.sumOf { it.alreadyExistedCount }
        val totalAmount = orderedOutcomes.sumOf { it.totalAmount }
        val abnormalOutcomes = orderedOutcomes.filter {
            it.status == AccountAutoSyncStatus.PARTIAL_SUCCESS ||
                it.status == AccountAutoSyncStatus.FAILED ||
                it.status == AccountAutoSyncStatus.SESSION_EXPIRED
        }

        val finalResult = if (abnormalOutcomes.isNotEmpty()) {
            val totalAbnormalCount = abnormalOutcomes.sumOf { outcome ->
                if (outcome.failedCount > 0) outcome.failedCount else 1
            }
            val firstError = abnormalOutcomes.firstNotNullOfOrNull { it.errorMessage } ?: "部分載具同步異常"
            AutoSyncRunResult.PartialSuccess(
                importedCount = totalImported,
                alreadyExistedCount = totalExisted,
                failedCount = totalAbnormalCount,
                errorSummary = firstError,
                accountOutcomes = orderedOutcomes,
                isRetryable = anyRetryableFailure
            )
        } else {
            AutoSyncRunResult.Success(
                importedCount = totalImported,
                alreadyExistedCount = totalExisted,
                totalAmount = totalAmount,
                accountOutcomes = orderedOutcomes
            )
        }

        recordAndNotify(finalResult, triggerSource)
        return@withLock finalResult
    }

    private suspend fun syncSingleAccount(
        account: CarrierAccount,
        targetPeriods: List<BillingPeriod>,
        exportedInvNums: Set<String>
    ): AccountSyncStage {
        if (!account.isSessionValid) {
            return AccountSyncStage.Finished(
                outcome = AccountAutoSyncOutcome(
                    accountId = account.id,
                    accountDisplayName = account.displayName,
                    status = AccountAutoSyncStatus.SESSION_EXPIRED,
                    errorMessage = "憑證已過期"
                )
            )
        }

        val fetchedHeaders = mutableListOf<InvoiceHeader>()
        var lastError: Throwable? = null
        var anyPeriodSucceeded = false

        for (period in targetPeriods) {
            invoiceRepository.getInvoiceHeaders(
                accountId = account.id,
                period = period,
                forceRefresh = true
            ).fold(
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
            return if (err is UpiProtocolException.SessionUnavailable) {
                AccountSyncStage.Finished(
                    outcome = AccountAutoSyncOutcome(
                        accountId = account.id,
                        accountDisplayName = account.displayName,
                        status = AccountAutoSyncStatus.SESSION_EXPIRED,
                        errorMessage = err.message ?: "載具會話已失效"
                    ),
                    isRetryable = false
                )
            } else {
                AccountSyncStage.Finished(
                    outcome = AccountAutoSyncOutcome(
                        accountId = account.id,
                        accountDisplayName = account.displayName,
                        status = AccountAutoSyncStatus.FAILED,
                        failedCount = 1,
                        errorMessage = err?.message ?: "無法連線至財政部載具伺服器"
                    ),
                    isRetryable = true
                )
            }
        }

        val newInvoices = NewInvoiceFilterPolicy.filterNewUnexported(
            invoices = fetchedHeaders,
            exportedInvNums = exportedInvNums,
            baselineDate = account.autoSyncBaselineDate
        )

        if (newInvoices.isEmpty()) {
            return AccountSyncStage.Finished(
                outcome = AccountAutoSyncOutcome(
                    accountId = account.id,
                    accountDisplayName = account.displayName,
                    status = AccountAutoSyncStatus.NO_NEW_INVOICES
                )
            )
        }

        val detailReport = detailSyncEngine.syncDetailsFor(account.id, newInvoices)
        if (detailReport.sessionExpired) {
            return AccountSyncStage.Finished(
                outcome = AccountAutoSyncOutcome(
                    accountId = account.id,
                    accountDisplayName = account.displayName,
                    status = AccountAutoSyncStatus.SESSION_EXPIRED,
                    errorMessage = "同步品項明細時憑證已過期"
                ),
                isRetryable = false
            )
        }

        if (detailReport.syncedDetails.isEmpty()) {
            return AccountSyncStage.Finished(
                outcome = AccountAutoSyncOutcome(
                    accountId = account.id,
                    accountDisplayName = account.displayName,
                    status = AccountAutoSyncStatus.FAILED,
                    failedCount = newInvoices.size,
                    errorMessage = "共發現 ${newInvoices.size} 筆新發票，但明細抓取皆失敗"
                ),
                isRetryable = true
            )
        }

        return AccountSyncStage.ReadyForExport(
            account = account,
            syncedDetails = detailReport.syncedDetails,
            detailFailedCount = detailReport.failedInvNums.size
        )
    }

    private fun buildNoExportAggregateResult(
        targetPeriods: List<BillingPeriod>,
        outcomes: List<AccountAutoSyncOutcome>,
        anyRetryableFailure: Boolean
    ): AutoSyncRunResult {
        val expiredOutcomes = outcomes.filter { it.status == AccountAutoSyncStatus.SESSION_EXPIRED }
        val failedOutcomes = outcomes.filter { it.status == AccountAutoSyncStatus.FAILED }

        return when {
            expiredOutcomes.size == outcomes.size -> {
                AutoSyncRunResult.SkippedSessionExpired(
                    reason = "所有啟用之載具會話皆已過期",
                    accountOutcomes = outcomes
                )
            }

            failedOutcomes.isNotEmpty() && failedOutcomes.size == outcomes.size -> {
                AutoSyncRunResult.Failed(
                    reason = failedOutcomes.first().errorMessage ?: "同步失敗",
                    isRetryable = anyRetryableFailure,
                    accountOutcomes = outcomes
                )
            }

            expiredOutcomes.isNotEmpty() || failedOutcomes.isNotEmpty() -> {
                val abnormalCount = failedOutcomes.sumOf { if (it.failedCount > 0) it.failedCount else 1 } + expiredOutcomes.size
                val summary = (failedOutcomes + expiredOutcomes)
                    .firstNotNullOfOrNull { "${it.accountDisplayName}：${it.errorMessage}" }
                    ?: "部分載具同步異常"
                AutoSyncRunResult.PartialSuccess(
                    importedCount = 0,
                    alreadyExistedCount = 0,
                    failedCount = abnormalCount,
                    errorSummary = summary,
                    accountOutcomes = outcomes,
                    isRetryable = anyRetryableFailure
                )
            }

            else -> {
                AutoSyncRunResult.NoNewInvoices(
                    checkedPeriodCodes = targetPeriods.map { it.rocPeriodCode },
                    accountOutcomes = outcomes
                )
            }
        }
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
