package com.receiptmgr.app.presentation.features.invoice.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.service.InvoiceExportService
import com.receiptmgr.app.presentation.notification.NotificationController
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
 * 發票清單視圖模型 (InvoiceListViewModel)。
 * 職責：
 * 1. 響應式追蹤 [AccountRepository.accountsState] 的 activeAccountId，切換帳號立即取消前次請求並隔離載入該帳號發票。
 * 2. 管理單一當前雙月期別狀態機，以 API 為準重抓並合併匯出紀錄狀態。
 * 3. 處理單筆發票匯出至 EquityTracker。
 */
class InvoiceListViewModel(
    private val accountRepository: AccountRepository,
    private val invoiceRepository: InvoiceRepository,
    private val invoiceExportService: InvoiceExportService,
    private val exportRecordRepository: ExportRecordRepository,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val externalScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = externalScope ?: viewModelScope

    private sealed interface PeriodLoadResult {
        data object Loading : PeriodLoadResult
        data class Loaded(val summary: PeriodInvoiceSummary) : PeriodLoadResult
        data object Outdated : PeriodLoadResult
        data class Failed(val message: String) : PeriodLoadResult
    }

    private val activeAccountIdFlow = MutableStateFlow<AccountId?>(null)
    private val currentPeriod = MutableStateFlow(BillingPeriod.current())
    private val loadResult = MutableStateFlow<PeriodLoadResult>(PeriodLoadResult.Loading)
    private var loadJob: Job? = null

    val uiState: StateFlow<InvoiceListUiState> = combine(
        activeAccountIdFlow,
        currentPeriod,
        loadResult,
        exportRecordRepository.exportedAt
    ) { accountId, period, result, exportedAt ->
        val contentState = when (result) {
            is PeriodLoadResult.Loading -> InvoiceListContentState.Loading
            is PeriodLoadResult.Outdated -> InvoiceListContentState.Outdated
            is PeriodLoadResult.Failed -> InvoiceListContentState.Error(result.message)
            is PeriodLoadResult.Loaded -> {
                if (result.summary.invoices.isEmpty()) {
                    InvoiceListContentState.Empty
                } else {
                    InvoiceListContentState.Content(
                        summary = InvoiceListUiMapper.map(result.summary, exportedAt)
                    )
                }
            }
        }

        InvoiceListUiState(
            activeAccountId = accountId,
            currentPeriod = period,
            periodTitle = period.displayTitle,
            periodDateRange = "${period.apiStartDate} ~ ${period.queryEndDate}",
            canGoNext = period < BillingPeriod.current(),
            contentState = contentState
        )
    }
        .flowOn(defaultDispatcher)
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = InvoiceListUiState(
                currentPeriod = currentPeriod.value,
                contentState = InvoiceListContentState.Loading
            )
        )

    init {
        scope.launch {
            accountRepository.accountsState
                .map { it.isInitialized to it.activeAccountId }
                .distinctUntilChanged()
                .collect { (initialized, accountId) ->
                    if (!initialized) return@collect
                    activeAccountIdFlow.value = accountId
                    loadInvoices(period = currentPeriod.value, targetAccountId = accountId)
                }
        }
    }

    fun loadInvoices(
        period: BillingPeriod,
        targetAccountId: AccountId? = activeAccountIdFlow.value
    ) {
        loadJob?.cancel()
        currentPeriod.value = period

        if (targetAccountId == null) {
            loadResult.value = PeriodLoadResult.Failed("尚未登入任何載具帳號")
            return
        }

        loadResult.value = PeriodLoadResult.Loading

        loadJob = scope.launch {
            invoiceRepository.getInvoiceHeaders(
                accountId = targetAccountId,
                period = period,
                forceRefresh = true
            )
                .onSuccess { summary ->
                    val isOutdatedWithoutArchive = !period.isWithinMofQueryWindow() && summary.invoices.isEmpty()
                    loadResult.value = if (isOutdatedWithoutArchive) {
                        PeriodLoadResult.Outdated
                    } else {
                        PeriodLoadResult.Loaded(summary)
                    }
                }
                .onFailure { error ->
                    loadResult.value = PeriodLoadResult.Failed(error.message ?: "載入發票失敗")
                }
        }
    }

    fun selectPreviousPeriod() {
        loadInvoices(period = currentPeriod.value.previous())
    }

    fun selectNextPeriod() {
        val current = currentPeriod.value
        if (current < BillingPeriod.current()) {
            loadInvoices(period = current.next())
        }
    }

    fun exportInvoice(invNum: String) {
        val accountId = activeAccountIdFlow.value ?: return
        val loaded = loadResult.value as? PeriodLoadResult.Loaded ?: return
        val invoice = loaded.summary.invoices.firstOrNull { it.invNum == invNum } ?: return

        scope.launch {
            val sellerHint = invoice.sellerName.take(8)
            when (val outcome = invoiceExportService.exportToEquityTracker(accountId, invoice, ExportMode.FORCE_INSERT)) {
                is ExportItemOutcome.Imported -> {
                    NotificationController.showSuccess("已匯入「$sellerHint」至 EquityTracker")
                }
                is ExportItemOutcome.AlreadyExists -> {
                    NotificationController.showInfo("「$sellerHint」已存在於 EquityTracker")
                }
                is ExportItemOutcome.Failed -> {
                    NotificationController.showError(outcome.reason)
                }
            }
        }
    }
}
