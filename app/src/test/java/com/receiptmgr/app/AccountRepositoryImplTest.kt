package com.receiptmgr.app

import com.receiptmgr.app.data.network.UiaAuthApiClient
import com.receiptmgr.app.data.repository.AccountRepositoryImpl
import com.receiptmgr.app.data.storage.AccountVaultDataSource
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.AccountVaultSnapshot
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.widget.CarrierWidgetRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class AccountRepositoryImplTest {

    private class InMemoryVault(
        private var snapshot: AccountVaultSnapshot
    ) : AccountVaultDataSource {
        override suspend fun load(): AccountVaultSnapshot = snapshot
        override suspend fun save(snapshot: AccountVaultSnapshot) {
            this.snapshot = snapshot
        }
    }

    private class CountingWidgetRefresher : CarrierWidgetRefresher {
        var refreshCount = 0
        override suspend fun refreshAll() {
            refreshCount++
        }
    }

    private fun makeAccount(
        id: String,
        alias: String,
        token: String,
        sid: String
    ): CarrierAccount {
        return CarrierAccount(
            id = AccountId.from(id),
            alias = alias,
            credentials = SessionCredentials(
                account = "0912345678",
                payload = SessionPayload(
                    sid = sid,
                    token = token,
                    ssMe = "ssme_$sid",
                    liat = System.currentTimeMillis() / 1000L,
                    carrierCode = id
                ),
                rawPayloadJson = "{}"
            ),
            autoSyncEnabled = true,
            autoSyncBaselineDate = "20261201"
        )
    }

    @Test
    fun `withUiaTokenRotation isolates rotation and invalidation per account`() = runBlocking {
        val accA = makeAccount("/AAA1111", "私人", "tok_a_1", "sid_a")
        val accB = makeAccount("/BBB2222", "公務", "tok_b_1", "sid_b")
        val vault = InMemoryVault(
            AccountVaultSnapshot(
                accounts = listOf(accA, accB),
                activeAccountId = accA.id,
                primaryAccountId = accA.id
            )
        )
        val refresher = CountingWidgetRefresher()
        val apiClient = UiaAuthApiClient(
            apiLogManager = com.receiptmgr.app.data.storage.ApiLogManager(android.content.ContextWrapper(null))
        )
        val repo = AccountRepositoryImpl(
            apiClient = apiClient,
            vaultDataSource = vault,
            widgetRefresher = refresher,
            clock = Clock.fixed(Instant.parse("2026-12-27T00:00:00Z"), ZoneId.of("Asia/Taipei")),
            scope = CoroutineScope(Dispatchers.Unconfined)
        )

        // 針對 B 輪換 token，不應影響 A
        val rotResult = repo.withUiaTokenRotation(accB.id) { accessToken ->
            assertEquals("sid_b|tok_b_1", accessToken)
            Result.success("ok" to "tok_b_2")
        }
        assertTrue(rotResult.isSuccess)
        assertEquals("tok_a_1", repo.getAccount(accA.id)?.credentials?.token)
        assertEquals("tok_b_2", repo.getAccount(accB.id)?.credentials?.token)

        // 針對 B 回報 SessionInvalidated，僅 B 失效、A 仍有效
        val invalidResult = repo.withUiaTokenRotation<String>(accB.id) {
            Result.failure(UiaProtocolException.SessionInvalidated(-201, "r1", "expired"))
        }
        assertTrue(invalidResult.isFailure)
        assertTrue(repo.getAccount(accA.id)!!.isSessionValid)
        assertFalse(repo.getAccount(accB.id)!!.isSessionValid)
    }

    @Test
    fun `switching active does not refresh widget but changing primary does and removal invokes cleanup`() = runBlocking {
        val accA = makeAccount("/AAA1111", "私人", "tok_a", "sid_a")
        val accB = makeAccount("/BBB2222", "公務", "tok_b", "sid_b")
        val vault = InMemoryVault(
            AccountVaultSnapshot(
                accounts = listOf(accA, accB),
                activeAccountId = accA.id,
                primaryAccountId = accA.id
            )
        )
        val refresher = CountingWidgetRefresher()
        val removedCalls = mutableListOf<Pair<AccountId, AccountRemovalMode>>()
        val apiClient = UiaAuthApiClient(
            apiLogManager = com.receiptmgr.app.data.storage.ApiLogManager(android.content.ContextWrapper(null))
        )
        val repo = AccountRepositoryImpl(
            apiClient = apiClient,
            vaultDataSource = vault,
            widgetRefresher = refresher,
            onAccountRemoved = { id, mode -> removedCalls.add(id to mode) },
            scope = CoroutineScope(Dispatchers.Unconfined)
        )

        repo.switchActiveAccount(accB.id)
        assertEquals(0, refresher.refreshCount)
        assertEquals(accB.id, repo.getActiveAccount()?.id)
        assertEquals(accA.id, repo.getPrimaryAccount()?.id)

        repo.setPrimaryAccount(accB.id)
        assertEquals(1, refresher.refreshCount)
        assertEquals(accB.id, repo.getPrimaryAccount()?.id)

        repo.removeAccount(accB.id, AccountRemovalMode.CREDENTIALS_AND_INVOICES)
        assertEquals(2, refresher.refreshCount)
        assertEquals(accA.id, repo.getPrimaryAccount()?.id)
        assertEquals(listOf(accB.id to AccountRemovalMode.CREDENTIALS_AND_INVOICES), removedCalls)
    }
}
