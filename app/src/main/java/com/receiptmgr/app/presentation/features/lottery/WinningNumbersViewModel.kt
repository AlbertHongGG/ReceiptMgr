package com.receiptmgr.app.presentation.features.lottery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.lottery.InvoicePrizeMatcher
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 中獎號碼視圖模型 (WinningNumbersViewModel)。
 * 職責：
 * 1. 管理單一雙月期別狀態機（預設落於最新已開獎期別，切換即取消前序任務）。
 * 2. 取得開獎號碼後，並行讀取本地已同步發票並執行一般獎對獎運算。
 * 3. 在 Dispatchers.Default 映射為不可變 [WinningNumbersUiState]。
 */
class WinningNumbersViewModel(
    private val winningNumberRepository: WinningNumberRepository,
    private val invoiceLocalDataSource: InvoiceLocalDataSource,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val externalScope: CoroutineScope? = null,
    private val currentPeriodProvider: () -> BillingPeriod = { BillingPeriod.current(BillingPeriod.TAIPEI_ZONE) },
    initialPeriod: BillingPeriod = BillingPeriod.latestDrawn()
) : ViewModel() {

    private val scope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private sealed interface LoadState {
        data object Loading : LoadState
        data class Loaded(
            val outcome: WinningNumberFetchOutcome,
            val localInvoices: List<com.receiptmgr.app.domain.model.invoice.InvoiceHeader>
        ) : LoadState
        data class Failed(val message: String) : LoadState
    }

    private val currentPeriod = MutableStateFlow(initialPeriod)
    private val isRefreshing = MutableStateFlow(false)
    private val loadState = MutableStateFlow<LoadState>(LoadState.Loading)
    private var loadJob: Job? = null

    val uiState: StateFlow<WinningNumbersUiState> = combine(
        currentPeriod,
        isRefreshing,
        loadState
    ) { period, refreshing, state ->
        val contentState = when (state) {
            is LoadState.Loading -> WinningNumbersContentState.Loading
            is LoadState.Failed -> WinningNumbersContentState.Error(state.message)
            is LoadState.Loaded -> when (val outcome = state.outcome) {
                is WinningNumberFetchOutcome.NotDrawn -> {
                    WinningNumbersContentState.NotDrawn(
                        expectedDrawDateText = WinningNumbersUiMapper.formatExpectedDrawDate(outcome.period)
                    )
                }
                is WinningNumberFetchOutcome.NoDataYet -> WinningNumbersContentState.NoDataYet
                is WinningNumberFetchOutcome.SessionExpired -> WinningNumbersContentState.SessionExpired(outcome.message)
                is WinningNumberFetchOutcome.Available -> {
                    val matchResults = InvoicePrizeMatcher.matchAll(
                        invoices = state.localInvoices,
                        sheet = outcome.sheet
                    )
                    WinningNumbersContentState.Content(
                        detail = WinningNumbersUiMapper.map(
                            sheet = outcome.sheet,
                            fromCache = outcome.fromCache,
                            checkedInvoiceCount = state.localInvoices.size,
                            matchResults = matchResults
                        )
                    )
                }
            }
        }

        WinningNumbersUiState(
            currentPeriod = period,
            periodTitle = period.displayTitle,
            periodSubtitle = "${period.apiStartDate} ~ ${period.queryEndDate}",
            canGoNext = period < currentPeriodProvider(),
            isRefreshing = refreshing,
            contentState = contentState
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = WinningNumbersUiState(
                currentPeriod = initialPeriod,
                canGoNext = initialPeriod < currentPeriodProvider(),
                contentState = WinningNumbersContentState.Loading
            )
        )

    init {
        loadPeriod(initialPeriod, forceRefresh = false)
    }

    fun selectPreviousPeriod() {
        loadPeriod(currentPeriod.value.previous(), forceRefresh = false)
    }

    fun selectNextPeriod() {
        val next = currentPeriod.value.next()
        if (next <= currentPeriodProvider()) {
            loadPeriod(next, forceRefresh = false)
        }
    }

    fun refreshCurrentPeriod() {
        loadPeriod(currentPeriod.value, forceRefresh = true)
    }

    fun loadPeriod(period: BillingPeriod, forceRefresh: Boolean = false) {
        loadJob?.cancel()
        currentPeriod.value = period
        if (forceRefresh && loadState.value is LoadState.Loaded) {
            isRefreshing.value = true
        } else {
            isRefreshing.value = false
            loadState.value = LoadState.Loading
        }

        loadJob = scope.launch {
            val result = winningNumberRepository.getWinningNumbers(period, forceRefresh = forceRefresh)
            result.fold(
                onSuccess = { outcome ->
                    val localInvoices = if (outcome is WinningNumberFetchOutcome.Available) {
                        runCatching { invoiceLocalDataSource.getInvoicesByPeriod(period) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                    isRefreshing.value = false
                    loadState.value = LoadState.Loaded(
                        outcome = outcome,
                        localInvoices = localInvoices
                    )
                },
                onFailure = { error ->
                    isRefreshing.value = false
                    loadState.value = LoadState.Failed(error.message ?: "查詢中獎號碼失敗")
                }
            )
        }
    }
}
