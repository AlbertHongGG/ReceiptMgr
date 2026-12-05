package com.receiptmgr.app

import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerPayloadMapper
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerReceiptPayloadDto
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class EquityTrackerPayloadMapperTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun testStandardDetailMappingWithMerchantInfoAndDefaultTwdCurrency() {
        val detail = InvoiceDetail(
            invNum = "AB12345678",
            invPeriod = "11512",
            sellerName = "全聯實業股份有限公司",
            sellerBan = "22880011",
            sellerAddress = "台北市中山區",
            amount = 215,
            invDate = "2026-11-10",
            invoiceTime = "14:35:20",
            items = listOf(
                InvoiceLineItem(rowNum = 1, description = "鮮乳", quantity = "1", unitPrice = "95", amount = 95),
                InvoiceLineItem(rowNum = 2, description = "抽取式衛生紙", quantity = "2", unitPrice = "60", amount = 120)
            )
        )

        val dto = EquityTrackerPayloadMapper.toDto(detail)

        assertEquals("AB12345678", dto.idempotencyKey)
        assertEquals("全聯實業股份有限公司", dto.title)
        assertEquals("TWD", dto.currency)
        assertNotNull(dto.merchantInfo)
        assertEquals("全聯實業股份有限公司", dto.merchantInfo?.name)
        assertEquals("22880011", dto.merchantInfo?.taxId)
        assertEquals("台北市中山區", dto.merchantInfo?.address)
        assertEquals("2026-11-10T14:35:20", dto.date)
        assertEquals(2, dto.items.size)
        assertEquals("95", dto.items[0].amount)
        assertEquals("120", dto.items[1].amount)

        val jsonString = json.encodeToString(dto)
        val decoded = json.decodeFromString<EquityTrackerReceiptPayloadDto>(jsonString)
        assertEquals(dto, decoded)
    }

    @Test
    fun testCustomCurrencyNormalizationAndBlankValidation() {
        val detail = InvoiceDetail(
            invNum = "JP99887766",
            invPeriod = "11512",
            sellerName = "一蘭拉麵",
            sellerBan = "",
            sellerAddress = "東京都新宿區",
            amount = 1080,
            invDate = "2026-12-04",
            invoiceTime = "19:30:00",
            items = emptyList()
        )

        val dto = EquityTrackerPayloadMapper.toDto(detail, currencyCode = " jpy ")
        assertEquals("JPY", dto.currency)
        assertEquals("1080", dto.items[0].amount)

        assertThrows(IllegalArgumentException::class.java) {
            EquityTrackerPayloadMapper.toDto(detail, currencyCode = "   ")
        }
    }

    @Test
    fun testEmptyItemsSyntheticFallbackAndBlankFieldNormalization() {
        val detail = InvoiceDetail(
            invNum = "CD87654321",
            invPeriod = "11512",
            sellerName = "統一超商",
            sellerBan = "   ",
            sellerAddress = "",
            amount = 85,
            invDate = "2026-11-09",
            invoiceTime = "",
            items = emptyList()
        )

        val dto = EquityTrackerPayloadMapper.toDto(detail)

        assertEquals("統一超商", dto.title)
        assertEquals("TWD", dto.currency)
        assertEquals("統一超商", dto.merchantInfo?.name)
        assertNull(dto.merchantInfo?.taxId)
        assertNull(dto.merchantInfo?.address)
        assertEquals("2026-11-09T00:00:00", dto.date)
        assertEquals(1, dto.items.size)
        assertEquals("統一超商", dto.items[0].name)
        assertEquals("85", dto.items[0].amount)
        assertEquals(1, dto.items[0].quantity)
    }

    @Test
    fun testDateFormatNormalization() {
        assertEquals("2026-11-05T12:00:00", EquityTrackerPayloadMapper.formatIsoDate("20261105", "12:00:00"))
        assertEquals("2026-11-05T08:30:00", EquityTrackerPayloadMapper.formatIsoDate("2026/11/05", "08:30:00"))
        assertEquals("2026-11-05T16:20:00", EquityTrackerPayloadMapper.formatIsoDate("2026-11-05", "16:20"))
        assertEquals("2026-11-05T00:00:00", EquityTrackerPayloadMapper.formatIsoDate("2026-11-05", ""))
        assertNull(EquityTrackerPayloadMapper.formatIsoDate("  ", ""))
    }

    @Test
    fun testQuantityParsing() {
        assertEquals(1, EquityTrackerPayloadMapper.parseQuantity("1"))
        assertEquals(3, EquityTrackerPayloadMapper.parseQuantity("3.00"))
        assertEquals(1, EquityTrackerPayloadMapper.parseQuantity("0"))
        assertEquals(1, EquityTrackerPayloadMapper.parseQuantity("-5"))
        assertEquals(1, EquityTrackerPayloadMapper.parseQuantity("abc"))
    }

    @Test
    fun testHeaderToDtoMapping() {
        val header = InvoiceHeader(
            invNum = "EU29788453",
            invPeriod = "11510",
            sellerName = "全聯實業股份有限公司新興七賢二分公司",
            sellerBan = "12345678",
            sellerAddress = "高雄市新興區",
            amount = 177,
            invDate = "2026-09-23",
            invoiceTime = "15:20:11"
        )
        val synthesizedDetail = InvoiceDetail(
            invNum = header.invNum,
            invPeriod = header.invPeriod,
            sellerName = header.sellerName,
            sellerBan = header.sellerBan,
            sellerAddress = header.sellerAddress,
            amount = header.amount,
            invDate = header.invDate,
            invoiceTime = header.invoiceTime,
            cardNo = header.cardNo,
            items = emptyList()
        )
        val dto = EquityTrackerPayloadMapper.toDto(synthesizedDetail)

        assertEquals("TWD", dto.currency)
        assertEquals("全聯實業股份有限公司新興七賢二分公司", dto.title)
        assertEquals("12345678", dto.merchantInfo?.taxId)
        assertEquals("高雄市新興區", dto.merchantInfo?.address)
        assertEquals("2026-09-23T15:20:11", dto.date)
        assertEquals(1, dto.items.size)
        assertEquals("177", dto.items[0].amount)
    }
}
