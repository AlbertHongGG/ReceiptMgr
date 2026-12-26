package com.receiptmgr.app.domain.repository

import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import kotlinx.coroutines.flow.StateFlow

/**
 * 多載具帳號管理與認證倉儲契約 (AccountRepository)。
 */
interface AccountRepository {

    val accountsState: StateFlow<AccountRegistryState>

    /** 確保加密保險庫已完成載入並回傳最新狀態快照（供背景 Worker 冷啟動使用）。 */
    suspend fun getState(): AccountRegistryState

    suspend fun getAccount(accountId: AccountId): CarrierAccount?

    suspend fun getActiveAccount(): CarrierAccount?

    suspend fun getPrimaryAccount(): CarrierAccount?

    /**
     * 執行財政部 UIA 登入驗證，並寫入多帳號清單（已存在則原地刷新憑證，不存在則新增）。
     */
    suspend fun login(
        command: LoginCommand,
        alias: String? = null
    ): Result<CarrierAccount>

    suspend fun switchActiveAccount(accountId: AccountId)

    suspend fun setPrimaryAccount(accountId: AccountId)

    suspend fun updateAlias(accountId: AccountId, alias: String)

    suspend fun updateAutoSyncSetting(
        accountId: AccountId,
        enabled: Boolean,
        baselineDate: String? = null
    )

    suspend fun markSessionInvalidated(accountId: AccountId)

    suspend fun removeAccount(
        accountId: AccountId,
        mode: AccountRemovalMode = AccountRemovalMode.CREDENTIALS_ONLY
    )

    /**
     * 針對指定 [accountId] 以 per-account 互斥鎖執行需要 UIA `access_token` (`sid|token`) 之 API 呼叫。
     * 若回傳新輪換 token，精準回寫至目標帳號並持久化；若回傳 SessionInvalidated，僅標記該帳號失效。
     */
    suspend fun <T> withUiaTokenRotation(
        accountId: AccountId,
        block: suspend (accessToken: String) -> Result<Pair<T, String?>>
    ): Result<T>
}
