package com.receiptmgr.app.presentation.features.invoice.list

import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceListUiMapperTest {

    @Test
    fun `map converts period summary and export status into immutable ui model`() {
        val period = BillingPeriod(year = 2026, endMonth = 12)
        val headers = listOf(
            InvoiceHeader(
                invNum = "AB12345678",
                sellerName = "全家便利商店",
                amount = 125,
                invDate = "2026/11/05"
            ),
            InvoiceHeader(
                invNum = "SHORT",
                sellerName = "   ",
                amount = 80,
                invDate = "2026/11/01"
            )
        )
        val summary = PeriodInvoiceSummary.fromInvoices(period, headers)
        val exportedAt = mapOf("AB12345678" to 1700000000000L)

        val uiModel = InvoiceListUiMapper.map(summary, exportedAt)

        assertEquals(period, uiModel.period)
        assertEquals("NT$ 205", uiModel.totalAmountText)
        assertEquals("共 2 筆發票", uiModel.invoiceCountText)
        assertEquals("共 2 筆", uiModel.sectionCountText)
        assertEquals(2, uiModel.items.size)

        val first = uiModel.items[0]
        assertEquals("AB-12345678", first.formattedInvNum)
        assertEquals("全家便利商店", first.sellerDisplayName)
        assertEquals("$125", first.formattedAmount)
        assertTrue(first.isExported)

        val second = uiModel.items[1]
        assertEquals("SHORT", second.formattedInvNum)
        assertEquals("電子發票", second.sellerDisplayName)
        assertEquals("$80", second.formattedAmount)
        assertFalse(second.isExported)
    }
}
