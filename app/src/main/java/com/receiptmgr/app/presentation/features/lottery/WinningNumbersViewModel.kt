package com.receiptmgr.app.presentation.features.lottery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.repository.AuthRepository
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 中獎號碼視圖模型 (WinningNumbersViewModel)。
 * 職責：
 * 1. 管理單一雙月期別狀態機（預設落於最新已開獎期別，切換即取消前序任務）。
 * 2. 響應式訂閱 AuthRepository.sessionState：當憑證重新登入恢復有效時自動重載當前期別。
 * 3. 在 Dispatchers.Default 映射為不可變 [WinningNumbersUiState]。
 */
class WinningNumbersViewModel(
    private val winningNumberRepository: WinningNumberRepository,
    private val authRepository: AuthRepository,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val externalScope: CoroutineScope? = null,
    private val currentPeriodProvider: () -> BillingPeriod = { BillingPeriod.current(BillingPeriod.TAIPEI_ZONE) },
    initialPeriod: BillingPeriod = BillingPeriod.latestDrawn()
) : ViewModel() {

    private val scope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private sealed interface LoadState {
        data object Loading : LoadState
        data class Loaded(val outcome: WinningNumberFetchOutcome) : LoadState
        data class Failed(val message: String) : LoadState
    }

    private val currentPeriod = MutableStateFlow(initialPeriod)
    private val loadState = MutableStateFlow<LoadState>(LoadState.Loading)
    private var loadJob: Job? = null

    val uiState: StateFlow<WinningNumbersUiState> = combine(
        currentPeriod,
        loadState
    ) { period, state ->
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
                    WinningNumbersContentState.Content(
                        detail = WinningNumbersUiMapper.map(sheet = outcome.sheet)
                    )
                }
            }
        }

        WinningNumbersUiState(
            currentPeriod = period,
            periodTitle = period.displayTitle,
            periodSubtitle = "${period.apiStartDate} ~ ${period.queryEndDate}",
            canGoNext = period < currentPeriodProvider(),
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
        loadPeriod(initialPeriod)
        observeAuthRecovery()
    }

    private fun observeAuthRecovery() {
        var lastWasAuthenticated = authRepository.sessionState.value is SessionState.Authenticated
        scope.launch {
            authRepository.sessionState
                .drop(1)
                .collect { session ->
                    val isAuthenticated = session is SessionState.Authenticated
                    val currentOutcome = (loadState.value as? LoadState.Loaded)?.outcome
                    if (isAuthenticated && (!lastWasAuthenticated || currentOutcome is WinningNumberFetchOutcome.SessionExpired)) {
                        loadPeriod(currentPeriod.value)
                    }
                    lastWasAuthenticated = isAuthenticated
                }
        }
    }

    fun selectPreviousPeriod() {
        loadPeriod(currentPeriod.value.previous())
    }

    fun selectNextPeriod() {
        val next = currentPeriod.value.next()
        if (next <= currentPeriodProvider()) {
            loadPeriod(next)
        }
    }

    fun loadPeriod(period: BillingPeriod) {
        loadJob?.cancel()
        currentPeriod.value = period
        loadState.value = LoadState.Loading

        loadJob = scope.launch {
            winningNumberRepository.getWinningNumbers(period, forceRefresh = false)
                .onSuccess { outcome ->
                    loadState.value = LoadState.Loaded(outcome)
                }
                .onFailure { error ->
                    loadState.value = LoadState.Failed(error.message ?: "查詢中獎號碼失敗")
                }
        }
    }
}
