package com.receiptmgr.app.presentation.features.invoice.list

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.export.ExportTarget
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.repository.AccountRepository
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

    private val accountA = AccountId.from("/AAA1111")
    private val accountB = AccountId.from("/BBB2222")

    private fun makeAccount(id: AccountId, alias: String) = CarrierAccount(
        id = id,
        alias = alias,
        credentials = SessionCredentials(
            account = "0912345678",
            payload = SessionPayload(carrierCode = id.value, ssMe = "ssme", liat = System.currentTimeMillis() / 1000L),
            rawPayloadJson = "{}"
        ),
        autoSyncBaselineDate = "20261101"
    )

    private class FakeAccountRepository(accounts: List<CarrierAccount>) : AccountRepository {
        private val _state = MutableStateFlow(
            AccountRegistryState(
                accounts = accounts,
                activeAccountId = accounts.firstOrNull()?.id,
                primaryAccountId = accounts.firstOrNull()?.id,
                isInitialized = true
            )
        )
        override val accountsState: StateFlow<AccountRegistryState> = _state.asStateFlow()
        override suspend fun getState(): AccountRegistryState = _state.value
        override suspend fun getAccount(accountId: AccountId): CarrierAccount? = _state.value.find(accountId)
        override suspend fun getActiveAccount(): CarrierAccount? = _state.value.activeAccount
        override suspend fun getPrimaryAccount(): CarrierAccount? = _state.value.primaryAccount
        override suspend fun login(command: LoginCommand, alias: String?): Result<CarrierAccount> =
            Result.failure(UnsupportedOperationException())
        override suspend fun switchActiveAccount(accountId: AccountId) {
            _state.value = _state.value.switchActive(accountId)
        }
        override suspend fun setPrimaryAccount(accountId: AccountId) {}
        override suspend fun updateAlias(accountId: AccountId, alias: String) {}
        override suspend fun updateAutoSyncSetting(accountId: AccountId, enabled: Boolean, baselineDate: String?) {}
        override suspend fun markSessionInvalidated(accountId: AccountId) {}
        override suspend fun removeAccount(accountId: AccountId, mode: AccountRemovalMode) {}
        override suspend fun <T> withUiaTokenRotation(
            accountId: AccountId,
            block: suspend (accessToken: String) -> Result<Pair<T, String?>>
        ): Result<T> = Result.failure(UnsupportedOperationException())
    }

    private class FakeInvoiceRepository : InvoiceRepository {
        var handler: suspend (AccountId, BillingPeriod, Boolean) -> Result<PeriodInvoiceSummary> = { _, period, _ ->
            Result.success(PeriodInvoiceSummary.fromInvoices(period, emptyList()))
        }

        override suspend fun getInvoiceHeaders(
            accountId: AccountId,
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<PeriodInvoiceSummary> = handler(accountId, period, forceRefresh)

        override suspend fun getInvoiceDetail(
            accountId: AccountId,
            invNum: String,
            invDate: String,
            forceRefresh: Boolean
        ): Result<InvoiceDetail> = Result.failure(UnsupportedOperationException())

        override fun clearCacheForAccount(accountId: AccountId) = Unit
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
            accountId: AccountId,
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
        val accountRepo = FakeAccountRepository(listOf(makeAccount(accountA, "私人")))
        val invoiceRepo = FakeInvoiceRepository()
        val exportRepo = FakeExportRecordRepository()
        val exportService = FakeInvoiceExportService(exportRepo)

        val currentPeriod = BillingPeriod.current()
        val previousPeriod = currentPeriod.previous()
        val slowFirstGate = CompletableDeferred<Unit>()

        invoiceRepo.handler = { _, period, forceRefresh ->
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
            accountRepository = accountRepo,
            invoiceRepository = invoiceRepo,
            invoiceExportService = exportService,
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        assertEquals(InvoiceListContentState.Loading, viewModel.uiState.value.contentState)

        viewModel.selectPreviousPeriod()
        awaitState(viewModel) {
            it.currentPeriod == previousPeriod && it.contentState is InvoiceListContentState.Content
        }

        slowFirstGate.complete(Unit)
        delay(20)

        val finalState = viewModel.uiState.value
        assertEquals(previousPeriod, finalState.currentPeriod)
        assertTrue(finalState.canGoNext)
        val content = finalState.contentState as InvoiceListContentState.Content
        assertEquals("BB-22222222", content.summary.items.single().formattedInvNum)
        assertFalse(content.summary.items.single().isExported)

        viewModel.exportInvoice("BB22222222")
        val exportedState = awaitState(viewModel) { state ->
            val c = state.contentState as? InvoiceListContentState.Content
            c?.summary?.items?.singleOrNull()?.isExported == true
        }
        assertTrue((exportedState.contentState as InvoiceListContentState.Content).summary.items.single().isExported)

        testScope.cancel()
    }

    @Test
    fun `switching active account automatically reloads strictly that account's invoices`() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val accountRepo = FakeAccountRepository(
            listOf(makeAccount(accountA, "私人"), makeAccount(accountB, "公務"))
        )
        val invoiceRepo = FakeInvoiceRepository().apply {
            handler = { accountId, period, _ ->
                val list = if (accountId == accountA) {
                    listOf(InvoiceHeader("AA11111111", sellerName = "私人超商", amount = 50, invDate = "2026/11/01"))
                } else {
                    listOf(InvoiceHeader("BB22222222", sellerName = "公務高鐵", amount = 1490, invDate = "2026/11/02"))
                }
                Result.success(PeriodInvoiceSummary.fromInvoices(period, list))
            }
        }
        val exportRepo = FakeExportRecordRepository()
        val viewModel = InvoiceListViewModel(
            accountRepository = accountRepo,
            invoiceRepository = invoiceRepo,
            invoiceExportService = FakeInvoiceExportService(exportRepo),
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        val stateA = awaitState(viewModel) { it.activeAccountId == accountA && it.contentState is InvoiceListContentState.Content }
        assertEquals("AA-11111111", (stateA.contentState as InvoiceListContentState.Content).summary.items.single().formattedInvNum)

        accountRepo.switchActiveAccount(accountB)
        val stateB = awaitState(viewModel) { it.activeAccountId == accountB && it.contentState is InvoiceListContentState.Content }
        assertEquals("BB-22222222", (stateB.contentState as InvoiceListContentState.Content).summary.items.single().formattedInvNum)

        testScope.cancel()
    }

    @Test
    fun `outdated period with empty archive emits Outdated state`() = runBlocking {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val accountRepo = FakeAccountRepository(listOf(makeAccount(accountA, "私人")))
        val invoiceRepo = FakeInvoiceRepository()
        val exportRepo = FakeExportRecordRepository()

        val viewModel = InvoiceListViewModel(
            accountRepository = accountRepo,
            invoiceRepository = invoiceRepo,
            invoiceExportService = FakeInvoiceExportService(exportRepo),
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
        val accountRepo = FakeAccountRepository(listOf(makeAccount(accountA, "私人")))
        val invoiceRepo = FakeInvoiceRepository().apply {
            handler = { _, _, _ -> Result.failure(IllegalStateException("網路異常")) }
        }
        val exportRepo = FakeExportRecordRepository()

        val viewModel = InvoiceListViewModel(
            accountRepository = accountRepo,
            invoiceRepository = invoiceRepo,
            invoiceExportService = FakeInvoiceExportService(exportRepo),
            exportRecordRepository = exportRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = testScope
        )

        val state = awaitState(viewModel) { it.contentState is InvoiceListContentState.Error }
        assertEquals(InvoiceListContentState.Error("網路異常"), state.contentState)

        testScope.cancel()
    }
}
