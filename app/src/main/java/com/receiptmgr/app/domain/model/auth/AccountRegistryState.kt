package com.receiptmgr.app.domain.model.auth

import kotlinx.serialization.Serializable

/**
 * 持久化儲存於加密 Vault 的帳號快照模型。
 */
@Serializable
data class AccountVaultSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val accounts: List<CarrierAccount> = emptyList(),
    val activeAccountId: AccountId? = null,
    val primaryAccountId: AccountId? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * 多帳號全域狀態機（Immutable Domain State Machine）。
 *
 * 強制維護以下領域不變量：
 * 1. [accounts] 內所有 [CarrierAccount.id] 嚴格唯一。
 * 2. 若 [accounts] 為空，[activeAccountId] 與 [primaryAccountId] 皆必為 null。
 * 3. 若 [accounts] 非空，[activeAccountId] 與 [primaryAccountId] 皆必指向清單內有效帳號。
 */
data class AccountRegistryState(
    val accounts: List<CarrierAccount> = emptyList(),
    val activeAccountId: AccountId? = null,
    val primaryAccountId: AccountId? = null,
    val isInitialized: Boolean = false
) {
    init {
        val ids = accounts.map { it.id }
        require(ids.size == ids.toSet().size) { "Duplicate AccountId in AccountRegistryState" }
        if (accounts.isEmpty()) {
            require(activeAccountId == null && primaryAccountId == null) {
                "Empty AccountRegistryState cannot have active or primary account"
            }
        } else {
            require(activeAccountId != null && activeAccountId in ids) {
                "activeAccountId must exist in accounts"
            }
            require(primaryAccountId != null && primaryAccountId in ids) {
                "primaryAccountId must exist in accounts"
            }
        }
    }

    val isEmpty: Boolean
        get() = accounts.isEmpty()

    val activeAccount: CarrierAccount?
        get() = activeAccountId?.let { id -> accounts.firstOrNull { it.id == id } }

    val primaryAccount: CarrierAccount?
        get() = primaryAccountId?.let { id -> accounts.firstOrNull { it.id == id } }

    val hasAnyExpiredAccount: Boolean
        get() = accounts.any { !it.isSessionValid }

    val autoSyncEnabledAccounts: List<CarrierAccount>
        get() = accounts.filter { it.autoSyncEnabled }

    fun find(id: AccountId): CarrierAccount? = accounts.firstOrNull { it.id == id }

    fun isPrimary(id: AccountId): Boolean = primaryAccountId == id

    fun isActive(id: AccountId): Boolean = activeAccountId == id

    /**
     * 登入成功後寫入帳號：
     * - 若相同 [AccountId] 已存在，視為重新驗證，原地更新憑證並保留既有自動同步設定與基準日。
     * - 若為全新帳號，加入清單尾部並設定當日為自動記帳基準日；若為第一位帳號則同時設為主帳號。
     * - 兩種情境皆將該帳號切換為當前檢視帳號 [activeAccountId]。
     */
    fun upsertLogin(
        credentials: SessionCredentials,
        alias: String? = null,
        defaultBaselineDate: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<AccountRegistryState, CarrierAccount> {
        val accountId = AccountId.from(credentials.barcode)
        val trimmedAlias = alias?.trim().orEmpty()
        val existingIndex = accounts.indexOfFirst { it.id == accountId }

        return if (existingIndex >= 0) {
            val existing = accounts[existingIndex]
            val updated = existing.copy(
                alias = if (trimmedAlias.isNotEmpty()) trimmedAlias else existing.alias,
                credentials = credentials,
                sessionInvalidated = false
            )
            val newAccounts = accounts.toMutableList().apply { set(existingIndex, updated) }
            val nextState = copy(
                accounts = newAccounts,
                activeAccountId = accountId,
                primaryAccountId = primaryAccountId ?: accountId,
                isInitialized = true
            )
            nextState to updated
        } else {
            val created = CarrierAccount(
                id = accountId,
                alias = trimmedAlias,
                credentials = credentials,
                autoSyncEnabled = true,
                autoSyncBaselineDate = defaultBaselineDate,
                sessionInvalidated = false,
                createdAtMillis = nowMillis
            )
            val newAccounts = accounts + created
            val nextState = copy(
                accounts = newAccounts,
                activeAccountId = accountId,
                primaryAccountId = primaryAccountId ?: accountId,
                isInitialized = true
            )
            nextState to created
        }
    }

    fun switchActive(id: AccountId): AccountRegistryState {
        if (accounts.none { it.id == id } || activeAccountId == id) return this
        return copy(activeAccountId = id)
    }

    fun setPrimary(id: AccountId): AccountRegistryState {
        if (accounts.none { it.id == id } || primaryAccountId == id) return this
        return copy(primaryAccountId = id)
    }

    fun updateAccount(
        id: AccountId,
        transform: (CarrierAccount) -> CarrierAccount
    ): AccountRegistryState {
        val index = accounts.indexOfFirst { it.id == id }
        if (index < 0) return this
        val current = accounts[index]
        val updated = transform(current)
        require(updated.id == id) { "AccountId cannot be mutated via updateAccount" }
        if (updated == current) return this
        val newAccounts = accounts.toMutableList().apply { set(index, updated) }
        return copy(accounts = newAccounts)
    }

    fun markSessionInvalidated(id: AccountId): AccountRegistryState {
        return updateAccount(id) { it.copy(sessionInvalidated = true) }
    }

    /**
     * 移除指定帳號並自動修復指標不變量：
     * - 移除主帳號時，剩餘第一位自動遞補為主帳號。
     * - 移除活躍帳號時，自動回退至最新主帳號。
     */
    fun removeAccount(id: AccountId): AccountRegistryState {
        val remaining = accounts.filterNot { it.id == id }
        if (remaining.size == accounts.size) return this
        if (remaining.isEmpty()) {
            return copy(
                accounts = emptyList(),
                activeAccountId = null,
                primaryAccountId = null
            )
        }

        val nextPrimary = if (primaryAccountId == id || remaining.none { it.id == primaryAccountId }) {
            remaining.first().id
        } else {
            primaryAccountId
        }
        val nextActive = if (activeAccountId == id || remaining.none { it.id == activeAccountId }) {
            nextPrimary
        } else {
            activeAccountId
        }

        return copy(
            accounts = remaining,
            activeAccountId = nextActive,
            primaryAccountId = nextPrimary
        )
    }

    fun toSnapshot(): AccountVaultSnapshot = AccountVaultSnapshot(
        schemaVersion = AccountVaultSnapshot.CURRENT_SCHEMA_VERSION,
        accounts = accounts,
        activeAccountId = activeAccountId,
        primaryAccountId = primaryAccountId
    )

    companion object {
        val Uninitialized = AccountRegistryState(isInitialized = false)

        fun fromSnapshot(snapshot: AccountVaultSnapshot): AccountRegistryState {
            val deduped = snapshot.accounts.distinctBy { it.id }
            if (deduped.isEmpty()) {
                return AccountRegistryState(
                    accounts = emptyList(),
                    activeAccountId = null,
                    primaryAccountId = null,
                    isInitialized = true
                )
            }
            val validPrimary = snapshot.primaryAccountId
                ?.takeIf { id -> deduped.any { it.id == id } }
                ?: deduped.first().id
            val validActive = snapshot.activeAccountId
                ?.takeIf { id -> deduped.any { it.id == id } }
                ?: validPrimary

            return AccountRegistryState(
                accounts = deduped,
                activeAccountId = validActive,
                primaryAccountId = validPrimary,
                isInitialized = true
            )
        }
    }
}
