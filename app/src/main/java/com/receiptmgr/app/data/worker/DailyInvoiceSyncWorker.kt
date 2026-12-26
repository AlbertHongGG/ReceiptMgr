package com.receiptmgr.app.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.receiptmgr.app.ReceiptMgrApplication
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource

/**
 * 每日自動同步與匯入背景 Worker。
 * 僅作為 WorkManager 與 Domain Orchestrator 之間的輕量橋接層，不含任何商業邏輯。
 */
class DailyInvoiceSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val KEY_TRIGGER_SOURCE = "trigger_source"
        private const val MAX_RETRY_ATTEMPTS = 3
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? ReceiptMgrApplication ?: return Result.failure()
        val triggerSource = inputData.getString(KEY_TRIGGER_SOURCE)
            ?.let { runCatching { AutoSyncTriggerSource.valueOf(it) }.getOrNull() }
            ?: AutoSyncTriggerSource.SCHEDULED

        val runResult = app.appContainer.dailyInvoiceAutoSyncOrchestrator.execute(triggerSource)
        val shouldRetry = when (runResult) {
            is AutoSyncRunResult.Failed -> runResult.isRetryable
            is AutoSyncRunResult.PartialSuccess -> runResult.isRetryable
            else -> false
        }

        return if (shouldRetry && runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }
}
