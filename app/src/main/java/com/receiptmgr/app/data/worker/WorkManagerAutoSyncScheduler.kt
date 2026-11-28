package com.receiptmgr.app.data.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.policy.ScheduleDelayCalculator
import com.receiptmgr.app.domain.service.AutoSyncScheduler
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * 基於 Android WorkManager 之每日自動同步排程器實作。
 */
class WorkManagerAutoSyncScheduler(
    private val context: Context
) : AutoSyncScheduler {

    companion object {
        const val UNIQUE_PERIODIC_WORK_NAME = "daily_invoice_auto_sync_periodic"
        const val UNIQUE_MANUAL_WORK_NAME = "daily_invoice_auto_sync_manual"
    }

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override fun scheduleDaily(config: AutoSyncConfig) {
        if (!config.enabled) {
            cancelDaily()
            return
        }

        val initialDelay = ScheduleDelayCalculator.calculateInitialDelay(
            now = ZonedDateTime.now(),
            targetHour = config.scheduledHour,
            targetMinute = config.scheduledMinute
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<DailyInvoiceSyncWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelay.toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .setInputData(
                workDataOf(DailyInvoiceSyncWorker.KEY_TRIGGER_SOURCE to AutoSyncTriggerSource.SCHEDULED.name)
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    override fun cancelDaily() {
        workManager.cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
    }

    override fun triggerImmediate() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<DailyInvoiceSyncWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(DailyInvoiceSyncWorker.KEY_TRIGGER_SOURCE to AutoSyncTriggerSource.MANUAL.name)
            )
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_MANUAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
