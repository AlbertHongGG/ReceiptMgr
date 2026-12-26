package com.receiptmgr.app.presentation.features.invoice.list

import androidx.compose.runtime.Immutable
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.collections.immutable.ImmutableList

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

@Immutable
data class InvoicePeriodUiModel(
    val period: BillingPeriod,
    val totalAmountText: String,
    val invoiceCountText: String,
    val sectionCountText: String,
    val items: ImmutableList<InvoiceListItemUiModel>
)

@Immutable
sealed interface InvoiceListContentState {
    data object Loading : InvoiceListContentState
    data object Outdated : InvoiceListContentState
    data class Error(val message: String) : InvoiceListContentState
    data object Empty : InvoiceListContentState
    @Immutable
    data class Content(val summary: InvoicePeriodUiModel) : InvoiceListContentState
}

@Immutable
data class InvoiceListUiState(
    val activeAccountId: AccountId? = null,
    val currentPeriod: BillingPeriod = BillingPeriod.current(),
    val periodTitle: String = currentPeriod.displayTitle,
    val periodDateRange: String = "${currentPeriod.apiStartDate} ~ ${currentPeriod.queryEndDate}",
    val canGoNext: Boolean = false,
    val contentState: InvoiceListContentState = InvoiceListContentState.Loading
)
