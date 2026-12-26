package com.receiptmgr.app

import com.receiptmgr.app.domain.backup.BackupArchiveCodec
import com.receiptmgr.app.domain.model.backup.BackupAccountMeta
import com.receiptmgr.app.domain.model.backup.BackupExportRecord
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveCodecTest {

    @Test
    fun testRoundTripEncodeAndDecodeSchemaV2() {
        val archive = InvoiceBackupArchive(
            schemaVersion = InvoiceBackupArchive.CURRENT_SCHEMA_VERSION,
            appVersion = "1.0.0",
            exportedAtEpochMillis = 1764321600000L,
            accounts = listOf(
                BackupAccountMeta("/8j722kt", "私人手機", "/8j722kt"),
                BackupAccountMeta("/WORK001", "公務機", "/WORK001")
            ),
            invoiceCount = 2,
            invoices = listOf(
                BackupInvoiceEntry(
                    accountId = "/8j722kt",
                    invNum = "ab12345678",
                    invPeriod = "11512",
                    sellerName = "統一超商",
                    amount = 85,
                    invDate = "2026-11-28",
                    invoiceTime = "14:00:00",
                    hasDetail = true,
                    items = listOf(InvoiceLineItem(1, "拿鐵", "1", "85", 85)),
                    exportRecords = listOf(BackupExportRecord("EQUITY_TRACKER", 1764321600000L))
                ),
                BackupInvoiceEntry(
                    accountId = "/work001",
                    invNum = "cd87654321",
                    invPeriod = "11512",
                    sellerName = "全家便利商店",
                    amount = 65,
                    invDate = "2026-11-29",
                    invoiceTime = "09:00:00",
                    hasDetail = false
                )
            )
        )

        val encoded = BackupArchiveCodec.encode(archive)
        val decoded = BackupArchiveCodec.decodeAndValidate(encoded).getOrThrow()

        assertEquals(2, decoded.schemaVersion)
        assertEquals(2, decoded.invoiceCount)
        assertEquals("/8J722KT", decoded.invoices[0].accountId)
        assertEquals("AB12345678", decoded.invoices[0].invNum)
        assertEquals("/WORK001", decoded.invoices[1].accountId)
        assertEquals(2, decoded.accounts.size)

        val preview = BackupArchiveCodec.buildImportPreview(decoded)
        assertEquals(2, preview.accountCount)
        assertEquals(2, preview.totalInvoices)
        assertEquals(1, preview.detailedInvoices)
    }

    @Test
    fun testDuplicateInvNumInArchivePrefersDetailedAndUnionsExports() {
        val archive = InvoiceBackupArchive(
            schemaVersion = 2,
            exportedAtEpochMillis = 1000L,
            invoiceCount = 2,
            invoices = listOf(
                BackupInvoiceEntry(
                    accountId = "/8J722KT",
                    invNum = "AB12345678",
                    invPeriod = "11512",
                    sellerName = "超商",
                    amount = 100,
                    invDate = "2026-11-28",
                    hasDetail = false,
                    exportRecords = listOf(BackupExportRecord("EQUITY_TRACKER", 1000L))
                ),
                BackupInvoiceEntry(
                    accountId = "/8J722KT",
                    invNum = "ab12345678",
                    invPeriod = "11512",
                    sellerName = "超商",
                    amount = 100,
                    invDate = "2026-11-28",
                    hasDetail = true,
                    items = listOf(InvoiceLineItem(1, "便當", "1", "100", 100))
                )
            )
        )

        val encoded = BackupArchiveCodec.encode(archive)
        val decoded = BackupArchiveCodec.decodeAndValidate(encoded).getOrThrow()

        assertEquals(1, decoded.invoices.size)
        val entry = decoded.invoices.first()
        assertTrue(entry.hasDetail)
        assertEquals(1, entry.items.size)
        assertEquals(1, entry.exportRecords.size)
    }

    @Test
    fun testRejectsLegacyV1UnsupportedVersionAndCorruptJson() {
        val legacyV1 = """{"schemaVersion":1,"exportedAtEpochMillis":1,"invoiceCount":1,"invoices":[{"invNum":"AB12345678","invPeriod":"11512","sellerName":"超商","amount":100,"invDate":"2026-11-28"}]}"""
        val unsupported = """{"schemaVersion":99,"exportedAtEpochMillis":1,"invoiceCount":0,"invoices":[]}"""
        assertTrue(BackupArchiveCodec.decodeAndValidate(legacyV1).isFailure)
        assertTrue(BackupArchiveCodec.decodeAndValidate(unsupported).isFailure)
        assertTrue(BackupArchiveCodec.decodeAndValidate("{invalid json").isFailure)
        assertTrue(BackupArchiveCodec.decodeAndValidate("   ").isFailure)
    }
}
