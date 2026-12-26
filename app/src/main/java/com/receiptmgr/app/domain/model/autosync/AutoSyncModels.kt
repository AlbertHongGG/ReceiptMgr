package com.receiptmgr.app.domain.model.autosync

import com.receiptmgr.app.domain.model.auth.AccountId
import java.util.Locale

/**
 * 每日自動同步與匯入全域排程設定值物件 (Immutable Value Object)。
 * 各帳號是否啟用與專屬基準日統一內聚於 [com.receiptmgr.app.domain.model.auth.CarrierAccount]。
 */
data class AutoSyncConfig(
    val enabled: Boolean = false,
    val scheduledHour: Int = 0,
    val scheduledMinute: Int = 0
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
    SKIPPED_NO_ACCOUNTS,
    SKIPPED_SESSION_EXPIRED,
    FAILED
}

enum class AccountAutoSyncStatus {
    IMPORTED,
    NO_NEW_INVOICES,
    PARTIAL_SUCCESS,
    SESSION_EXPIRED,
    FAILED
}

/**
 * 單一載具帳號於本次自動同步中的獨立執行結果。
 */
data class AccountAutoSyncOutcome(
    val accountId: AccountId,
    val accountDisplayName: String,
    val status: AccountAutoSyncStatus,
    val importedCount: Int = 0,
    val alreadyExistedCount: Int = 0,
    val failedCount: Int = 0,
    val totalAmount: Long = 0L,
    val errorMessage: String? = null
)

/**
 * 多帳號單次自動同步管線執行結果（強型別密封階層）。
 */
sealed interface AutoSyncRunResult {

    val status: AutoSyncRunStatus
    val accountOutcomes: List<AccountAutoSyncOutcome>

    data class Success(
        val importedCount: Int,
        val alreadyExistedCount: Int,
        val totalAmount: Long,
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SUCCESS
    }

    data class PartialSuccess(
        val importedCount: Int,
        val alreadyExistedCount: Int,
        val failedCount: Int,
        val errorSummary: String,
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList(),
        val isRetryable: Boolean = false
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.PARTIAL_SUCCESS
    }

    data class NoNewInvoices(
        val checkedPeriodCodes: List<String>,
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.NO_NEW_INVOICES
    }

    data object SkippedDisabled : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SKIPPED_DISABLED
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    }

    data object SkippedNoAccounts : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SKIPPED_NO_ACCOUNTS
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    }

    data class SkippedSessionExpired(
        val reason: String,
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.SKIPPED_SESSION_EXPIRED
    }

    data class Failed(
        val reason: String,
        val isRetryable: Boolean,
        override val accountOutcomes: List<AccountAutoSyncOutcome> = emptyList()
    ) : AutoSyncRunResult {
        override val status: AutoSyncRunStatus = AutoSyncRunStatus.FAILED
    }

    fun toSummaryMessage(): String = when (this) {
        is Success -> {
            val activeImports = accountOutcomes.filter { it.importedCount > 0 }
            val breakdown = if (activeImports.size > 1) {
                "：" + activeImports.joinToString("、") { "${it.accountDisplayName} ${it.importedCount} 筆" }
            } else {
                ""
            }
            if (alreadyExistedCount > 0) {
                "已備份並匯入 $importedCount 筆新發票（$alreadyExistedCount 筆已存在），總計 NT$$totalAmount$breakdown"
            } else {
                "已備份並匯入 $importedCount 筆新發票，總計 NT$$totalAmount$breakdown"
            }
        }

        is PartialSuccess -> {
            val expiredNames = accountOutcomes
                .filter { it.status == AccountAutoSyncStatus.SESSION_EXPIRED }
                .map { it.accountDisplayName }
            when {
                importedCount > 0 && expiredNames.isNotEmpty() ->
                    "已匯入 $importedCount 筆；${expiredNames.joinToString("、")}憑證已過期，請重新登入"
                importedCount == 0 && expiredNames.isNotEmpty() ->
                    "${expiredNames.joinToString("、")}憑證已過期，請重新登入"
                else ->
                    "部分完成：成功 $importedCount 筆、失敗 $failedCount 筆（$errorSummary）"
            }
        }

        is NoNewInvoices -> "檢查完成，所有載具皆無新發票需要匯入"
        is SkippedDisabled -> "自動同步已停用，略過執行"
        is SkippedNoAccounts -> "尚未啟用任何載具帳號參與自動記帳"
        is SkippedSessionExpired -> "載具會話皆已過期，請重新登入後恢復自動同步"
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
    val compactStatusLabel: String
        get() = when (status) {
            AutoSyncRunStatus.SUCCESS -> if (importedCount > 0) "已匯入 $importedCount 筆" else "已是最新"
            AutoSyncRunStatus.PARTIAL_SUCCESS -> "成功 $importedCount · 異常 $failedCount"
            AutoSyncRunStatus.NO_NEW_INVOICES -> "無新發票"
            AutoSyncRunStatus.SKIPPED_DISABLED -> "已停用"
            AutoSyncRunStatus.SKIPPED_NO_ACCOUNTS -> "無啟用帳號"
            AutoSyncRunStatus.SKIPPED_SESSION_EXPIRED -> "憑證已過期"
            AutoSyncRunStatus.FAILED -> "執行失敗"
        }
}
