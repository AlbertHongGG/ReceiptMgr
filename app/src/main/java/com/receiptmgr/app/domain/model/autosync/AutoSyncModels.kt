package com.receiptmgr.app.domain.model.autosync

import java.util.Locale

/**
 * 每日自動同步與匯入設定值物件 (Immutable Value Object)。
 *
 * @property enabled 是否啟用每日自動同步與匯入
 * @property scheduledHour 每日排程執行小時 (0..23，預設 0 代表午夜 00:00)
 * @property scheduledMinute 每日排程執行分鐘 (0..59，預設 0)
 * @property baselineDate 啟用基準日 (格式 YYYYMMDD)。僅自動匯入開立日期 >= baselineDate 之發票，
 *                        避免首次啟用時將歷史舊發票誤倒入記帳軟體。
 */
data class AutoSyncConfig(
    val enabled: Boolean = false,
    val scheduledHour: Int = 0,
    val scheduledMinute: Int = 0,
    val baselineDate: String? = null
) {
    init {
        require(scheduledHour in 0..23) { "scheduledHour must be in 0..23, got $scheduledHour" }
        require(scheduledMinute in 0..59) { "scheduledMinute must be in 0..59, got $scheduledMinute" }
    }

    val formattedTime: String
        get() = String.format(Locale.US, "%02d:%02d", scheduledHour, scheduledMinute)
}

enum class AutoSyncTriggerSource {
    SCHEDULED,
    MANUAL
}

enum class AutoSyncRunStatus {
    SUCCESS,
    PARTIAL_SUCCESS,
    NO_NEW_INVOICES,
    SKIPPED_DISABLED,
    SKIPPED_SESSION_EXPIRED,
    FAILED
}

/**
 * 單次自動同步管線執行結果（強型別密封階層）。
 */
sealed interface AutoSyncRunResult {

    val status: AutoSyncRunStatus

    data class Success(
        val importedCount: Int,
        val alreadyExistedCount: Int,
        val totalAmount: Long
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SUCCESS
    }

    data class PartialSuccess(
        val importedCount: Int,
        val alreadyExistedCount: Int,
        val failedCount: Int,
        val errorSummary: String
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.PARTIAL_SUCCESS
    }

    data class NoNewInvoices(
        val checkedPeriodCodes: List<String>
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.NO_NEW_INVOICES
    }

    data object SkippedDisabled : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SKIPPED_DISABLED
    }

    data class SkippedSessionExpired(
        val reason: String
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SKIPPED_SESSION_EXPIRED
    }

    data class Failed(
        val reason: String,
        val isRetryable: Boolean
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.FAILED
    }

    fun toSummaryMessage(): String = when (this) {
        is Success -> {
            if (alreadyExistedCount > 0) {
                "已備份並匯入 $importedCount 筆新發票（$alreadyExistedCount 筆已存在），總計 NT$$totalAmount"
            } else {
                "已備份並匯入 $importedCount 筆新發票，總計 NT$$totalAmount"
            }
        }
        is PartialSuccess -> "部分完成：成功 $importedCount 筆、失敗 $failedCount 筆（$errorSummary）"
        is NoNewInvoices -> "檢查完成，無新發票需要匯入"
        is SkippedDisabled -> "自動同步已停用，略過執行"
        is SkippedSessionExpired -> "載具會話已過期，請重新登入後恢復自動同步"
        is Failed -> "自動同步失敗：$reason"
    }
}

/**
 * 持久化保存之最近一次自動同步執行摘要紀錄。
 */
data class AutoSyncRunRecord(
    val executedAtEpochMillis: Long,
    val triggerSource: AutoSyncTriggerSource,
    val status: AutoSyncRunStatus,
    val summaryMessage: String,
    val importedCount: Int = 0,
    val failedCount: Int = 0
) {
    /**
     * 專供設定頁單行副標顯示之精簡標籤（嚴格控制在短字數內，避免截斷）。
     */
    val compactStatusLabel: String
        get() = when (status) {
            AutoSyncRunStatus.SUCCESS -> if (importedCount > 0) "已匯入 $importedCount 筆" else "已是最新"
            AutoSyncRunStatus.PARTIAL_SUCCESS -> "成功 $importedCount · 失敗 $failedCount"
            AutoSyncRunStatus.NO_NEW_INVOICES -> "無新發票"
            AutoSyncRunStatus.SKIPPED_DISABLED -> "已停用"
            AutoSyncRunStatus.SKIPPED_SESSION_EXPIRED -> "憑證已過期"
            AutoSyncRunStatus.FAILED -> "執行失敗"
        }
}
