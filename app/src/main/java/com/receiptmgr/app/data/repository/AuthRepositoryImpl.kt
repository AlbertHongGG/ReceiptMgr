package com.receiptmgr.app.data.repository

import com.receiptmgr.app.data.network.UiaAuthApiClient
import com.receiptmgr.app.data.storage.EncryptedSessionDataSource
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.repository.AuthRepository
import com.receiptmgr.app.domain.widget.CarrierWidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AuthRepositoryImpl(
    private val apiClient: UiaAuthApiClient,
    private val sessionDataSource: EncryptedSessionDataSource,
    private val widgetRefresher: CarrierWidgetRefresher
) : AuthRepository {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val uiaTokenMutex = Mutex()
    private val _sessionState = MutableStateFlow<SessionState>(SessionState.Unauthenticated)
    override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()

    init {
        scope.launch {
            val savedSession = sessionDataSource.getSession()
            if (savedSession != null) {
                if (savedSession.isExpired) {
                    _sessionState.value = SessionState.Expired(savedSession)
                } else {
                    _sessionState.value = SessionState.Authenticated(savedSession)
                }
            } else {
                _sessionState.value = SessionState.Unauthenticated
            }
        }
    }

    override suspend fun login(command: LoginCommand): Result<SessionCredentials> {
        val result = apiClient.executeLogin(command)
        result.onSuccess { session ->
            sessionDataSource.saveSession(session)
            _sessionState.value = SessionState.Authenticated(session)
            runCatching { widgetRefresher.refreshAll() }
        }
        return result
    }

    override suspend fun clearSession() {
        uiaTokenMutex.withLock {
            sessionDataSource.clearSession()
            _sessionState.value = SessionState.Unauthenticated
            runCatching { widgetRefresher.refreshAll() }
        }
    }

    override suspend fun <T> withUiaTokenRotation(
        block: suspend (accessToken: String) -> Result<Pair<T, String?>>
    ): Result<T> = uiaTokenMutex.withLock {
        val currentSession = sessionDataSource.getSession()
            ?: return@withLock Result.failure(
                UiaProtocolException.SessionInvalidated(
                    resultCode = 401,
                    serverId = null,
                    serverMessage = "尚未登入"
                )
            )

        if (currentSession.isExpired) {
            _sessionState.value = SessionState.Expired(currentSession)
            return@withLock Result.failure(
                UiaProtocolException.SessionInvalidated(
                    resultCode = -201,
                    serverId = null,
                    serverMessage = "本地登入憑證已過期"
                )
            )
        }

        val outcome = block(currentSession.accessToken)
        return@withLock outcome.fold(
            onSuccess = { (value, rotatedToken) ->
                if (!rotatedToken.isNullOrBlank() && rotatedToken != currentSession.token) {
                    val updatedSession = currentSession.copy(
                        payload = currentSession.payload.copy(token = rotatedToken)
                    )
                    sessionDataSource.saveSession(updatedSession)
                    _sessionState.value = SessionState.Authenticated(updatedSession)
                }
                Result.success(value)
            },
            onFailure = { error ->
                if (error is UiaProtocolException.SessionInvalidated) {
                    _sessionState.value = SessionState.Expired(currentSession)
                }
                Result.failure(error)
            }
        )
    }
}
