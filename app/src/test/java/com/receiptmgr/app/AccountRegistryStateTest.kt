package com.receiptmgr.app

import com.receiptmgr.app.domain.model.auth.AccountAuthStatus
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountVaultSnapshot
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRegistryStateTest {

    private fun validCredentials(
        phone: String,
        carrierCode: String,
        token: String = "tok_1",
        nickName: String = ""
    ): SessionCredentials {
        return SessionCredentials(
            account = phone,
            payload = SessionPayload(
                sid = "sid_$phone",
                token = token,
                ssMe = "ssme_$phone",
                liat = System.currentTimeMillis() / 1000L,
                carrierCode = carrierCode,
                nickName = nickName
            ),
            rawPayloadJson = "{}"
        )
    }

    @Test
    fun `first login sets both active and primary while second login preserves primary`() {
        val (s1, personal) = AccountRegistryState.Uninitialized.upsertLogin(
            credentials = validCredentials("0912345678", "/personal"),
            alias = "私人手機",
            defaultBaselineDate = "20261201",
            nowMillis = 1000L
        )
        assertEquals(AccountId("/PERSONAL"), personal.id)
        assertEquals(personal.id, s1.activeAccountId)
        assertEquals(personal.id, s1.primaryAccountId)
        assertEquals("私人手機", personal.displayName)
        assertEquals("0912***678", personal.maskedPhone)

        val (s2, work) = s1.upsertLogin(
            credentials = validCredentials("0987654321", "/work001"),
            alias = "公務機",
            defaultBaselineDate = "20261227",
            nowMillis = 2000L
        )
        assertEquals(2, s2.accounts.size)
        assertEquals(work.id, s2.activeAccountId)
        assertEquals(personal.id, s2.primaryAccountId)
        assertEquals("20261201", s2.find(personal.id)?.autoSyncBaselineDate)
        assertEquals("20261227", s2.find(work.id)?.autoSyncBaselineDate)
    }

    @Test
    fun `reauth updates credentials in place and preserves baseline and autoSyncEnabled`() {
        val (s1, personal) = AccountRegistryState.Uninitialized.upsertLogin(
            credentials = validCredentials("0912345678", "/PER0001", token = "old_tok"),
            alias = "私人手機",
            defaultBaselineDate = "20261101",
            nowMillis = 1000L
        )
        val disabledAndExpired = s1
            .updateAccount(personal.id) { it.copy(autoSyncEnabled = false) }
            .markSessionInvalidated(personal.id)

        assertEquals(AccountAuthStatus.EXPIRED, disabledAndExpired.find(personal.id)?.authStatus)

        val (reauthed, updated) = disabledAndExpired.upsertLogin(
            credentials = validCredentials("0912345678", "/per0001", token = "new_tok"),
            alias = "", // 空白別名不應覆蓋既有別名
            defaultBaselineDate = "20261227",
            nowMillis = 9999L
        )

        assertEquals(1, reauthed.accounts.size)
        assertEquals("new_tok", updated.credentials.token)
        assertEquals("私人手機", updated.alias)
        assertEquals("20261101", updated.autoSyncBaselineDate)
        assertFalse(updated.autoSyncEnabled)
        assertTrue(updated.isSessionValid)
    }

    @Test
    fun `removing active or primary maintains invariants and falls back predictably`() {
        val (s1, acc1) = AccountRegistryState.Uninitialized.upsertLogin(
            credentials = validCredentials("0911111111", "/AAA1111"),
            alias = "主帳號",
            defaultBaselineDate = "20261201"
        )
        val (s2, acc2) = s1.upsertLogin(
            credentials = validCredentials("0922222222", "/BBB2222"),
            alias = "公務機",
            defaultBaselineDate = "20261202"
        )

        // 移除當前檢視中的 acc2 -> 應回退至主帳號 acc1
        val afterRemoveActive = s2.removeAccount(acc2.id)
        assertEquals(1, afterRemoveActive.accounts.size)
        assertEquals(acc1.id, afterRemoveActive.activeAccountId)
        assertEquals(acc1.id, afterRemoveActive.primaryAccountId)

        // 若改為移除主帳號 acc1 -> 剩餘第一位 acc2 自動遞補為主帳號
        val afterRemovePrimary = s2.removeAccount(acc1.id)
        assertEquals(1, afterRemovePrimary.accounts.size)
        assertEquals(acc2.id, afterRemovePrimary.primaryAccountId)
        assertEquals(acc2.id, afterRemovePrimary.activeAccountId)

        // 移除最後一個帳號 -> 兩指標歸零
        val empty = afterRemovePrimary.removeAccount(acc2.id)
        assertTrue(empty.isEmpty)
        assertNull(empty.activeAccountId)
        assertNull(empty.primaryAccountId)
    }

    @Test
    fun `fromSnapshot heals stale pointers cleanly`() {
        val (_, acc) = AccountRegistryState.Uninitialized.upsertLogin(
            credentials = validCredentials("0912345678", "/AAA1111"),
            defaultBaselineDate = "20261201"
        )
        val corrupted = AccountVaultSnapshot(
            accounts = listOf(acc),
            activeAccountId = AccountId("/GHOST1"),
            primaryAccountId = AccountId("/GHOST2")
        )

        val healed = AccountRegistryState.fromSnapshot(corrupted)
        assertEquals(acc.id, healed.primaryAccountId)
        assertEquals(acc.id, healed.activeAccountId)
        assertTrue(healed.isInitialized)
    }
}
