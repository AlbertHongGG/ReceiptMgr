package com.receiptmgr.app

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.policy.NewInvoiceFilterPolicy
import com.receiptmgr.app.domain.policy.ScheduleDelayCalculator
import com.receiptmgr.app.domain.policy.SyncPeriodResolver
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AutoSyncPolicyTest {

    private val taipeiZone = ZoneId.of("Asia/Taipei")

    @Test
    fun testScheduleDelayBeforeMidnightSameDay() {
        val now = ZonedDateTime.of(2026, 11, 28, 22, 30, 0, 0, taipeiZone)
        val delay = ScheduleDelayCalculator.calculateInitialDelay(now, targetHour = 0, targetMinute = 0)
        assertEquals(Duration.ofMinutes(90), delay)
    }

    @Test
    fun testScheduleDelayExactlyAtTargetSchedulesNextDay() {
        val now = ZonedDateTime.of(2026, 11, 28, 0, 0, 0, 0, taipeiZone)
        val delay = ScheduleDelayCalculator.calculateInitialDelay(now, targetHour = 0, targetMinute = 0)
        assertEquals(Duration.ofHours(24), delay)
    }

    @Test
    fun testScheduleDelayForFutureTimeSameDay() {
        val now = ZonedDateTime.of(2026, 11, 28, 8, 15, 0, 0, taipeiZone)
        val delay = ScheduleDelayCalculator.calculateInitialDelay(now, targetHour = 9, targetMinute = 0)
        assertEquals(Duration.ofMinutes(45), delay)
    }

    @Test
    fun testSyncPeriodResolverIncludesPreviousPeriodWithinGraceDays() {
        // 3/1 為 3-4 月新期別第 1 天 -> 需同時檢查 3-4 月與 1-2 月
        val marchFirst = SyncPeriodResolver.resolvePeriods(LocalDate.of(2026, 3, 1))
        assertEquals(listOf(BillingPeriod(2026, 4), BillingPeriod(2026, 2)), marchFirst)

        // 1/3 跨年新期別第 3 天 -> 需同時檢查 2026 1-2 月與 2025 11-12 月
        val janThird = SyncPeriodResolver.resolvePeriods(LocalDate.of(2026, 1, 3))
        assertEquals(listOf(BillingPeriod(2026, 2), BillingPeriod(2025, 12)), janThird)
    }

    @Test
    fun testSyncPeriodResolverSinglePeriodOutsideGraceWindow() {
        // 3/8 超出 7 天寬限期 -> 僅檢查當期
        val marchEighth = SyncPeriodResolver.resolvePeriods(LocalDate.of(2026, 3, 8))
        assertEquals(listOf(BillingPeriod(2026, 4)), marchEighth)

        // 4/1 為雙月期別第 2 個月 -> 僅檢查當期
        val aprilFirst = SyncPeriodResolver.resolvePeriods(LocalDate.of(2026, 4, 1))
        assertEquals(listOf(BillingPeriod(2026, 4)), aprilFirst)
    }

    @Test
    fun testNewInvoiceFilterPolicyRespectsBaselineAndExportedSet() {
        val invoices = listOf(
            InvoiceHeader(invNum = "OLD0000001", invPeriod = "11512", sellerName = "舊發票", amount = 50, invDate = "2026-11-27", invoiceTime = "23:59:00"),
            InvoiceHeader(invNum = "EXP0000002", invPeriod = "11512", sellerName = "已匯出", amount = 100, invDate = "2026-11-28", invoiceTime = "10:00:00"),
            InvoiceHeader(invNum = "NEW0000003", invPeriod = "11512", sellerName = "新發票B", amount = 120, invDate = "2026/11/29", invoiceTime = "09:00:00"),
            InvoiceHeader(invNum = "NEW0000004", invPeriod = "11512", sellerName = "新發票A", amount = 80, invDate = "20261128", invoiceTime = "18:00:00"),
            // 重複發票號測試去重
            InvoiceHeader(invNum = "new0000004", invPeriod = "11512", sellerName = "新發票A重複", amount = 80, invDate = "20261128", invoiceTime = "18:00:00")
        )

        val filtered = NewInvoiceFilterPolicy.filterNewUnexported(
            invoices = invoices,
            exportedInvNums = setOf("EXP0000002"),
            baselineDate = "20261128"
        )

        assertEquals(listOf("NEW0000004", "NEW0000003"), filtered.map { it.invNum })
    }
}
