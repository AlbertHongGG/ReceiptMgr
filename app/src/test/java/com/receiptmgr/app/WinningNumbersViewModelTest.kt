package com.receiptmgr.app.presentation.features.lottery

import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.repository.AuthRepository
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

    private class FakeWinningNumberRepository : WinningNumberRepository {
        var handler: suspend (BillingPeriod, Boolean) -> Result<WinningNumberFetchOutcome> = { period, _ ->
            Result.success(WinningNumberFetchOutcome.NotDrawn(period))
        }

        override suspend fun getWinningNumbers(
            period: BillingPeriod,
            forceRefresh: Boolean
        ): Result<WinningNumberFetchOutcome> = handler(period, forceRefresh)
    }

    private class FakeAuthRepository(
        initialState: SessionState = SessionState.Authenticated(
            SessionCredentials(
                account = "0912345678",
                payload = SessionPayload(sid = "sid_1", token = "tok_1", liat = Long.MAX_VALUE / 2),
                rawPayloadJson = "{}"
            )
        )
    ) : AuthRepository {
        private val _sessionState = MutableStateFlow(initialState)
        override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

        fun emitState(state: SessionState) {
            _sessionState.value = state
        }

        override suspend fun login(command: LoginCommand): Result<SessionCredentials> =
            Result.failure(UnsupportedOperationException())

        override suspend fun clearSession() {
            _sessionState.value = SessionState.Unauthenticated
        }

        override suspend fun <T> withUiaTokenRotation(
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
    fun `auto reloads current period when auth session recovers from expired to authenticated`() = runBlocking {
        val period = BillingPeriod(2026, 6)
        var callCount = 0
        val repo = FakeWinningNumberRepository().apply {
            handler = { _, _ ->
                callCount++
                if (callCount == 1) {
                    Result.success(WinningNumberFetchOutcome.SessionExpired("登入會話已失效 (代碼: -201)"))
                } else {
                    Result.success(WinningNumberFetchOutcome.Available(sheet = sampleSheet, fromCache = false))
                }
            }
        }
        val authRepo = FakeAuthRepository()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val vm = WinningNumbersViewModel(
            winningNumberRepository = repo,
            authRepository = authRepo,
            defaultDispatcher = Dispatchers.Unconfined,
            externalScope = scope,
            currentPeriodProvider = { BillingPeriod(2026, 8) },
            initialPeriod = period
        )

        delay(40)
        assertTrue(vm.uiState.value.contentState is WinningNumbersContentState.SessionExpired)

        // 模擬登入成功後 sessionState 重新發出 Authenticated
        authRepo.emitState(
            SessionState.Authenticated(
                SessionCredentials(
                    account = "0912345678",
                    payload = SessionPayload(sid = "sid_2", token = "tok_2", liat = Long.MAX_VALUE / 2),
                    rawPayloadJson = "{}"
                )
            )
        )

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
            authRepository = FakeAuthRepository(),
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
