package com.receiptmgr.app.presentation.features.lottery

import androidx.compose.runtime.Immutable
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.collections.immutable.ImmutableList

enum class ClaimStatusBadgeType {
    UPCOMING,
    CLAIMING,
    EXPIRED
}

@Immutable
data class FirstPrizeNumberUiModel(
    val fullNumber: String,
    val prefixFive: String,
    val tailThree: String
)

@Immutable
data class SecondaryPrizeRuleUiModel(
    val title: String,
    val ruleText: String,
    val bonusText: String
)

@Immutable
data class RemitScheduleUiModel(
    val batchTitle: String,
    val modifyDeadlineText: String,
    val transferDateText: String
)

@Immutable
data class MatchedInvoiceUiModel(
    val invNum: String,
    val formattedInvNum: String,
    val invDate: String,
    val sellerName: String,
    val prizeName: String,
    val bonusText: String,
    val matchedRule: String
)

@Immutable
sealed interface LocalPrizeCheckUiState {
    data object NoLocalInvoices : LocalPrizeCheckUiState

    @Immutable
    data class NoneMatched(val checkedCount: Int) : LocalPrizeCheckUiState

    @Immutable
    data class Matched(
        val checkedCount: Int,
        val matchedCount: Int,
        val totalBonusText: String,
        val items: ImmutableList<MatchedInvoiceUiModel>
    ) : LocalPrizeCheckUiState
}

@Immutable
data class WinningNumbersDetailUiModel(
    val period: BillingPeriod,
    val claimDateRangeText: String,
    val claimStatusText: String,
    val claimStatusType: ClaimStatusBadgeType,
    val specialPrize: String,
    val grandPrize: String,
    val firstPrizes: ImmutableList<FirstPrizeNumberUiModel>,
    val secondaryPrizeRules: ImmutableList<SecondaryPrizeRuleUiModel>,
    val remitSchedules: ImmutableList<RemitScheduleUiModel>,
    val localPrizeCheck: LocalPrizeCheckUiState,
    val sourceHintText: String
)

@Immutable
sealed interface WinningNumbersContentState {
    data object Loading : WinningNumbersContentState

    @Immutable
    data class NotDrawn(val expectedDrawDateText: String) : WinningNumbersContentState

    data object NoDataYet : WinningNumbersContentState

    @Immutable
    data class SessionExpired(val message: String) : WinningNumbersContentState

    @Immutable
    data class Error(val message: String) : WinningNumbersContentState

    @Immutable
    data class Content(val detail: WinningNumbersDetailUiModel) : WinningNumbersContentState
}

@Immutable
data class WinningNumbersUiState(
    val currentPeriod: BillingPeriod = BillingPeriod.latestDrawn(),
    val periodTitle: String = currentPeriod.displayTitle,
    val periodSubtitle: String = "${currentPeriod.apiStartDate} ~ ${currentPeriod.queryEndDate}",
    val canGoNext: Boolean = currentPeriod < BillingPeriod.current(),
    val isRefreshing: Boolean = false,
    val contentState: WinningNumbersContentState = WinningNumbersContentState.Loading
)
