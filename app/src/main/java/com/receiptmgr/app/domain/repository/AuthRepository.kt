package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionState
import kotlinx.coroutines.flow.StateFlow

interface AuthRepository {
    val sessionState: StateFlow<SessionState>
    suspend fun login(command: LoginCommand): Result<SessionCredentials>
    suspend fun clearSession()

    /**
     * 以互斥鎖序列化執行需要 UIA `access_token` (`sid|token`) 的 API 呼叫。
     * 呼叫端回傳 Pair(業務結果, 新輪換 token?)；若新 token 非空則立即持久化並同步至 [sessionState]。
     * 若呼叫端失敗且拋出或回傳 SessionInvalidated，不覆寫現有有效 token（由上層決定是否引導重登）。
     */
    suspend fun <T> withUiaTokenRotation(
        block: suspend (accessToken: String) -> Result<Pair<T, String?>>
    ): Result<T>
}
