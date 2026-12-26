package com.receiptmgr.app

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.receiptmgr.app.domain.barcode.code39.Code39Encoder
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.domain.widget.CarrierWidgetSnapshot
import com.receiptmgr.app.domain.widget.GetCarrierWidgetSnapshotUseCase
import com.receiptmgr.app.presentation.widget.layout.WidgetLayoutSpec
import com.receiptmgr.app.presentation.widget.layout.WidgetSizeTier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierWidgetDomainAndLayoutTest {

    private class FakeAccountRepository(
        initialPrimary: CarrierAccount? = null,
        initialActive: CarrierAccount? = initialPrimary
    ) : AccountRepository {
        private var primary: CarrierAccount? = initialPrimary
        private var active: CarrierAccount? = initialActive

        override val accountsState: StateFlow<AccountRegistryState> =
            MutableStateFlow(AccountRegistryState.Uninitialized)

        override suspend fun getState(): AccountRegistryState = accountsState.value
        override suspend fun getAccount(accountId: AccountId): CarrierAccount? =
            listOfNotNull(primary, active).firstOrNull { it.id == accountId }
        override suspend fun getActiveAccount(): CarrierAccount? = active
        override suspend fun getPrimaryAccount(): CarrierAccount? = primary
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
        ): Result<T> = Result.failure(UnsupportedOperationException())
    }

    private fun createAccount(
        carrierCode: String,
        liat: Long = System.currentTimeMillis() / 1000L,
        account: String = "0912345678"
    ): CarrierAccount {
        val creds = SessionCredentials(
            account = account,
            payload = SessionPayload(
                carrierCode = carrierCode,
                ssMe = "ssme",
                liat = liat
            ),
            rawPayloadJson = "{}"
        )
        return CarrierAccount(
            id = AccountId.from(carrierCode),
            credentials = creds,
            autoSyncBaselineDate = "20261201"
        )
    }

    @Test
    fun `snapshot is Unauthenticated when no primary account exists`() = runBlocking {
        val useCase = GetCarrierWidgetSnapshotUseCase(
            accountRepository = FakeAccountRepository(initialPrimary = null),
            barcodeEncoder = Code39Encoder.Default
        )

        assertEquals(CarrierWidgetSnapshot.Unauthenticated, useCase())
    }

    @Test
    fun `snapshot strictly follows primary account regardless of active account`() = runBlocking {
        val primary = createAccount(carrierCode = " /8j722kt ")
        val activeWork = createAccount(carrierCode = "/WORK999", account = "0987654321")
        val useCase = GetCarrierWidgetSnapshotUseCase(
            accountRepository = FakeAccountRepository(initialPrimary = primary, initialActive = activeWork),
            barcodeEncoder = Code39Encoder.Default
        )

        assertEquals(CarrierWidgetSnapshot.Ready("/8J722KT"), useCase())
    }

    @Test
    fun `snapshot remains Ready even when primary account session is expired`() = runBlocking {
        val expiredPrimary = createAccount(carrierCode = "/8J722KT", liat = 1_000L)
        assertTrue(expiredPrimary.credentials.isExpired)

        val useCase = GetCarrierWidgetSnapshotUseCase(
            accountRepository = FakeAccountRepository(initialPrimary = expiredPrimary),
            barcodeEncoder = Code39Encoder.Default
        )

        assertEquals(CarrierWidgetSnapshot.Ready("/8J722KT"), useCase())
    }

    @Test
    fun `snapshot is Unauthenticated when barcode contains invalid Code39 characters`() = runBlocking {
        val useCase = GetCarrierWidgetSnapshotUseCase(
            accountRepository = FakeAccountRepository(createAccount(carrierCode = "中文無效條碼")),
            barcodeEncoder = Code39Encoder.Default
        )

        assertEquals(CarrierWidgetSnapshot.Unauthenticated, useCase())
    }

    @Test
    fun `layout spec classifies 4x1 compact wide and hides header row`() {
        val spec = WidgetLayoutSpec.from(DpSize(320.dp, 86.dp))

        assertEquals(WidgetSizeTier.COMPACT_WIDE, spec.tier)
        assertFalse(spec.showHeaderRow)
        assertTrue(spec.useCompactFooter)
        assertTrue(spec.barcodeHeight in 38.dp..54.dp)
    }

    @Test
    fun `layout spec classifies 3x2 narrow and hides brand badge`() {
        val spec = WidgetLayoutSpec.from(DpSize(216.dp, 156.dp))

        assertEquals(WidgetSizeTier.NARROW, spec.tier)
        assertTrue(spec.showHeaderRow)
        assertFalse(spec.showBrandBadge)
        assertFalse(spec.useCompactFooter)
    }

    @Test
    fun `layout spec classifies 4x2 standard with full header and proportional barcode`() {
        val spec = WidgetLayoutSpec.from(DpSize(320.dp, 156.dp))

        assertEquals(WidgetSizeTier.STANDARD, spec.tier)
        assertTrue(spec.showHeaderRow)
        assertTrue(spec.showBrandBadge)
        assertFalse(spec.useCompactFooter)
        assertTrue(spec.barcodeHeight in 60.dp..82.dp)
        assertTrue(spec.headerToBarcodeGap in 8.dp..13.dp)
        assertTrue(spec.barcodeToFooterGap in 8.dp..13.dp)
    }

    @Test
    fun `layout spec handles real OneUI 4x2 grid size without loose vertical stretching`() {
        val spec = WidgetLayoutSpec.from(DpSize(254.dp, 177.dp))

        assertEquals(WidgetSizeTier.STANDARD, spec.tier)
        assertTrue(spec.barcodeHeight in 60.dp..82.dp)
        assertTrue(spec.headerToBarcodeGap <= 13.dp)
        assertTrue(spec.barcodeToFooterGap <= 13.dp)
    }

    @Test
    fun `layout spec classifies 4x3 expanded and caps barcode height`() {
        val spec = WidgetLayoutSpec.from(DpSize(320.dp, 280.dp))

        assertEquals(WidgetSizeTier.EXPANDED, spec.tier)
        assertTrue(spec.showHeaderRow)
        assertTrue(spec.showBrandBadge)
        assertEquals(96.dp, spec.barcodeHeight)
    }
}
