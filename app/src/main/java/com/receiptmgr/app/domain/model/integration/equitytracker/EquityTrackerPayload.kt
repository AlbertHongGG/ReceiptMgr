package com.receiptmgr.app.domain.model.integration.equitytracker

import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * EquityTracker 收據匯入整合協定常數（Protocol v4 單一事實來源）。
 */
object EquityTrackerProtocol {
    const val SCHEMA_VERSION = 4
    const val DEFAULT_TAIWAN_INVOICE_CURRENCY = "TWD"
}

/**
 * 對接 EquityTracker 所需之營業人資訊值物件契約 (對齊 EquityTracker MerchantInfo)。
 */
@Serializable
data class EquityTrackerMerchantInfoDto(
    @SerialName("name") val name: String? = null,
    @SerialName("taxId") val taxId: String? = null,
    @SerialName("address") val address: String? = null
)

/**
 * 對接 EquityTracker 所需之消費品項明細資料傳輸契約 (Protocol v4 DTO)。
 *
 * - [amount]：精確十進位字串（如 `"95"`、`"12.50"`），由接收端以 `BigDecimal` 轉最小單位整數。
 */
@Serializable
data class EquityTrackerReceiptItemDto(
    @SerialName("name") val name: String,
    @SerialName("amount") val amount: String,
    @SerialName("quantity") val quantity: Int = 1
)

/**
 * 對接 EquityTracker 所需之收據整體資料傳輸契約 (Protocol v4 DTO)。
 *
 * - [title]：交易顯示標題（對應 EquityTracker `transactions.title`）。
 * - [currency]：ISO 4217 三碼大寫幣別代碼（台灣電子發票固定為 `"TWD"`）。
 * - [merchantInfo]：結構化營業人資訊（對應 `merchantName` / `taxId` / `address`）。
 */
@Serializable
data class EquityTrackerReceiptPayloadDto(
    @SerialName("idempotencyKey") val idempotencyKey: String? = null,
    @SerialName("title") val title: String,
    @SerialName("currency") val currency: String,
    @SerialName("merchantInfo") val merchantInfo: EquityTrackerMerchantInfoDto? = null,
    @SerialName("date") val date: String?,
    @SerialName("items") val items: List<EquityTrackerReceiptItemDto>
)

/**
 * 匯出至 EquityTracker 之寫入模式：
 * - [DEDUPLICATE]：背景自動排程使用，若對端已有相同冪等鍵則略過不重複記帳。
 * - [FORCE_INSERT]：使用者手動點擊匯出使用，跳過去重攔截無條件寫入新帳務。
 */
enum class ExportMode {
    DEDUPLICATE,
    FORCE_INSERT
}

/**
 * 單筆發票匯出至外部記帳軟體的明確回執狀態。
 */
sealed interface ExportItemOutcome {
    data class Imported(val insertedCount: Int) : ExportItemOutcome
    data object AlreadyExists : ExportItemOutcome
    data class Failed(val reason: String) : ExportItemOutcome

    val isDelivered: Boolean
        get() = this is Imported || this is AlreadyExists
}

/**
 * 批次匯出中單一索引項目之結果。
 * 以 [index] 為主定位鍵，不依賴 [idempotencyKey] 是否存在。
 */
data class BatchExportItemResult(
    val index: Int,
    val idempotencyKey: String?,
    val outcome: ExportItemOutcome
)

/**
 * 批次匯出整體回執。
 */
data class BatchExportResult(
    val items: List<BatchExportItemResult>,
    val fatalError: String? = null
) {
    val importedCount: Int
        get() = items.count { it.outcome is ExportItemOutcome.Imported }

    val alreadyExistsCount: Int
        get() = items.count { it.outcome is ExportItemOutcome.AlreadyExists }

    val failedCount: Int
        get() = if (fatalError != null && items.isEmpty()) 1 else items.count { it.outcome is ExportItemOutcome.Failed }

    val isFatal: Boolean
        get() = fatalError != null

    val isAllDelivered: Boolean
        get() = fatalError == null && items.all { it.outcome.isDelivered }
}

/**
 * 發票領域模型至 EquityTracker 契約模型轉換器 (純領域轉換，無 Android 依賴)。
 */
object EquityTrackerPayloadMapper {

    /**
     * 將 [InvoiceDetail] 轉換為符合 EquityTracker Protocol v4 規格的 [EquityTrackerReceiptPayloadDto]。
     */
    fun toDto(
        detail: InvoiceDetail,
        currencyCode: String = EquityTrackerProtocol.DEFAULT_TAIWAN_INVOICE_CURRENCY
    ): EquityTrackerReceiptPayloadDto {
        val normalizedCurrency = currencyCode.trim().uppercase(Locale.US)
        require(normalizedCurrency.isNotEmpty()) { "currencyCode must not be blank" }

        val isoDate = formatIsoDate(detail.invDate, detail.invoiceTime)

        val normalizedName = detail.sellerName.trim().ifBlank { null }
        val normalizedTaxId = detail.sellerBan.trim().ifBlank { null }
        val normalizedAddress = detail.sellerAddress.trim().ifBlank { null }

        val merchantInfo = if (normalizedName != null || normalizedTaxId != null || normalizedAddress != null) {
            EquityTrackerMerchantInfoDto(
                name = normalizedName,
                taxId = normalizedTaxId,
                address = normalizedAddress
            )
        } else {
            null
        }

        val items = if (detail.items.isEmpty()) {
            listOf(
                EquityTrackerReceiptItemDto(
                    name = normalizedName ?: "發票消費",
                    amount = detail.amount.toString(),
                    quantity = 1
                )
            )
        } else {
            detail.items.map { item ->
                EquityTrackerReceiptItemDto(
                    name = item.description.ifBlank { "一般品項" },
                    amount = item.amount.toString(),
                    quantity = parseQuantity(item.quantity)
                )
            }
        }

        return EquityTrackerReceiptPayloadDto(
            idempotencyKey = detail.invNum.trim().uppercase(Locale.US).ifBlank { null },
            title = normalizedName ?: "收據消費",
            currency = normalizedCurrency,
            merchantInfo = merchantInfo,
            date = isoDate,
            items = items
        )
    }

    fun parseQuantity(raw: String): Int {
        val cleaned = raw.trim()
        val asDouble = cleaned.toDoubleOrNull() ?: 1.0
        val qty = asDouble.toInt()
        return if (qty > 0) qty else 1
    }

    fun formatIsoDate(date: String, time: String): String? {
        val d = date.trim()
        if (d.isBlank()) return null

        val normalizedDate = when {
            d.length == 8 && d.all { it.isDigit() } -> {
                "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)}"
            }
            d.contains("/") -> d.replace("/", "-")
            else -> d
        }

        val t = time.trim()
        val normalizedTime = when {
            t.isBlank() -> "00:00:00"
            t.length == 5 -> "$t:00"
            t.length == 8 -> t
            else -> "00:00:00"
        }

        return "${normalizedDate}T$normalizedTime"
    }
}
