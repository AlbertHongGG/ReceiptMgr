package com.receiptmgr.app.data.repository

import com.receiptmgr.app.data.network.UiaAuthApiClient
import com.receiptmgr.app.data.storage.AccountVaultDataSource
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.widget.CarrierWidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

/**
 * 多載具帳號管理與認證倉儲實作。
 *
 * 併發設計：
 * - [vaultMutex] 序列化所有對 [AccountRegistryState] 的狀態轉移與持久化寫入。
 * - [tokenMutexes] 依 [AccountId] 細粒度鎖定 UIA Token 輪換，避免不同帳號互相阻塞或誤覆寫。
 */
class AccountRepositoryImpl(
    private val apiClient: UiaAuthApiClient,
    private val vaultDataSource: AccountVaultDataSource,
    private val widgetRefresher: CarrierWidgetRefresher,
    private val onAccountRemoved: suspend (AccountId, AccountRemovalMode) -> Unit = { _, _ -> },
    private val clock: Clock = Clock.systemDefaultZone(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : AccountRepository {

    companion object {
        private val BASELINE_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }

    private val vaultMutex = Mutex()
    private val tokenMutexes = ConcurrentHashMap<AccountId, Mutex>()

    private val _accountsState = MutableStateFlow(AccountRegistryState.Uninitialized)
    override val accountsState: StateFlow<AccountRegistryState> = _accountsState.asStateFlow()

    init {
        scope.launch {
            ensureInitializedLocked()
        }
    }

    override suspend fun getState(): AccountRegistryState {
        val current = _accountsState.value
        if (current.isInitialized) return current
        return ensureInitializedLocked()
    }

    override suspend fun getAccount(accountId: AccountId): CarrierAccount? {
        return getState().find(accountId)
    }

    override suspend fun getActiveAccount(): CarrierAccount? {
        return getState().activeAccount
    }

    override suspend fun getPrimaryAccount(): CarrierAccount? {
        return getState().primaryAccount
    }

    override suspend fun login(
        command: LoginCommand,
        alias: String?
    ): Result<CarrierAccount> {
        val loginResult = apiClient.executeLogin(command)
        return loginResult.map { credentials ->
            var savedAccount: CarrierAccount? = null
            var shouldRefreshWidget = false

            mutateState { previous ->
                val todayBaseline = LocalDate.now(clock).format(BASELINE_DATE_FORMATTER)
                val (next, account) = previous.upsertLogin(
                    credentials = credentials,
                    alias = alias,
                    defaultBaselineDate = todayBaseline,
                    nowMillis = clock.millis()
                )
                savedAccount = account
                shouldRefreshWidget = previous.primaryAccount?.barcode != next.primaryAccount?.barcode
                next
            }

            if (shouldRefreshWidget) {
                runCatching { widgetRefresher.refreshAll() }
            }
            requireNotNull(savedAccount)
        }
    }

    override suspend fun switchActiveAccount(accountId: AccountId) {
        mutateState { it.switchActive(accountId) }
    }

    override suspend fun setPrimaryAccount(accountId: AccountId) {
        var changed = false
        mutateState { previous ->
            val next = previous.setPrimary(accountId)
            changed = previous.primaryAccountId != next.primaryAccountId
            next
        }
        if (changed) {
            runCatching { widgetRefresher.refreshAll() }
        }
    }

    override suspend fun updateAlias(accountId: AccountId, alias: String) {
        val normalized = alias.trim()
        mutateState { state ->
            state.updateAccount(accountId) { it.copy(alias = normalized) }
        }
    }

    override suspend fun updateAutoSyncSetting(
        accountId: AccountId,
        enabled: Boolean,
        baselineDate: String?
    ) {
        mutateState { state ->
            state.updateAccount(accountId) { account ->
                account.copy(
                    autoSyncEnabled = enabled,
                    autoSyncBaselineDate = baselineDate?.takeIf {
                        it.length == 8 && it.all(Char::isDigit)
                    } ?: account.autoSyncBaselineDate
                )
            }
        }
    }

    override suspend fun markSessionInvalidated(accountId: AccountId) {
        mutateState { it.markSessionInvalidated(accountId) }
    }

    override suspend fun removeAccount(
        accountId: AccountId,
        mode: AccountRemovalMode
    ) {
        val tokenLock = mutexFor(accountId)
        var removed = false
        var shouldRefreshWidget = false

        tokenLock.withLock {
            mutateState { previous ->
                if (previous.find(accountId) == null) return@mutateState previous
                val next = previous.removeAccount(accountId)
                removed = true
                shouldRefreshWidget = previous.primaryAccount?.barcode != next.primaryAccount?.barcode
                next
            }
        }

        if (removed) {
            tokenMutexes.remove(accountId)
            onAccountRemoved(accountId, mode)
            if (shouldRefreshWidget) {
                runCatching { widgetRefresher.refreshAll() }
            }
        }
    }

    override suspend fun <T> withUiaTokenRotation(
        accountId: AccountId,
        block: suspend (accessToken: String) -> Result<Pair<T, String?>>
    ): Result<T> = mutexFor(accountId).withLock {
        val account = getAccount(accountId)
            ?: return@withLock Result.failure(
                UiaProtocolException.SessionInvalidated(
                    resultCode = 401,
                    serverId = null,
                    serverMessage = "找不到指定的載具帳號"
                )
            )

        val credentials = account.credentials
        if (!account.isSessionValid) {
            if (!account.sessionInvalidated && credentials.isExpired) {
                markSessionInvalidated(accountId)
            }
            return@withLock Result.failure(
                UiaProtocolException.SessionInvalidated(
                    resultCode = -201,
                    serverId = null,
                    serverMessage = "載具「${account.displayName}」憑證已過期，請重新登入"
                )
            )
        }

        val outcome = block(credentials.accessToken)
        return@withLock outcome.fold(
            onSuccess = { (value, rotatedToken) ->
                if (!rotatedToken.isNullOrBlank() && rotatedToken != credentials.token) {
                    mutateState { state ->
                        state.updateAccount(accountId) { latest ->
                            latest.copy(
                                credentials = latest.credentials.copy(
                                    payload = latest.credentials.payload.copy(token = rotatedToken)
                                ),
                                sessionInvalidated = false
                            )
                        }
                    }
                }
                Result.success(value)
            },
            onFailure = { error ->
                if (error is UiaProtocolException.SessionInvalidated) {
                    markSessionInvalidated(accountId)
                }
                Result.failure(error)
            }
        )
    }

    private fun mutexFor(accountId: AccountId): Mutex {
        return tokenMutexes.computeIfAbsent(accountId) { Mutex() }
    }

    private suspend fun ensureInitializedLocked(): AccountRegistryState = vaultMutex.withLock {
        val current = _accountsState.value
        if (current.isInitialized) return@withLock current
        val snapshot = vaultDataSource.load()
        val hydrated = AccountRegistryState.fromSnapshot(snapshot)
        _accountsState.value = hydrated
        hydrated
    }

    private suspend fun mutateState(
        transform: (AccountRegistryState) -> AccountRegistryState
    ): AccountRegistryState = vaultMutex.withLock {
        val current = if (_accountsState.value.isInitialized) {
            _accountsState.value
        } else {
            AccountRegistryState.fromSnapshot(vaultDataSource.load())
        }
        val next = transform(current)
        if (next != current || !_accountsState.value.isInitialized) {
            vaultDataSource.save(next.toSnapshot())
            _accountsState.value = next
        }
        next
    }
}
