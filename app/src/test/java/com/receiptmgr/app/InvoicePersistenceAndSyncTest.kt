package com.receiptmgr.app

import com.receiptmgr.app.data.network.UpiInvoiceApiClient
import com.receiptmgr.app.data.network.dto.UpiInvoiceDetailReqDto
import com.receiptmgr.app.data.network.dto.UpiInvoiceHeaderReqDto
import com.receiptmgr.app.data.repository.InvoiceRepositoryImpl
import com.receiptmgr.app.data.storage.ApiLogManager
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.data.sync.DetailSyncBatchReport
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngine
import com.receiptmgr.app.data.sync.InvoiceDetailSyncEngineImpl
import com.receiptmgr.app.data.sync.SyncEngineStatus
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.model.invoice.InvoiceHeader
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import com.receiptmgr.app.domain.model.invoice.PeriodInvoiceSummary
import com.receiptmgr.app.domain.repository.AccountRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class InvoicePersistenceAndSyncTest {

    private val accountA = AccountId.from("/AAA1111")
    private val accountB = AccountId.from("/BBB2222")
    private val testPeriod = BillingPeriod(year = 2026, endMonth = 10)
    private val overduePeriod = BillingPeriod(year = 2025, endMonth = 8)

    private val sampleHeadersA = listOf(
        InvoiceHeader(
            invNum = "EZ04086108",
            invPeriod = "11510",
            sellerName = "統一超商股份有限公司",
            sellerBan = "22555003",
            sellerAddress = "台北市中正區",
            amount = 39,
            invDate = "2026-10-21",
            invoiceTime = "13:10:00",
            cardNo = "/AAA1111"
        ),
        InvoiceHeader(
            invNum = "FM06397911",
            invPeriod = "11510",
            sellerName = "舞動陽光股份有限公司",
            sellerBan = "53018899",
            sellerAddress = "台北市大同區",
            amount = 50,
            invDate = "2026-10-20",
            invoiceTime = "15:20:00",
            cardNo = "/AAA1111"
        )
    )

    private val sampleHeadersB = listOf(
        InvoiceHeader(
            invNum = "WK99001122",
            invPeriod = "11510",
            sellerName = "台灣高鐵",
            sellerBan = "16446274",
            sellerAddress = "台北市南港區",
            amount = 1490,
            invDate = "2026-10-22",
            invoiceTime = "08:30:00",
            cardNo = "/BBB2222"
        )
    )

    private val sampleDetail = InvoiceDetail(
        invNum = "EZ04086108",
        invPeriod = "11510",
        sellerName = "統一超商股份有限公司",
        sellerBan = "22555003",
        sellerAddress = "台北市中正區",
        amount = 39,
        invDate = "2026-10-21",
        invoiceTime = "13:10:00",
        cardNo = "/AAA1111",
        items = listOf(
            InvoiceLineItem(1, "純喫茶紅茶", "1", "25", 25),
            InvoiceLineItem(2, "茶葉蛋", "1", "14", 14)
        )
    )

    private fun createAccount(id: AccountId, alias: String): CarrierAccount {
        return CarrierAccount(
            id = id,
            alias = alias,
            credentials = SessionCredentials(
                account = "0912345678",
                payload = SessionPayload(
                    carrierCode = id.value,
                    ssMe = "valid_ss_me_${id.value}",
                    liat = System.currentTimeMillis() / 1000L
                ),
                rawPayloadJson = "{}"
            ),
            autoSyncBaselineDate = "20261001"
        )
    }

    private class FakeAccountRepository(vararg accounts: CarrierAccount) : AccountRepository {
        private val list = accounts.toList()
        override val accountsState: StateFlow<AccountRegistryState> = MutableStateFlow(
            if (list.isEmpty()) AccountRegistryState(isInitialized = true)
            else AccountRegistryState(list, list.first().id, list.first().id, isInitialized = true)
        )
        override suspend fun getState(): AccountRegistryState = accountsState.value
        override suspend fun getAccount(accountId: AccountId): CarrierAccount? = list.firstOrNull { it.id == accountId }
        override suspend fun getActiveAccount(): CarrierAccount? = list.firstOrNull()
        override suspend fun getPrimaryAccount(): CarrierAccount? = list.firstOrNull()
        override suspend fun login(command: LoginCommand, alias: String?): Result<CarrierAccount> =
            Result.failure(UnsupportedOperationException())
        override suspend fun switchActiveAccount(accountId: AccountId) {}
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

    private class FakeInvoiceLocalDataSource : InvoiceLocalDataSource {
        val invoicesMap = mutableMapOf<String, Pair<AccountId, InvoiceHeader>>()
        val hasDetailMap = mutableMapOf<String, Boolean>()
        val detailsMap = mutableMapOf<String, InvoiceDetail>()

        override suspend fun getInvoicesByPeriod(accountId: AccountId, period: BillingPeriod): List<InvoiceHeader> {
            return invoicesMap.values
                .filter { (acc, inv) -> acc == accountId && inv.invPeriod == period.rocPeriodCode }
                .map { it.second }
        }

        override suspend fun upsertInvoices(accountId: AccountId, period: BillingPeriod, invoices: List<InvoiceHeader>) {
            for (inv in invoices) {
                invoicesMap[inv.invNum] = accountId to inv
                if (!hasDetailMap.containsKey(inv.invNum)) {
                    hasDetailMap[inv.invNum] = false
                }
            }
        }

        override suspend fun getPendingDetailInvoices(accountId: AccountId, period: BillingPeriod): List<Pair<String, String>> {
            return invoicesMap.values
                .filter { (acc, inv) -> acc == accountId && inv.invPeriod == period.rocPeriodCode && hasDetailMap[inv.invNum] == false }
                .map { Pair(it.second.invNum, it.second.invDate) }
        }

        override suspend fun getInvoiceDetail(invNum: String): InvoiceDetail? {
            return if (hasDetailMap[invNum] == true) detailsMap[invNum] else null
        }

        override suspend fun hasInvoiceDetail(invNum: String): Boolean = hasDetailMap[invNum] == true

        override suspend fun saveInvoiceDetail(accountId: AccountId, detail: InvoiceDetail) {
            detailsMap[detail.invNum] = detail
            hasDetailMap[detail.invNum] = true
        }

        override suspend fun getPeriodSummary(accountId: AccountId, period: BillingPeriod): PeriodInvoiceSummary? {
            val list = getInvoicesByPeriod(accountId, period)
            return if (list.isEmpty()) null else PeriodInvoiceSummary.fromInvoices(period, list)
        }

        override suspend fun hasLocalArchive(accountId: AccountId, period: BillingPeriod): Boolean {
            return invoicesMap.values.any { (acc, inv) -> acc == accountId && inv.invPeriod == period.rocPeriodCode }
        }

        override suspend fun deleteInvoicesByAccount(accountId: AccountId) {
            val toDelete = invoicesMap.filterValues { it.first == accountId }.keys.toList()
            toDelete.forEach {
                invoicesMap.remove(it)
                hasDetailMap.remove(it)
                detailsMap.remove(it)
            }
        }

        override suspend fun getAllInvoicesForBackup() = emptyList<com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry>()
        override suspend fun importBackupEntries(entries: List<com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry>) =
            com.receiptmgr.app.domain.model.backup.BackupImportSummary(0, 0, 0, 0, 0)
        override suspend fun getLocalBackupStats() = com.receiptmgr.app.domain.model.backup.LocalBackupStats()
        override suspend fun clearAll() {
            invoicesMap.clear()
            hasDetailMap.clear()
            detailsMap.clear()
        }
    }

    private class FakeInvoiceDetailSyncEngine(
        val localDataSource: FakeInvoiceLocalDataSource
    ) : InvoiceDetailSyncEngine {
        val scheduledPairs = mutableListOf<Pair<AccountId, BillingPeriod>>()
        val fetchImmediatelyCalls = mutableListOf<Pair<AccountId, String>>()

        override fun scheduleBackgroundSync(accountId: AccountId, period: BillingPeriod) {
            scheduledPairs.add(accountId to period)
        }

        override suspend fun fetchDetailImmediately(accountId: AccountId, invNum: String, invDate: String): Result<InvoiceDetail> {
            fetchImmediatelyCalls.add(accountId to invNum)
            val existing = localDataSource.getInvoiceDetail(invNum)
            return if (existing != null) {
                Result.success(existing)
            } else {
                val detail = InvoiceDetail(
                    invNum = invNum,
                    invPeriod = "11510",
                    sellerName = "測試商店",
                    sellerBan = "12345678",
                    sellerAddress = "台北市",
                    amount = 100,
                    invDate = invDate,
                    items = listOf(InvoiceLineItem(1, "測試品項", "1", "100", 100))
                )
                localDataSource.saveInvoiceDetail(accountId, detail)
                Result.success(detail)
            }
        }

        override suspend fun syncDetailsFor(accountId: AccountId, invoices: List<InvoiceHeader>): DetailSyncBatchReport {
            val details = invoices.mapNotNull { fetchDetailImmediately(accountId, it.invNum, it.invDate).getOrNull() }
            return DetailSyncBatchReport(syncedDetails = details, failedInvNums = emptyList())
        }

        override val syncStatus: StateFlow<SyncEngineStatus> = MutableStateFlow(SyncEngineStatus.Idle)
        override fun cancelForAccount(accountId: AccountId) {
            scheduledPairs.removeAll { it.first == accountId }
        }
        override fun cancelAll() {
            scheduledPairs.clear()
        }
    }

    private class MockUpiInvoiceApiClient(
        val headersHandler: (suspend (UpiInvoiceHeaderReqDto, SessionCredentials) -> Result<List<InvoiceHeader>>)? = null,
        val detailsHandler: (suspend (UpiInvoiceDetailReqDto, SessionCredentials) -> Result<InvoiceDetail>)? = null
    ) : UpiInvoiceApiClient(
        apiLogManager = ApiLogManager(android.content.ContextWrapper(null))
    ) {
        override suspend fun queryHeaders(
            reqData: UpiInvoiceHeaderReqDto,
            session: SessionCredentials
        ): Result<List<InvoiceHeader>> {
            return headersHandler?.invoke(reqData, session) ?: Result.success(emptyList())
        }

        override suspend fun queryDetails(
            reqData: UpiInvoiceDetailReqDto,
            session: SessionCredentials
        ): Result<InvoiceDetail> {
            return detailsHandler?.invoke(reqData, session) ?: Result.failure(IllegalStateException("No handler"))
        }
    }

    @Test
    fun `getInvoiceHeaders strictly isolates cache and local storage between accounts`() = runBlocking {
        val fakeLocal = FakeInvoiceLocalDataSource()
        val fakeSync = FakeInvoiceDetailSyncEngine(fakeLocal)
        val accountRepo = FakeAccountRepository(
            createAccount(accountA, "私人"),
            createAccount(accountB, "公務")
        )
        val apiClient = MockUpiInvoiceApiClient(
            headersHandler = { _, session ->
                if (session.barcode == accountA.value) Result.success(sampleHeadersA)
                else Result.success(sampleHeadersB)
            }
        )
        val repository = InvoiceRepositoryImpl(apiClient, accountRepo, fakeLocal, fakeSync)

        val summaryA = repository.getInvoiceHeaders(accountA, testPeriod, forceRefresh = true).getOrThrow()
        val summaryB = repository.getInvoiceHeaders(accountB, testPeriod, forceRefresh = true).getOrThrow()

        assertEquals(2, summaryA.invoiceCount)
        assertEquals(89L, summaryA.totalAmount)
        assertEquals(1, summaryB.invoiceCount)
        assertEquals(1490L, summaryB.totalAmount)

        // 快取命中不得互串
        val cachedA = repository.getInvoiceHeaders(accountA, testPeriod, forceRefresh = false).getOrThrow()
        val cachedB = repository.getInvoiceHeaders(accountB, testPeriod, forceRefresh = false).getOrThrow()
        assertEquals(89L, cachedA.totalAmount)
        assertEquals(1490L, cachedB.totalAmount)

        // 刪除帳號 A 資料絕不影響帳號 B
        fakeLocal.deleteInvoicesByAccount(accountA)
        assertTrue(fakeLocal.getInvoicesByPeriod(accountA, testPeriod).isEmpty())
        assertEquals(1, fakeLocal.getInvoicesByPeriod(accountB, testPeriod).size)
    }

    @Test
    fun `getInvoiceHeaders falls back seamlessly to local SQLite when network fails`() = runBlocking {
        val fakeLocal = FakeInvoiceLocalDataSource()
        val fakeSync = FakeInvoiceDetailSyncEngine(fakeLocal)
        fakeLocal.upsertInvoices(accountA, testPeriod, sampleHeadersA)

        val failingApiClient = MockUpiInvoiceApiClient(
            headersHandler = { _, _ -> Result.failure(IOException("連線逾時")) }
        )

        val repository = InvoiceRepositoryImpl(
            upiApiClient = failingApiClient,
            accountRepository = FakeAccountRepository(createAccount(accountA, "私人")),
            localDataSource = fakeLocal,
            syncEngine = fakeSync
        )

        val result = repository.getInvoiceHeaders(accountA, testPeriod, forceRefresh = true)
        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrThrow().invoiceCount)
    }

    @Test
    fun `getInvoiceHeaders reads directly from local archive for overdue periods without calling network`() = runBlocking {
        val fakeLocal = FakeInvoiceLocalDataSource()
        val fakeSync = FakeInvoiceDetailSyncEngine(fakeLocal)
        fakeLocal.upsertInvoices(
            accountA,
            overduePeriod,
            listOf(InvoiceHeader("AA11223344", overduePeriod.rocPeriodCode, "老牌咖啡館", amount = 150, invDate = "2025-07-15"))
        )

        var networkCalled = false
        val mockApiClient = MockUpiInvoiceApiClient(
            headersHandler = { _, _ ->
                networkCalled = true
                Result.failure(AssertionError("超期期別絕不得調用雲端 API"))
            }
        )

        val repository = InvoiceRepositoryImpl(
            upiApiClient = mockApiClient,
            accountRepository = FakeAccountRepository(createAccount(accountA, "私人")),
            localDataSource = fakeLocal,
            syncEngine = fakeSync
        )

        val result = repository.getInvoiceHeaders(accountA, overduePeriod, forceRefresh = true)
        assertTrue(result.isSuccess)
        assertFalse(networkCalled)
        assertEquals(150L, result.getOrThrow().totalAmount)
    }

    @Test
    fun `getInvoiceDetail uses cache first and falls through to P0 immediate fetch`() = runBlocking {
        val fakeLocal = FakeInvoiceLocalDataSource()
        val fakeSync = FakeInvoiceDetailSyncEngine(fakeLocal)
        fakeLocal.saveInvoiceDetail(accountA, sampleDetail)

        val repository = InvoiceRepositoryImpl(
            upiApiClient = MockUpiInvoiceApiClient(),
            accountRepository = FakeAccountRepository(createAccount(accountA, "私人")),
            localDataSource = fakeLocal,
            syncEngine = fakeSync
        )

        val hit = repository.getInvoiceDetail(accountA, "EZ04086108", "2026-10-21", forceRefresh = false).getOrThrow()
        assertEquals(2, hit.items.size)
        assertEquals(0, fakeSync.fetchImmediatelyCalls.size)

        val miss = repository.getInvoiceDetail(accountA, "FM06397911", "2026-10-20", forceRefresh = false).getOrThrow()
        assertEquals("FM06397911", miss.invNum)
        assertEquals(listOf(accountA to "FM06397911"), fakeSync.fetchImmediatelyCalls)
    }

    @Test
    fun `InvoiceDetailSyncEngine fetchDetailImmediately saves directly under target account`() = runBlocking {
        val fakeLocal = FakeInvoiceLocalDataSource()
        val mockApiClient = MockUpiInvoiceApiClient(
            detailsHandler = { req, session ->
                assertEquals(accountB.value, session.barcode)
                Result.success(sampleDetail.copy(invNum = req.invNum))
            }
        )

        val syncEngine = InvoiceDetailSyncEngineImpl(
            upiApiClient = mockApiClient,
            accountRepository = FakeAccountRepository(
                createAccount(accountA, "私人"),
                createAccount(accountB, "公務")
            ),
            localDataSource = fakeLocal
        )

        val result = syncEngine.fetchDetailImmediately(accountB, "EZ04086108", "2026-10-21")
        assertTrue(result.isSuccess)
        assertNotNull(fakeLocal.getInvoiceDetail("EZ04086108"))
    }
}
