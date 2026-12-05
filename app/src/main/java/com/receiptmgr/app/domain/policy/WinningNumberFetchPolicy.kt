package com.receiptmgr.app.domain.policy

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import java.time.LocalDate

/**
 * 中獎號碼查詢決策狀態機 (對應 Phase 9 TraditionalWinListCallDecision)。
 *
 * 職責：
 * 1. 未到開獎日 (次月 25 日前) 直接回傳 [Decision.NotDrawn]，避免無效網路請求。
 * 2. 已開獎期別之開獎號碼具不可變性，命中本地快取即回傳 [Decision.UseCache]（除非使用者強制刷新）。
 * 3. 若近期剛查詢且伺服器回傳 901 (NO_DATA) 或失敗，在冷卻窗口內自動阻擋重複呼叫。
 */
object WinningNumberFetchPolicy {

    const val DEFAULT_NO_DATA_COOLDOWN_MILLIS = 15L * 60L * 1000L

    sealed interface Decision {
        data class NotDrawn(val period: BillingPeriod) : Decision
        data class UseCache(val sheet: WinningNumberSheet) : Decision
        data class CoolingDown(val log: WinningNumberFetchLog) : Decision
        data object FetchRemote : Decision
    }

    fun decide(
        period: BillingPeriod,
        referenceDate: LocalDate = LocalDate.now(BillingPeriod.TAIPEI_ZONE),
        nowMillis: Long = System.currentTimeMillis(),
        cachedSheet: WinningNumberSheet?,
        fetchLog: WinningNumberFetchLog?,
        forceRefresh: Boolean = false,
        cooldownMillis: Long = DEFAULT_NO_DATA_COOLDOWN_MILLIS
    ): Decision {
        if (!period.isDrawn(referenceDate)) {
            return Decision.NotDrawn(period)
        }

        if (cachedSheet != null && !forceRefresh) {
            return Decision.UseCache(cachedSheet)
        }

        if (!forceRefresh && fetchLog != null && fetchLog.status == WinningNumberFetchStatus.NO_DATA) {
            val elapsed = nowMillis - fetchLog.lastAttemptAtMillis
            if (elapsed in 0 until cooldownMillis) {
                return Decision.CoolingDown(fetchLog)
            }
        }

        return Decision.FetchRemote
    }
}
