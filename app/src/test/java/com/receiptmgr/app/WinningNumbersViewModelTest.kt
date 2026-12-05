package com.receiptmgr.app.presentation.features.lottery

import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.repository.WinningNumberRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WinningNumbersViewModelTest {

    private class FakeWinningNumberRepository : WinningNumberRepository {
        var handler: suspend (BillingPeriod, Boolean) -> Result<WinningNumberFetchOutcome> = { period, _ ->
            Result.success(WinningNumberFetchOutcome.NotDrawn(period))
        }

        override suspend fun getWinningNumbers(
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<WinningNumberFetchOutcome> = handler(period, forceRefresh)
    }

    private class FakeInvoiceLocalDataSource(
        private val invoicesByPeriod: Map<BillingPeriod, List<InvoiceHeader>> = emptyMap()
    ) : InvoiceLocalDataSource {
        override suspend fun getInvoicesByPeriod(period: BillingPeriod): List<InvoiceHeader> =
            invoicesByPeriod[period].orEmpty()

        override suspend fun upsertInvoices(period: BillingPeriod, invoices: List<InvoiceHeader>) = Unit
        override suspend fun getPendingDetailInvoices(period: BillingPeriod): List<Pair<String, String>> = emptyList()
        override suspend fun getInvoiceDetail(invNum: String): InvoiceDetail? = null
        override suspend fun hasInvoiceDetail(invNum: String): Boolean = false
        override suspend fun saveInvoiceDetail(detail: InvoiceDetail) = Unit
        override suspend fun getPeriodSummary(period: BillingPeriod): PeriodInvoiceSummary? = null
        override suspend fun hasLocalArchive(period: BillingPeriod): Boolean = false
        override suspend fun getAllInvoicesForBackup(): List<BackupInvoiceEntry> = emptyList()
        override suspend fun importBackupEntries(entries: List<BackupInvoiceEntry>): BackupImportSummary =
            BackupImportSummary(0, 0, 0, 0, 0)
        override suspend fun getLocalBackupStats(): LocalBackupStats = LocalBackupStats(0, 0)
        override suspend fun clearAll() = Unit
    }

    @Test
    fun `loads winning numbers and automatically matches local invoices`() = runBlocking {
        val period = BillingPeriod(2026, 6)
        val sheet = WinningNumberSheet(
            periodCode = "202606",
            startTimestampSeconds = 1785945600L,
            endTimestampSeconds = 1793894399L,
            specialPrize = "38548029",
            grandPrize = "10138845",
            firstPrizes = listOf("24121106", "28589937", "83663333")
        )
        val repo = FakeWinningNumberRepository().apply {
            handler = { _, _ ->
                Result.success(WinningNumberFetchOutcome.Available(sheet = sheet, fromCache = true))
            }
        }
        val localInvoices = FakeInvoiceLocalDataSource(
            mapOf(
                period to listOf(
                    InvoiceHeader(invNum = "AA99999106", sellerName = "便利商店", amount = 65, invDate = "2026/05/20"),
                    InvoiceHeader(invNum = "BB11111111", sellerName = "餐廳", amount = 250, invDate = "2026/05/21")
                )
            )
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = WinningNumbersViewModel(
            winningNumberRepository = repo,
            invoiceLocalDataSource = localInvoices,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            currentPeriodProvider = { BillingPeriod(2026, 8) },
            initialPeriod = period
        )

        delay(50)
        val state = vm.uiState.value
        assertTrue(state.contentState is WinningNumbersContentState.Content)
        val detail = (state.contentState as WinningNumbersContentState.Content).detail
        assertTrue(detail.localPrizeCheck is LocalPrizeCheckUiState.Matched)
        val matched = detail.localPrizeCheck as LocalPrizeCheckUiState.Matched
        assertEquals(2, matched.checkedCount)
        assertEquals(1, matched.matchedCount)
        assertEquals("NT$ 200", matched.totalBonusText)

        scope.cancel()
    }

    @Test
    fun `switching period cancels previous in-flight request`() = runBlocking {
        val firstGate = CompletableDeferred<Unit>()
        val repo = FakeWinningNumberRepository().apply {
            handler = { period, _ ->
                if (period == BillingPeriod(2026, 6)) {
                    firstGate.await()
                }
                Result.success(WinningNumberFetchOutcome.NotDrawn(period))
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = WinningNumbersViewModel(
            winningNumberRepository = repo,
            invoiceLocalDataSource = FakeInvoiceLocalDataSource(),
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            currentPeriodProvider = { BillingPeriod(2026, 8) },
            initialPeriod = BillingPeriod(2026, 6)
        )

        // 立即切換至下一期 (202608)，前一次 (202606) 應被取消
        vm.selectNextPeriod()
        delay(50)

        val state = vm.uiState.value
        assertEquals(BillingPeriod(2026, 8), state.currentPeriod)
        assertTrue(state.contentState is WinningNumbersContentState.NotDrawn)

        firstGate.complete(Unit)
        scope.cancel()
    }
}
