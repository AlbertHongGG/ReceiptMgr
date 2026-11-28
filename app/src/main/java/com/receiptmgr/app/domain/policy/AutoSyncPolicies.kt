package com.receiptmgr.app.domain.policy

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * 每日定時排程延遲計算純策略。
 */
object ScheduleDelayCalculator {

    /**
     * 計算自 [now] 起算，距離下一次 [targetHour]:[targetMinute]:00 的時間差。
     * 若今日目標時刻已過或與現在相同（<= now），自動順延至明日同一時刻。
     */
    fun calculateInitialDelay(
        now: ZonedDateTime,
        targetHour: Int,
        targetMinute: Int
    ): Duration {
        require(targetHour in 0..23) { "targetHour must be in 0..23" }
        require(targetMinute in 0..59) { "targetMinute must be in 0..59" }

        var nextRun = now
            .withHour(targetHour)
            .withMinute(targetMinute)
            .withSecond(0)
            .withNano(0)

        if (!nextRun.isAfter(now)) {
            nextRun = nextRun.plusDays(1)
        }

        return Duration.between(now, nextRun)
    }
}

/**
 * 雙月期別查詢解析策略。
 *
 * 財政部載具發票通常有 24–48 小時商家上傳延遲；若執行日落在新雙月期別前 [crossPeriodGraceDays] 天
 * （奇數月 1 日至第 N 日，如 3/1–3/7、1/1–1/7），同時納入「當期 + 上一期」避免跨月漏單。
 */
object SyncPeriodResolver {

    const val DEFAULT_CROSS_PERIOD_GRACE_DAYS = 7

    fun resolvePeriods(
        today: LocalDate,
        crossPeriodGraceDays: Int = DEFAULT_CROSS_PERIOD_GRACE_DAYS
    ): List<BillingPeriod> {
        val current = BillingPeriod.fromLocalDate(today)
        val isStartMonthOfPeriod = today.monthValue == current.startMonth
        return if (isStartMonthOfPeriod && today.dayOfMonth <= crossPeriodGraceDays) {
            listOf(current, current.previous())
        } else {
            listOf(current)
        }
    }
}

/**
 * 新發票判定與防洪過濾策略。
 *
 * 規則：
 * 1. 排除已在 [exportedInvNums] 中標記為已匯出的發票。
 * 2. 若設定了 [baselineDate] (YYYYMMDD)，僅保留開立日期 >= baselineDate 之發票，
 *    確保首次啟用功能前的歷史發票不被自動匯入。
 * 3. 以 invNum 去重（避免多期別合併時出現重複項目），並依日期時間升序排列以利依序入帳。
 */
object NewInvoiceFilterPolicy {

    fun filterNewUnexported(
        invoices: List<InvoiceHeader>,
        exportedInvNums: Set<String>,
        baselineDate: String?
    ): List<InvoiceHeader> {
        val normalizedBaseline = baselineDate?.let { normalizeDateYyyyMmDd(it) }
        val normalizedExported = exportedInvNums.map { it.trim().uppercase() }.toSet()

        return invoices
            .distinctBy { it.invNum.trim().uppercase() }
            .filter { invoice ->
                val cleanInvNum = invoice.invNum.trim().uppercase()
                if (cleanInvNum.isBlank() || cleanInvNum in normalizedExported) {
                    return@filter false
                }
                if (normalizedBaseline != null) {
                    val normalizedInvDate = normalizeDateYyyyMmDd(invoice.invDate)
                    if (normalizedInvDate == null || normalizedInvDate < normalizedBaseline) {
                        return@filter false
                    }
                }
                true
            }
            .sortedWith(
                compareBy<InvoiceHeader> { normalizeDateYyyyMmDd(it.invDate) ?: "" }
                    .thenBy { it.invoiceTime }
                    .thenBy { it.invNum }
            )
    }

    /**
     * 將常見日期字串 (YYYY/MM/DD, YYYY-MM-DD, YYYYMMDD) 正規化為 8 碼 YYYYMMDD。
     */
    fun normalizeDateYyyyMmDd(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 8) digits else null
    }
}
