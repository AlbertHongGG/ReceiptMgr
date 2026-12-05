package com.receiptmgr.app

import com.receiptmgr.app.domain.lottery.InvoicePrizeMatcher
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.log.ApiCategoryType
import com.receiptmgr.app.domain.model.lottery.PrizeType
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.policy.WinningNumberFetchPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun `InvoicePrizeMatcher matches special, grand, first through sixth, and miss accurately`() {
        assertEquals(PrizeType.SPECIAL_GRAND, InvoicePrizeMatcher.match("AB38548029", sampleSheet202606).prizeType)
        assertEquals(PrizeType.GRAND, InvoicePrizeMatcher.match("CD10138845", sampleSheet202606).prizeType)
        assertEquals(PrizeType.FIRST, InvoicePrizeMatcher.match("EF24121106", sampleSheet202606).prizeType)
        assertEquals(PrizeType.SECOND, InvoicePrizeMatcher.match("EF94121106", sampleSheet202606).prizeType)
        assertEquals(PrizeType.THIRD, InvoicePrizeMatcher.match("EF99121106", sampleSheet202606).prizeType)
        assertEquals(PrizeType.FOURTH, InvoicePrizeMatcher.match("EF99921106", sampleSheet202606).prizeType)
        assertEquals(PrizeType.FIFTH, InvoicePrizeMatcher.match("EF99991106", sampleSheet202606).prizeType)
        assertEquals(PrizeType.SIXTH, InvoicePrizeMatcher.match("EF99999106", sampleSheet202606).prizeType)

        val miss = InvoicePrizeMatcher.match("EF99999999", sampleSheet202606)
        assertFalse(miss.isMatched)
        assertNull(miss.prizeType)
    }

    @Test
    fun `InvoicePrizeMatcher matchAll sorts matched prizes descending by bonus`() {
        val invoices = listOf(
            InvoiceHeader(invNum = "AA00000106", sellerName = "超商", amount = 50, invDate = "2026/05/10"),
            InvoiceHeader(invNum = "BB99999999", sellerName = "咖啡", amount = 120, invDate = "2026/05/12"),
            InvoiceHeader(invNum = "CC10138845", sellerName = "書局", amount = 300, invDate = "2026/05/15")
        )

        val results = InvoicePrizeMatcher.matchAll(invoices, sampleSheet202606)
        assertEquals("CC10138845", results[0].invoiceNumber)
        assertEquals(PrizeType.GRAND, results[0].prizeType)
        assertEquals("AA00000106", results[1].invoiceNumber)
        assertEquals(PrizeType.SIXTH, results[1].prizeType)
        assertFalse(results[2].isMatched)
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
