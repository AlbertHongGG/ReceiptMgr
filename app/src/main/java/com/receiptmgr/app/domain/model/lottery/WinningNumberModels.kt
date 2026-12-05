package com.receiptmgr.app.domain.model.lottery

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.serialization.Serializable

/**
 * 自動匯款排程項目 (對應 /mid/v1/listwin rmts[])。
 */
@Serializable
data class RemitSchedule(
    val type: Int,
    val modifyAtSeconds: Long,
    val transferAtSeconds: Long
) {
    val batchTitle: String
        get() = when (type) {
            1 -> "第一批自動匯款"
            2 -> "第二批自動匯款（補匯）"
            else -> "第 $type 批自動匯款"
        }
}

/**
 * 單一期別統一發票中獎號碼表 (對應官方 WinNumData)。
 */
@Serializable
data class WinningNumberSheet(
    val periodCode: String,
    val startTimestampSeconds: Long,
    val endTimestampSeconds: Long,
    val specialPrize: String,
    val grandPrize: String,
    val firstPrizes: List<String>,
    val remitSchedules: List<RemitSchedule> = emptyList(),
    val fetchedAtMillis: Long = System.currentTimeMillis()
) {
    val period: BillingPeriod
        get() = BillingPeriod.fromGregorianPeriodCode(periodCode)
}

/**
 * 中獎號碼查詢冷卻狀態。
 */
enum class WinningNumberFetchStatus {
    SUCCESS,
    NO_DATA,
    ERROR;

    companion object {
        fun fromStorageValue(raw: String?): WinningNumberFetchStatus {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ERROR
        }
    }
}

/**
 * 中獎號碼查詢記錄（供冷卻防護狀態機使用）。
 */
data class WinningNumberFetchLog(
    val periodCode: String,
    val lastAttemptAtMillis: Long,
    val status: WinningNumberFetchStatus
)

/**
 * Repository 對外回傳之中獎號碼讀取結果（強型別結果封裝）。
 */
sealed interface WinningNumberFetchOutcome {
    data class Available(
        val sheet: WinningNumberSheet,
        val fromCache: Boolean
    ) : WinningNumberFetchOutcome

    data class NotDrawn(
        val period: BillingPeriod
    ) : WinningNumberFetchOutcome

    data class NoDataYet(
        val period: BillingPeriod
    ) : WinningNumberFetchOutcome

    data class SessionExpired(
        val message: String
    ) : WinningNumberFetchOutcome
}
