package com.receiptmgr.app

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.receiptmgr.app.data.storage.SessionDataSource
import com.receiptmgr.app.domain.barcode.code39.Code39Encoder
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.SessionPayload
import com.receiptmgr.app.domain.widget.CarrierWidgetSnapshot
import com.receiptmgr.app.domain.widget.GetCarrierWidgetSnapshotUseCase
import com.receiptmgr.app.presentation.widget.layout.WidgetLayoutSpec
import com.receiptmgr.app.presentation.widget.layout.WidgetSizeTier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierWidgetDomainAndLayoutTest {

    private class FakeSessionDataSource(
        private var currentSession: SessionCredentials? = null
    ) : SessionDataSource {
        override suspend fun saveSession(session: SessionCredentials) {
            currentSession = session
        }

        override suspend fun getSession(): SessionCredentials? = currentSession

        override suspend fun clearSession() {
            currentSession = null
        }
    }

    private fun createSession(
        carrierCode: String,
        liat: Long = System.currentTimeMillis() / 1000L,
        account: String = "0912345678"
    ): SessionCredentials {
        return SessionCredentials(
            account = account,
            payload = SessionPayload(
                carrierCode = carrierCode,
                liat = liat
            ),
            rawPayloadJson = "{}"
        )
    }

    @Test
    fun `snapshot is Unauthenticated when session is absent`() = runBlocking {
        val useCase = GetCarrierWidgetSnapshotUseCase(
            sessionDataSource = FakeSessionDataSource(null),
            barcodeEncoder = Code39Encoder.Default
        )

        val snapshot = useCase()

        assertEquals(CarrierWidgetSnapshot.Unauthenticated, snapshot)
    }

    @Test
    fun `snapshot is Ready and uppercase when carrier code is valid`() = runBlocking {
        val useCase = GetCarrierWidgetSnapshotUseCase(
            sessionDataSource = FakeSessionDataSource(createSession(carrierCode = " /8j722kt ")),
            barcodeEncoder = Code39Encoder.Default
        )

        val snapshot = useCase()

        assertEquals(CarrierWidgetSnapshot.Ready("/8J722KT"), snapshot)
    }

    @Test
    fun `snapshot remains Ready even when session is expired`() = runBlocking {
        val expiredSession = createSession(
            carrierCode = "/8J722KT",
            liat = 1_000L // 1970 年，已遠超過 180 天有效期
        )
        assertTrue(expiredSession.isExpired)

        val useCase = GetCarrierWidgetSnapshotUseCase(
            sessionDataSource = FakeSessionDataSource(expiredSession),
            barcodeEncoder = Code39Encoder.Default
        )

        val snapshot = useCase()

        assertEquals(CarrierWidgetSnapshot.Ready("/8J722KT"), snapshot)
    }

    @Test
    fun `snapshot is Unauthenticated when barcode contains invalid Code39 characters`() = runBlocking {
        val useCase = GetCarrierWidgetSnapshotUseCase(
            sessionDataSource = FakeSessionDataSource(createSession(carrierCode = "中文無效條碼")),
            barcodeEncoder = Code39Encoder.Default
        )

        val snapshot = useCase()

        assertEquals(CarrierWidgetSnapshot.Unauthenticated, snapshot)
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
