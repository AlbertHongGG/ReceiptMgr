package com.receiptmgr.app.domain.model.lottery

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.serialization.Serializable

/**
 * 財政部統一發票獎別枚舉。
 * 嚴格區分由 UIA listwin 本地對獎之一般獎 (SPECIAL_GRAND..SIXTH) 與 UPI 後端判定之雲端專屬獎。
 */
enum class PrizeType(
    val code: String,
    val displayName: String,
    val bonus: Int,
    val isCloudExclusive: Boolean
) {
    SPECIAL_GRAND("A", "特別獎", 10_000_000, false),
    GRAND("0", "特獎", 2_000_000, false),
    FIRST("1", "頭獎", 200_000, false),
    SECOND("2", "二獎", 40_000, false),
    THIRD("3", "三獎", 10_000, false),
    FOURTH("4", "四獎", 4_000, false),
    FIFTH("5", "五獎", 1_000, false),
    SIXTH("6", "六獎", 200, false),
    CLOUD_1M("C", "雲端專屬獎", 1_000_000, true),
    CLOUD_2000("B", "雲端專屬獎", 2_000, true),
    CLOUD_800("E", "雲端專屬獎", 800, true),
    CLOUD_500("D", "雲端專屬獎", 500, true);

    companion object {
        fun fromCode(code: String): PrizeType? {
            return entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }
        }
    }
}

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
 * 單張發票本地對獎結果。
 */
data class PrizeMatchResult(
    val invoiceNumber: String,
    val sellerName: String,
    val invDate: String,
    val periodCode: String,
    val prizeType: PrizeType?,
    val matchedRule: String = ""
) {
    val isMatched: Boolean get() = prizeType != null
    val bonus: Int get() = prizeType?.bonus ?: 0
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
