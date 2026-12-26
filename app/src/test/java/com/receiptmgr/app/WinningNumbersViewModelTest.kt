package com.receiptmgr.app.presentation.features.lottery

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.repository.WinningNumberRepository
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
import org.junit.Assert.assertTrue
import org.junit.Test

class WinningNumbersViewModelTest {

    private val accountA = AccountId.from("/AAA1111")

    private fun makeAccount(
        id: AccountId = accountA,
        token: String = "tok_1",
        invalidated: Boolean = false
    ) = CarrierAccount(
        id = id,
        credentials = SessionCredentials(
            account = "0912345678",
            payload = SessionPayload(
                sid = "sid_1",
                token = token,
                ssMe = "ssme",
                carrierCode = id.value,
                liat = Long.MAX_VALUE / 2
            ),
            rawPayloadJson = "{}"
        ),
        sessionInvalidated = invalidated,
        autoSyncBaselineDate = "20260101"
    )

    private class FakeWinningNumberRepository : WinningNumberRepository {
        var handler: suspend (AccountId, BillingPeriod, Boolean) -> Result<WinningNumberFetchOutcome> = { _, period, _ ->
            Result.success(WinningNumberFetchOutcome.NotDrawn(period))
        }

        override suspend fun getWinningNumbers(
            accountId: AccountId,
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<WinningNumberFetchOutcome> = handler(accountId, period, forceRefresh)
    }

    private class FakeAccountRepository(
        initialAccount: CarrierAccount
    ) : AccountRepository {
        private val _state = MutableStateFlow(
            AccountRegistryState(
                accounts = listOf(initialAccount),
                activeAccountId = initialAccount.id,
                primaryAccountId = initialAccount.id,
                isInitialized = true
            )
        )
        override val accountsState: StateFlow<AccountRegistryState> = _state.asStateFlow()

        fun emitAccount(account: CarrierAccount) {
            _state.value = AccountRegistryState(
                accounts = listOf(account),
                activeAccountId = account.id,
                primaryAccountId = account.id,
                isInitialized = true
            )
        }

        override suspend fun getState(): AccountRegistryState = _state.value
        override suspend fun getAccount(accountId: AccountId): CarrierAccount? = _state.value.find(accountId)
        override suspend fun getActiveAccount(): CarrierAccount? = _state.value.activeAccount
        override suspend fun getPrimaryAccount(): CarrierAccount? = _state.value.primaryAccount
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

    private val sampleSheet = WinningNumberSheet(
        periodCode = "202606",
        startTimestampSeconds = 1785945600L,
        endTimestampSeconds = 1793894399L,
        specialPrize = "38548029",
        grandPrize = "10138845",
        firstPrizes = listOf("24121106", "28589937", "83663333")
    )

    @Test
    fun `auto reloads current period when active account recovers from expired to valid`() = runBlocking {
        val period = BillingPeriod(2026, 6)
        var callCount = 0
        val repo = FakeWinningNumberRepository().apply {
            handler = { accountId, _, _ ->
                assertEquals(accountA, accountId)
                callCount++
                if (callCount == 1) {
                    Result.success(WinningNumberFetchOutcome.SessionExpired("登入會話已失效 (代碼: -201)"))
                } else {
                    Result.success(WinningNumberFetchOutcome.Available(sheet = sampleSheet, fromCache = false))
                }
            }
        }
        val accountRepo = FakeAccountRepository(makeAccount(invalidated = true))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = WinningNumbersViewModel(
            winningNumberRepository = repo,
            accountRepository = accountRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            currentPeriodProvider = { BillingPeriod(2026, 8) },
            initialPeriod = period
        )

        delay(40)
        assertTrue(vm.uiState.value.contentState is WinningNumbersContentState.SessionExpired)

        // 模擬重新驗證成功，該帳號恢復有效
        accountRepo.emitAccount(makeAccount(token = "tok_2", invalidated = false))

        delay(40)
        assertTrue(vm.uiState.value.contentState is WinningNumbersContentState.Content)
        val detail = (vm.uiState.value.contentState as WinningNumbersContentState.Content).detail
        assertEquals("38548029", detail.specialPrize)
        assertEquals("24121", detail.firstPrizes[0].prefixFive)
        assertEquals("106", detail.firstPrizes[0].tailThree)

        scope.cancel()
    }

    @Test
    fun `switching period cancels previous in-flight request`() = runBlocking {
        val firstGate = CompletableDeferred<Unit>()
        val repo = FakeWinningNumberRepository().apply {
            handler = { _, period, _ ->
                if (period == BillingPeriod(2026, 6)) {
                    firstGate.await()
                }
                Result.success(WinningNumberFetchOutcome.NotDrawn(period))
            }
        }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = WinningNumbersViewModel(
            winningNumberRepository = repo,
            accountRepository = FakeAccountRepository(makeAccount()),
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            currentPeriodProvider = { BillingPeriod(2026, 8) },
            initialPeriod = BillingPeriod(2026, 6)
        )

        vm.selectNextPeriod()
        delay(50)

        val state = vm.uiState.value
        assertEquals(BillingPeriod(2026, 8), state.currentPeriod)
        assertTrue(state.contentState is WinningNumbersContentState.NotDrawn)

        firstGate.complete(Unit)
        scope.cancel()
    }
}
