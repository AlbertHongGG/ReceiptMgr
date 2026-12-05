package com.receiptmgr.app.presentation.features.invoice.list

import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import kotlinx.collections.immutable.toImmutableList

/**
 * 負責將 Domain 層的 [PeriodInvoiceSummary] 與匯出紀錄映射為不可變 UI 模型。
 * 應於背景執行緒 (Dispatchers.Default) 執行，避免佔用主執行緒幀預算。
 */
object InvoiceListUiMapper {

    fun map(
        summary: PeriodInvoiceSummary,
        exportedAt: Map<String, Long>
    ): InvoicePeriodUiModel {
        val items = summary.invoices.map { header ->
            mapItem(
                header = header,
                isExported = exportedAt.containsKey(header.invNum)
            )
        }.toImmutableList()

        return InvoicePeriodUiModel(
            period = summary.period,
            totalAmountText = "NT$ ${summary.totalAmount}",
            invoiceCountText = "共 ${summary.invoiceCount} 筆發票",
            sectionCountText = "共 ${summary.invoiceCount} 筆",
            items = items
        )
    }

    fun mapItem(
        header: InvoiceHeader,
        isExported: Boolean
    ): InvoiceListItemUiModel {
        return InvoiceListItemUiModel(
            invNum = header.invNum,
            invDate = header.invDate,
            formattedInvNum = formatInvNum(header.invNum),
            sellerDisplayName = header.sellerName.ifBlank { "電子發票" },
            formattedAmount = "$${header.amount}",
            isExported = isExported,
            exportContentDescription = if (isExported) {
                "已傳送至 EquityTracker (點擊可重新傳送)"
            } else {
                "傳送至 EquityTracker"
            }
        )
    }

    private fun formatInvNum(invNum: String): String {
        return if (invNum.length == 10) {
            "${invNum.substring(0, 2)}-${invNum.substring(2)}"
        } else {
            invNum
        }
    }
}
