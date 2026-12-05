package com.receiptmgr.app

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.log.ApiCategoryType
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.policy.WinningNumberFetchPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WinningNumberDomainTest {

    private val sampleSheet202606 = WinningNumberSheet(
        periodCode = "202606",
        startTimestampSeconds = 1785945600L,
        endTimestampSeconds = 1793894399L,
        specialPrize = "38548029",
        grandPrize = "10138845",
        firstPrizes = listOf("24121106", "28589937", "83663333")
    )

    @Test
    fun `BillingPeriod drawDateLocalDate and latestDrawn handles regular and cross-year periods`() {
        val p202606 = BillingPeriod(2026, 6)
        assertEquals("202606", p202606.gregorianPeriodCode)
        assertEquals(LocalDate.of(2026, 7, 25), p202606.drawDateLocalDate)
        assertFalse(p202606.isDrawn(LocalDate.of(2026, 7, 24)))
        assertTrue(p202606.isDrawn(LocalDate.of(2026, 7, 25)))

        val p202512 = BillingPeriod(2025, 12)
        assertEquals(LocalDate.of(2026, 1, 25), p202512.drawDateLocalDate)

        // 2026-09-24 尚未開 7-8 月獎，最新已開獎應為 5-6 月 (202606)
        assertEquals(BillingPeriod(2026, 6), BillingPeriod.latestDrawn(LocalDate.of(2026, 9, 24)))
        // 2026-09-25 當日已開 7-8 月獎 (202608)
        assertEquals(BillingPeriod(2026, 8), BillingPeriod.latestDrawn(LocalDate.of(2026, 9, 25)))
        // 解析西元期別代碼
        assertEquals(BillingPeriod(2026, 8), BillingPeriod.fromGregorianPeriodCode("202608"))
    }

    @Test
    fun `WinningNumberFetchPolicy enforces not-drawn, cache hit, cooldown, and forceRefresh`() {
        val period = BillingPeriod(2026, 8) // draws on 2026-09-25

        // 未開獎日
        val notDrawn = WinningNumberFetchPolicy.decide(
            period = period,
            referenceDate = LocalDate.of(2026, 9, 24),
            cachedSheet = null,
            fetchLog = null
        )
        assertTrue(notDrawn is WinningNumberFetchPolicy.Decision.NotDrawn)

        // 已開獎 + 有快取 -> UseCache
        val useCache = WinningNumberFetchPolicy.decide(
            period = period,
            referenceDate = LocalDate.of(2026, 9, 25),
            cachedSheet = sampleSheet202606.copy(periodCode = "202608"),
            fetchLog = null,
            forceRefresh = false
        )
        assertTrue(useCache is WinningNumberFetchPolicy.Decision.UseCache)

        // 已開獎 + 無快取 + NO_DATA 冷卻中 -> CoolingDown
        val nowMs = 1_000_000L
        val cooling = WinningNumberFetchPolicy.decide(
            period = period,
            referenceDate = LocalDate.of(2026, 9, 25),
            nowMillis = nowMs,
            cachedSheet = null,
            fetchLog = WinningNumberFetchLog(
                periodCode = "202608",
                lastAttemptAtMillis = nowMs - 60_000L,
                status = WinningNumberFetchStatus.NO_DATA
            ),
            forceRefresh = false
        )
        assertTrue(cooling is WinningNumberFetchPolicy.Decision.CoolingDown)

        // 強制刷新繞過快取與冷卻
        val forced = WinningNumberFetchPolicy.decide(
            period = period,
            referenceDate = LocalDate.of(2026, 9, 25),
            nowMillis = nowMs,
            cachedSheet = sampleSheet202606.copy(periodCode = "202608"),
            fetchLog = WinningNumberFetchLog(
                periodCode = "202608",
                lastAttemptAtMillis = nowMs - 60_000L,
                status = WinningNumberFetchStatus.NO_DATA
            ),
            forceRefresh = true
        )
        assertTrue(forced is WinningNumberFetchPolicy.Decision.FetchRemote)
    }

    @Test
    fun `ApiCategoryType classifies listwin endpoint as WINNING_NUMBERS`() {
        assertEquals(ApiCategoryType.WINNING_NUMBERS, ApiCategoryType.fromEndpoint("POST /mid/v1/listwin"))
        assertEquals(
            ApiCategoryType.WINNING_NUMBERS,
            ApiCategoryType.fromEndpoint("https://uia.einvoice.nat.gov.tw/mid/v1/listwin")
        )
    }
}
