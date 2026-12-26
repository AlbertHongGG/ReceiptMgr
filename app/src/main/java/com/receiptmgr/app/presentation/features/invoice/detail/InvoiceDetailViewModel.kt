package com.receiptmgr.app.presentation.features.invoice.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.service.InvoiceExportService
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InvoiceDetailUiState(
    val detail: InvoiceDetail? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isExported: Boolean = false
)

class InvoiceDetailViewModel(
    private val accountId: AccountId,
    private val invNum: String,
    private val invDate: String,
    private val invoiceRepository: InvoiceRepository,
    private val invoiceExportService: InvoiceExportService,
    private val exportRecordRepository: ExportRecordRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(InvoiceDetailUiState(isLoading = true))
    val uiState: StateFlow<InvoiceDetailUiState> = _uiState.asStateFlow()

    init {
        loadDetail(forceRefresh = false)
        viewModelScope.launch {
            exportRecordRepository.exportedAt.collect { map ->
                _uiState.update { it.copy(isExported = map.containsKey(invNum)) }
            }
        }
    }

    fun loadDetail(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            invoiceRepository.getInvoiceDetail(
                accountId = accountId,
                invNum = invNum,
                invDate = invDate,
                forceRefresh = forceRefresh
            )
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            detail = detail,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = error.message ?: "載入品項明細失敗"
                        )
                    }
                }
        }
    }

    fun exportToEquityTracker() {
        val detail = _uiState.value.detail ?: return
        viewModelScope.launch {
            when (val outcome = invoiceExportService.exportToEquityTracker(detail, ExportMode.FORCE_INSERT)) {
                is ExportItemOutcome.Imported -> {
                    NotificationController.showSuccess("已匯入至 EquityTracker")
                }
                is ExportItemOutcome.AlreadyExists -> {
                    NotificationController.showInfo("此發票已存在於 EquityTracker")
                }
                is ExportItemOutcome.Failed -> {
                    NotificationController.showError(outcome.reason)
                }
            }
        }
    }
}
