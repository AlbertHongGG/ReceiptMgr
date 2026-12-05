package com.receiptmgr.app

import com.receiptmgr.app.data.network.UiaHttpExecutor
import com.receiptmgr.app.data.network.UiaWinningNumberApiClient
import com.receiptmgr.app.data.repository.WinningNumberRepositoryImpl
import com.receiptmgr.app.data.storage.ApiLogManager
import com.receiptmgr.app.data.storage.WinningNumberLocalDataSource
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchLog
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchOutcome
import com.receiptmgr.app.domain.model.lottery.WinningNumberFetchStatus
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import com.receiptmgr.app.domain.repository.AuthRepository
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
import java.nio.file.Files
import java.time.LocalDate

class UiaListWinProtocolAndRepoTest {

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

    private class FakeAuthRepository(
        initialToken: String = "initial_token"
    ) : AuthRepository {
        private var token = initialToken
        private val _sessionState = MutableStateFlow<SessionState>(
            SessionState.Authenticated(
                SessionCredentials(
                    account = "0912345678",
                    payload = SessionPayload(sid = "sid_1", token = initialToken, liat = Long.MAX_VALUE / 2),
                    rawPayloadJson = "{}"
                )
            )
        )
        override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()
        val currentToken: String get() = token

        override suspend fun login(command: LoginCommand): Result<SessionCredentials> =
            Result.failure(UnsupportedOperationException())

        override suspend fun clearSession() = Unit

        override suspend fun <T> withUiaTokenRotation(
            block: suspend (accessToken: String) -> Result<Pair<T, String?>>
        ): Result<T> {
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
    fun `listwin parses Phase 9 payload and rotates token through AuthRepository`() = runBlocking {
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
        val auth = FakeAuthRepository(initialToken = "tok_1")
        val repo = WinningNumberRepositoryImpl(
            apiClient = apiClient,
            localDataSource = local,
            authRepository = auth,
            currentDateProvider = { LocalDate.of(2026, 8, 1) },
            nowMillisProvider = { 5_000_000L }
        )

        val firstRes = repo.getWinningNumbers(BillingPeriod(2026, 6)).getOrThrow()
        assertTrue(firstRes is WinningNumberFetchOutcome.Available)
        val available = firstRes as WinningNumberFetchOutcome.Available
        assertEquals(false, available.fromCache)
        assertEquals("38548029", available.sheet.specialPrize)
        assertEquals("10138845", available.sheet.grandPrize)
        assertEquals(listOf("24121106", "28589937", "83663333"), available.sheet.firstPrizes)
        assertEquals(1, available.sheet.remitSchedules.size)
        assertEquals("rotated_tok_2", auth.currentToken)

        // 第二次查詢應命中本地快取
        val secondRes = repo.getWinningNumbers(BillingPeriod(2026, 6)).getOrThrow()
        assertTrue(secondRes is WinningNumberFetchOutcome.Available)
        assertTrue((secondRes as WinningNumberFetchOutcome.Available).fromCache)
    }

    @Test
    fun `listwin maps 901 to NoDataYet and -201 to SessionExpired`() = runBlocking {
        val local = FakeLocalDataSource()
        val auth = FakeAuthRepository()

        val noDataRepo = WinningNumberRepositoryImpl(
            apiClient = createApiClient("""{"result":901,"id":"r1","message":"no data"}"""),
            localDataSource = local,
            authRepository = auth,
            currentDateProvider = { LocalDate.of(2026, 9, 25) },
            nowMillisProvider = { 10_000L }
        )
        val noDataOutcome = noDataRepo.getWinningNumbers(BillingPeriod(2026, 8)).getOrThrow()
        assertTrue(noDataOutcome is WinningNumberFetchOutcome.NoDataYet)
        assertEquals(WinningNumberFetchStatus.NO_DATA, local.getFetchLog("202608")?.status)

        val expiredRepo = WinningNumberRepositoryImpl(
            apiClient = createApiClient("""{"result":-201,"id":"r2","message":"invalid session"}"""),
            localDataSource = FakeLocalDataSource(),
            authRepository = auth,
            currentDateProvider = { LocalDate.of(2026, 9, 25) }
        )
        val expiredOutcome = expiredRepo.getWinningNumbers(BillingPeriod(2026, 8)).getOrThrow()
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
