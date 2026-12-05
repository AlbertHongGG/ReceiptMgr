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

    @Test
    fun testSameNameOffsetEliminatesCancelledItemsWithoutDistortingOthers() {
        // 真實全家發票 EM-63382583 案例：+98 與 -98 同名沖銷，僅保留 37 與 49
        val detail = InvoiceDetail(
            invNum = "EM63382583",
            invPeriod = "11510",
            sellerName = "全家便利商店股份有限公司天文分公司",
            sellerBan = "28414635",
            sellerAddress = "台北市士林區美崙街118號",
            amount = 86,
            invDate = "2026-09-13",
            invoiceTime = "13:48:01",
            items = listOf(
                InvoiceLineItem(1, "49元霜淇淋(口味不限)075", "1", "37", 37),
                InvoiceLineItem(2, "杯裝木瓜牛奶霜淇淋", "2", "49", 98),
                InvoiceLineItem(3, "杯裝木瓜牛奶霜淇淋", "2", "-49", -98),
                InvoiceLineItem(4, "杯裝木瓜牛奶霜淇淋", "1", "49", 49)
            )
        )

        val dto = EquityTrackerPayloadMapper.toDto(detail)
        assertEquals(2, dto.items.size)
        assertEquals("49元霜淇淋(口味不限)075", dto.items[0].name)
        assertEquals("37", dto.items[0].amount)
        assertEquals("杯裝木瓜牛奶霜淇淋", dto.items[1].name)
        assertEquals("49", dto.items[1].amount)
    }

    @Test
    fun testGeneralDiscountAndZeroDollarItemPreserved() {
        val detail = InvoiceDetail(
            invNum = "AB12345678",
            invPeriod = "11510",
            sellerName = "全家便利商店",
            sellerBan = "12345678",
            sellerAddress = "台北市",
            amount = 90,
            invDate = "2026-09-13",
            invoiceTime = "12:00:00",
            items = listOf(
                InvoiceLineItem(1, "免費贈品", "1", "0", 0),
                InvoiceLineItem(2, "拿鐵", "1", "60", 60),
                InvoiceLineItem(3, "三明治", "1", "40", 40),
                InvoiceLineItem(4, "滿額折價券", "1", "-10", -10)
            )
        )

        val dto = EquityTrackerPayloadMapper.toDto(detail)
        assertEquals(3, dto.items.size)
        assertEquals("0", dto.items[0].amount)
        assertEquals("54", dto.items[1].amount)
        assertEquals("36", dto.items[2].amount)
    }
}
