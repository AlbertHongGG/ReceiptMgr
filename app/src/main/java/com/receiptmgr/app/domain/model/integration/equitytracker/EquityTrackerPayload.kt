package com.receiptmgr.app.domain.model.integration.equitytracker

import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 對接 EquityTracker 所需之消費品項明細資料傳輸契約 (DTO)。
 */
@Serializable
data class EquityTrackerReceiptItemDto(
    @SerialName("name") val name: String,
    @SerialName("amount") val amount: Double,
    @SerialName("quantity") val quantity: Int = 1
)

/**
 * 對接 EquityTracker 所需之收據整體資料傳輸契約 (Protocol v2 DTO)。
 *
 * @property idempotencyKey 選填之來源端冪等鍵（由 EquityTracker 搭配 callingPackage 組成複合主鍵）。
 *                          本 App 以發票號碼填入；無發票號碼之其他來源 App 可留空。
 */
@Serializable
data class EquityTrackerReceiptPayloadDto(
    @SerialName("idempotencyKey") val idempotencyKey: String? = null,
    @SerialName("merchant") val merchant: String?,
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
     * 將 [InvoiceDetail] 轉換為符合 EquityTracker Protocol v2 規格的 [EquityTrackerReceiptPayloadDto]。
     */
    fun toDto(detail: InvoiceDetail): EquityTrackerReceiptPayloadDto {
        val isoDate = formatIsoDate(detail.invDate, detail.invoiceTime)

        // 空品項保底機制：若發票無細項，以總額與商家合成單一項目，防止記帳軟體拒收
        val items = if (detail.items.isEmpty()) {
            listOf(
                EquityTrackerReceiptItemDto(
                    name = detail.sellerName.ifBlank { "發票消費" },
                    amount = detail.amount.toDouble(),
                    quantity = 1
                )
            )
        } else {
            detail.items.map { item ->
                EquityTrackerReceiptItemDto(
                    name = item.description.ifBlank { "一般品項" },
                    amount = item.amount.toDouble(),
                    quantity = parseQuantity(item.quantity)
                )
            }
        }

        return EquityTrackerReceiptPayloadDto(
            idempotencyKey = detail.invNum.trim().uppercase().ifBlank { null },
            merchant = detail.sellerName.ifBlank { "收據消費" },
            date = isoDate,
            items = items
        )
    }

    /**
     * 解析數量字串，確保為不小於 1 之正整數。
     */
    fun parseQuantity(raw: String): Int {
        val cleaned = raw.trim()
        val asDouble = cleaned.toDoubleOrNull() ?: 1.0
        val qty = asDouble.toInt()
        return if (qty > 0) qty else 1
    }

    /**
     * 將 invDate 與 invoiceTime 正規化為標準 ISO-8601 (yyyy-MM-ddTHH:mm:ss)。
     */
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
