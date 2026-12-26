package com.receiptmgr.app

import com.receiptmgr.app.data.network.UiaHttpExecutor
import com.receiptmgr.app.data.network.UiaWinningNumberApiClient
import com.receiptmgr.app.data.repository.WinningNumberRepositoryImpl
import com.receiptmgr.app.data.storage.WinningNumberLocalDataSource
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.repository.AccountRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class UiaListWinProtocolAndRepoTest {

    private val testAccountId = AccountId.from("/TEST001")

    private class FakeLocalDataSource : WinningNumberLocalDataSource {
        private val sheets = mutableMapOf<String, WinningNumberSheet>()
        private val logs = mutableMapOf<String, WinningNumberFetchLog>()

        override suspend fun getWinningNumberSheet(periodCode: String): WinningNumberSheet? = sheets[periodCode]

        override suspend fun saveWinningNumberSheet(sheet: WinningNumberSheet) {
            sheets[sheet.periodCode] = sheet
        }

        override suspend fun getFetchLog(periodCode: String): WinningNumberFetchLog? = logs[periodCode]

        override suspend fun saveFetchLog(log: WinningNumberFetchLog) {
            logs[log.periodCode] = log
        }

        override suspend fun clearAll() {
            sheets.clear()
            logs.clear()
        }
    }

    private class FakeAccountRepository(
        private val targetId: AccountId,
        initialToken: String = "initial_token"
    ) : AccountRepository {
        private var token = initialToken
        private val acc = CarrierAccount(
            id = targetId,
            credentials = SessionCredentials(
                account = "0912345678",
                payload = SessionPayload(
                    sid = "sid_1",
                    token = initialToken,
                    ssMe = "ssme",
                    carrierCode = targetId.value,
                    liat = Long.MAX_VALUE / 2
                ),
                rawPayloadJson = "{}"
            ),
            autoSyncBaselineDate = "20260101"
        )
        private val _state = MutableStateFlow(AccountRegistryState(listOf(acc), targetId, targetId, isInitialized = true))
        override val accountsState: StateFlow<AccountRegistryState> = _state.asStateFlow()
        val currentToken: String get() = token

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
        ): Result<T> {
            assertEquals(targetId, accountId)
            val outcome = block("sid_1|$token")
            return outcome.map { (value, rotatedToken) ->
                if (!rotatedToken.isNullOrBlank()) {
                    token = rotatedToken
                }
                value
            }
        }
    }

    private fun createApiClient(responseJson: String): UiaWinningNumberApiClient {
        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_2)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        return UiaWinningNumberApiClient(
            apiLogManager = null,
            httpExecutor = UiaHttpExecutor(okHttpClient)
        )
    }

    @Test
    fun `listwin parses payload and rotates token through AccountRepository for current account`() = runBlocking {
        val sampleJson = """
            {
              "result": 0,
              "payload": {
                "list": [
                  {
                    "period": "202606",
                    "start_ts": 1785945600,
                    "end_ts": 1793894399,
                    "win_data": [
                      {"nums": ["24121106", "28589937", "83663333"], "wins": [], "type": "t", "desc": ""},
                      {"nums": ["10138845"], "wins": [], "type": "s", "desc": ""},
                      {"nums": ["38548029"], "wins": [], "type": "ss", "desc": ""}
                    ],
                    "rmts": [
                      {"type": 1, "modify_at": 1788969600, "transfer_at": 1789833600}
                    ]
                  }
                ],
                "token": "rotated_tok_2"
              },
              "id": "req_1"
            }
        """.trimIndent()

        val apiClient = createApiClient(sampleJson)
        val local = FakeLocalDataSource()
        val accountRepo = FakeAccountRepository(testAccountId, initialToken = "tok_1")
        val repo = WinningNumberRepositoryImpl(
            apiClient = apiClient,
            localDataSource = local,
            accountRepository = accountRepo,
            currentDateProvider = { LocalDate.of(2026, 8, 1) },
            nowMillisProvider = { 5_000_000L }
        )

        val firstRes = repo.getWinningNumbers(testAccountId, BillingPeriod(2026, 6)).getOrThrow()
        assertTrue(firstRes is WinningNumberFetchOutcome.Available)
        val available = firstRes as WinningNumberFetchOutcome.Available
        assertEquals(false, available.fromCache)
        assertEquals("38548029", available.sheet.specialPrize)
        assertEquals("10138845", available.sheet.grandPrize)
        assertEquals(listOf("24121106", "28589937", "83663333"), available.sheet.firstPrizes)
        assertEquals(1, available.sheet.remitSchedules.size)
        assertEquals("rotated_tok_2", accountRepo.currentToken)

        // 第二次查詢應命中共用本地快取
        val secondRes = repo.getWinningNumbers(AccountId.from("/OTHER02"), BillingPeriod(2026, 6)).getOrThrow()
        assertTrue(secondRes is WinningNumberFetchOutcome.Available)
        assertTrue((secondRes as WinningNumberFetchOutcome.Available).fromCache)
    }

    @Test
    fun `listwin maps 901 to NoDataYet and -201 to SessionExpired`() = runBlocking {
        val local = FakeLocalDataSource()
        val accountRepo = FakeAccountRepository(testAccountId)

        val noDataRepo = WinningNumberRepositoryImpl(
            apiClient = createApiClient("""{"result":901,"id":"r1","message":"no data"}"""),
            localDataSource = local,
            accountRepository = accountRepo,
            currentDateProvider = { LocalDate.of(2026, 9, 25) },
            nowMillisProvider = { 10_000L }
        )
        val noDataOutcome = noDataRepo.getWinningNumbers(testAccountId, BillingPeriod(2026, 8)).getOrThrow()
        assertTrue(noDataOutcome is WinningNumberFetchOutcome.NoDataYet)
        assertEquals(WinningNumberFetchStatus.NO_DATA, local.getFetchLog("202608")?.status)

        val expiredRepo = WinningNumberRepositoryImpl(
            apiClient = createApiClient("""{"result":-201,"id":"r2","message":"invalid session"}"""),
            localDataSource = FakeLocalDataSource(),
            accountRepository = accountRepo,
            currentDateProvider = { LocalDate.of(2026, 9, 25) }
        )
        val expiredOutcome = expiredRepo.getWinningNumbers(testAccountId, BillingPeriod(2026, 8)).getOrThrow()
        assertTrue(expiredOutcome is WinningNumberFetchOutcome.SessionExpired)
    }

    @Test
    fun `listwin client throws SessionInvalidated on -354`() = runBlocking {
        val client = createApiClient("""{"result":-354,"id":"r3","message":"dup"}""")
        val res = client.fetchWinningNumbers("sid|tok", listOf("202608"))
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is UiaProtocolException.SessionInvalidated)
    }
}
