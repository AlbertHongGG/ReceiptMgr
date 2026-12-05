package com.receiptmgr.app.presentation.features.invoice.list

import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.service.InvoiceExportService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvoiceListViewModelTest {

    private class FakeInvoiceRepository : InvoiceRepository {
        var handler: suspend (BillingPeriod, Boolean) -> Result<PeriodInvoiceSummary> = { period, _ ->
            Result.success(PeriodInvoiceSummary.fromInvoices(period, emptyList()))
        }

        override suspend fun getInvoiceHeaders(
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<PeriodInvoiceSummary> = handler(period, forceRefresh)

        override suspend fun getInvoiceDetail(
            invNum: String,
            invDate: String,
            forceRefresh: Boolean
        ): Result<InvoiceDetail> = Result.failure(UnsupportedOperationException())

        override fun clearCache() = Unit
    }

    private class FakeExportRecordRepository : ExportRecordRepository {
        private val _exportedAt = MutableStateFlow<Map<String, Long>>(emptyMap())
        override val exportedAt: StateFlow<Map<String, Long>> = _exportedAt.asStateFlow()

        override suspend fun markExported(invNum: String, target: ExportTarget, timestamp: Long) {
            _exportedAt.value = _exportedAt.value + (invNum to timestamp)
        }

        override fun isExported(invNum: String, target: ExportTarget): Boolean =
            _exportedAt.value.containsKey(invNum)

        override suspend fun reload() = Unit
        override suspend fun clearAll() {
            _exportedAt.value = emptyMap()
        }
    }

    private class FakeInvoiceExportService(
        private val exportRecordRepository: FakeExportRecordRepository
    ) : InvoiceExportService {
        override suspend fun exportToEquityTracker(
            detail: InvoiceDetail,
            exportMode: ExportMode
        ): ExportItemOutcome = ExportItemOutcome.Imported(1)

        override suspend fun exportToEquityTracker(
            header: InvoiceHeader,
            exportMode: ExportMode
        ): ExportItemOutcome {
            exportRecordRepository.markExported(header.invNum)
            return ExportItemOutcome.Imported(1)
        }

        override suspend fun exportBatchToEquityTracker(
            details: List<InvoiceDetail>,
            exportMode: ExportMode
        ): BatchExportResult = BatchExportResult(emptyList())
    }

    private suspend fun awaitState(
        viewModel: InvoiceListViewModel,
        predicate: (InvoiceListUiState) -> Boolean
    ): InvoiceListUiState {
        repeat(50) {
            val state = viewModel.uiState.value
            if (predicate(state)) return state
            delay(10)
        }
        return viewModel.uiState.value
    }

    @Test
    fun `switching period cancels previous slow request and shows loading then content`() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val invoiceRepo = FakeInvoiceRepository()
        val exportRepo = FakeExportRecordRepository()
        val exportService = FakeInvoiceExportService(exportRepo)

        val currentPeriod = BillingPeriod.current()
        val previousPeriod = currentPeriod.previous()
        val slowFirstGate = CompletableDeferred<Unit>()

        invoiceRepo.handler = { period, forceRefresh ->
            assertTrue(forceRefresh)
            if (period == currentPeriod) {
                slowFirstGate.await()
                Result.success(
                    PeriodInvoiceSummary.fromInvoices(
                        period,
                        listOf(InvoiceHeader(invNum = "AA11111111", sellerName = "Old", amount = 10, invDate = "2026/11/01"))
                    )
                )
            } else {
                Result.success(
                    PeriodInvoiceSummary.fromInvoices(
                        period,
                        listOf(InvoiceHeader(invNum = "BB22222222", sellerName = "7-ELEVEN", amount = 99, invDate = "2026/09/15"))
                    )
                )
            }
        }

        val viewModel = InvoiceListViewModel(
            invoiceRepository = invoiceRepo,
            invoiceExportService = exportService,
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        // Initial load is waiting on slowFirstGate -> should be Loading
        assertEquals(InvoiceListContentState.Loading, viewModel.uiState.value.contentState)

        // Switch to previous period immediately
        viewModel.selectPreviousPeriod()
        val prevState = awaitState(viewModel) {
            it.currentPeriod == previousPeriod && it.contentState is InvoiceListContentState.Content
        }

        // Complete slowFirstGate; cancelled job must NOT overwrite previousPeriod state
        slowFirstGate.complete(Unit)
        delay(20)

        val finalState = viewModel.uiState.value
        assertEquals(previousPeriod, finalState.currentPeriod)
        assertTrue(finalState.canGoNext)
        val content = finalState.contentState as InvoiceListContentState.Content
        assertEquals("BB-22222222", content.summary.items.single().formattedInvNum)
        assertFalse(content.summary.items.single().isExported)

        // Exporting updates UI reactively
        viewModel.exportInvoice("BB22222222")
        val exportedState = awaitState(viewModel) { state ->
            val c = state.contentState as? InvoiceListContentState.Content
            c?.summary?.items?.singleOrNull()?.isExported == true
        }
        assertTrue((exportedState.contentState as InvoiceListContentState.Content).summary.items.single().isExported)

        testScope.cancel()
    }

    @Test
    fun `outdated period with empty archive emits Outdated state`() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val invoiceRepo = FakeInvoiceRepository()
        val exportRepo = FakeExportRecordRepository()
        val exportService = FakeInvoiceExportService(exportRepo)

        val viewModel = InvoiceListViewModel(
            invoiceRepository = invoiceRepo,
            invoiceExportService = exportService,
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        val outdatedPeriod = BillingPeriod(year = 2020, endMonth = 2)
        viewModel.loadInvoices(outdatedPeriod)

        val state = awaitState(viewModel) { it.contentState is InvoiceListContentState.Outdated }
        assertEquals(InvoiceListContentState.Outdated, state.contentState)

        testScope.cancel()
    }

    @Test
    fun `failed api request emits Error state`() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val invoiceRepo = FakeInvoiceRepository().apply {
            handler = { _, _ -> Result.failure(IllegalStateException("網路異常")) }
        }
        val exportRepo = FakeExportRecordRepository()
        val exportService = FakeInvoiceExportService(exportRepo)

        val viewModel = InvoiceListViewModel(
            invoiceRepository = invoiceRepo,
            invoiceExportService = exportService,
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        val state = awaitState(viewModel) { it.contentState is InvoiceListContentState.Error }
        assertEquals(InvoiceListContentState.Error("網路異常"), state.contentState)

        testScope.cancel()
    }
}
