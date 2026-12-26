package com.receiptmgr.app.presentation.features.lottery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 中獎號碼視圖模型 (WinningNumbersViewModel)。
 * 直接以當前活躍帳號查詢共用開獎資料庫；當切換帳號或當前帳號重登恢復有效時自動重載當前期別。
 */
class WinningNumbersViewModel(
    private val winningNumberRepository: WinningNumberRepository,
    private val accountRepository: AccountRepository,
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

    private data class ActiveAuthSnapshot(
        val initialized: Boolean,
        val accountId: AccountId?,
        val isValid: Boolean
    )

    private val currentPeriod = MutableStateFlow(initialPeriod)
    private val loadState = MutableStateFlow<LoadState>(LoadState.Loading)
    private var currentActiveAccountId: AccountId? = null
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
        observeActiveAccount()
    }

    private fun observeActiveAccount() {
        var hasLoadedOnce = false
        var previousSnapshot: ActiveAuthSnapshot? = null

        scope.launch {
            accountRepository.accountsState
                .map { state ->
                    val active = state.activeAccount
                    ActiveAuthSnapshot(
                        initialized = state.isInitialized,
                        accountId = active?.id,
                        isValid = active?.isSessionValid == true
                    )
                }
                .distinctUntilChanged()
                .collect { snapshot ->
                    if (!snapshot.initialized) return@collect
                    currentActiveAccountId = snapshot.accountId

                    val switchedAccount = previousSnapshot?.accountId != snapshot.accountId
                    val recoveredValid = snapshot.isValid && previousSnapshot?.isValid == false
                    val currentOutcome = (loadState.value as? LoadState.Loaded)?.outcome

                    if (!hasLoadedOnce || switchedAccount || recoveredValid || (snapshot.isValid && currentOutcome is WinningNumberFetchOutcome.SessionExpired)) {
                        hasLoadedOnce = true
                        loadPeriod(currentPeriod.value)
                    }
                    previousSnapshot = snapshot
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

        val accountId = currentActiveAccountId
        if (accountId == null) {
            loadState.value = LoadState.Loaded(
                WinningNumberFetchOutcome.SessionExpired("尚未登入任何載具帳號，請先登入")
            )
            return
        }

        loadState.value = LoadState.Loading

        loadJob = scope.launch {
            winningNumberRepository.getWinningNumbers(accountId = accountId, period = period, forceRefresh = false)
                .onSuccess { outcome ->
                    loadState.value = LoadState.Loaded(outcome)
                }
                .onFailure { error ->
                    loadState.value = LoadState.Failed(error.message ?: "查詢中獎號碼失敗")
                }
        }
    }
}
