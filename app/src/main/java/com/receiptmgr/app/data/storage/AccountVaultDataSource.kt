package com.receiptmgr.app.data.storage

import com.receiptmgr.app.domain.model.auth.AccountVaultSnapshot

/**
 * 多載具帳號加密保險庫持久化介面契約 (AccountVaultDataSource)。
 */
interface AccountVaultDataSource {
    suspend fun load(): AccountVaultSnapshot
    suspend fun save(snapshot: AccountVaultSnapshot)
}
