package com.receiptmgr.app.presentation.features.invoice.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 發票清單視圖模型 (InvoiceListViewModel)。
 * 職責：
 * 1. 管理單一當前雙月期別狀態機，切換期別一律取消前次未完成請求並以 API 為準重抓。
 * 2. 透過背景執行緒合併發票資料與匯出狀態，輸出不可變 [InvoiceListUiState]。
 * 3. 處理發票匯出至 EquityTracker 指令。
 */
class InvoiceListViewModel(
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

    private val currentPeriod = MutableStateFlow(BillingPeriod.current())
    private val loadResult = MutableStateFlow<PeriodLoadResult>(PeriodLoadResult.Loading)
    private var loadJob: Job? = null

    val uiState: StateFlow<InvoiceListUiState> = combine(
        currentPeriod,
        loadResult,
        exportRecordRepository.exportedAt
    ) { period, result, exportedAt ->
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
        loadInvoices(period = currentPeriod.value)
    }

    /**
     * 載入指定期別發票。
     * 立即取消前次未完成請求、進入 Loading 狀態並以 API 為準 (forceRefresh = true) 刷新。
     */
    fun loadInvoices(period: BillingPeriod) {
        loadJob?.cancel()
        currentPeriod.value = period
        loadResult.value = PeriodLoadResult.Loading

        loadJob = scope.launch {
            invoiceRepository.getInvoiceHeaders(period = period, forceRefresh = true)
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

    /**
     * 將指定發票號碼對應之表頭直接匯出至 EquityTracker 自動記帳。
     */
    fun exportInvoice(invNum: String) {
        val loaded = loadResult.value as? PeriodLoadResult.Loaded ?: return
        val invoice = loaded.summary.invoices.firstOrNull { it.invNum == invNum } ?: return

        scope.launch {
            val sellerHint = invoice.sellerName.take(8)
            when (val outcome = invoiceExportService.exportToEquityTracker(invoice, ExportMode.FORCE_INSERT)) {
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
