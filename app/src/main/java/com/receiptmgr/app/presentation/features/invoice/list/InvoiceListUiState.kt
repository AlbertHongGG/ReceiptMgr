package com.receiptmgr.app.presentation.features.invoice.list

import androidx.compose.runtime.Immutable
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.collections.immutable.ImmutableList

/**
 * 單筆發票列表項目的不可變 UI 模型。
 * 所有字串格式化與狀態文字皆於背景執行緒預先計算，確保 LazyColumn 繪製零額外配置。
 */
@Immutable
data class InvoiceListItemUiModel(
    val invNum: String,
    val invDate: String,
    val formattedInvNum: String,
    val sellerDisplayName: String,
    val formattedAmount: String,
    val isExported: Boolean,
    val exportContentDescription: String
)

/**
 * 單一期別發票摘要的不可變 UI 模型。
 */
@Immutable
data class InvoicePeriodUiModel(
    val period: BillingPeriod,
    val totalAmountText: String,
    val invoiceCountText: String,
    val sectionCountText: String,
    val items: ImmutableList<InvoiceListItemUiModel>
)

/**
 * 發票清單內容區域的互斥狀態機，消除多餘布林旗標組合。
 */
@Immutable
sealed interface InvoiceListContentState {
    data object Loading : InvoiceListContentState
    data object Outdated : InvoiceListContentState
    data class Error(val message: String) : InvoiceListContentState
    data object Empty : InvoiceListContentState
    @Immutable
    data class Content(val summary: InvoicePeriodUiModel) : InvoiceListContentState
}

/**
 * 發票清單畫面唯一不可變狀態模型。
 * 嚴格只管理當前期別與其渲染狀態，不包含任何跨期別快取或捲動座標。
 */
@Immutable
data class InvoiceListUiState(
    val currentPeriod: BillingPeriod = BillingPeriod.current(),
    val periodTitle: String = currentPeriod.displayTitle,
    val periodDateRange: String = "${currentPeriod.apiStartDate} ~ ${currentPeriod.queryEndDate}",
    val canGoNext: Boolean = false,
    val contentState: InvoiceListContentState = InvoiceListContentState.Loading
)
