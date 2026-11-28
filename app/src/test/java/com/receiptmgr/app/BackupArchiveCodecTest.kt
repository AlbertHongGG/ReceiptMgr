package com.receiptmgr.app

import com.receiptmgr.app.domain.backup.BackupArchiveCodec
import com.receiptmgr.app.domain.model.backup.BackupExportRecord
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.invoice.InvoiceLineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupArchiveCodecTest {

    @Test
    fun testRoundTripEncodeAndDecode() {
        val archive = InvoiceBackupArchive(
            schemaVersion = 1,
            appVersion = "1.0.0",
            exportedAtEpochMillis = 1764321600000L,
            invoiceCount = 1,
            invoices = listOf(
                BackupInvoiceEntry(
                    invNum = "ab12345678",
                    invPeriod = "11512",
                    sellerName = "統一超商",
                    amount = 85,
                    invDate = "2026-11-28",
                    invoiceTime = "14:00:00",
                    hasDetail = true,
                    items = listOf(InvoiceLineItem(1, "拿鐵", "1", "85", 85)),
                    exportRecords = listOf(BackupExportRecord("EQUITY_TRACKER", 1764321600000L))
                )
            )
        )

        val encoded = BackupArchiveCodec.encode(archive)
        val decoded = BackupArchiveCodec.decodeAndValidate(encoded).getOrThrow()

        assertEquals(1, decoded.invoiceCount)
        assertEquals("AB12345678", decoded.invoices.first().invNum)
        assertEquals(1, decoded.invoices.first().items.size)
        assertEquals(1, decoded.invoices.first().exportRecords.size)
    }

    @Test
    fun testDuplicateInvNumInArchivePrefersDetailedAndUnionsExports() {
        val archive = InvoiceBackupArchive(
            schemaVersion = 1,
            exportedAtEpochMillis = 1000L,
            invoiceCount = 2,
            invoices = listOf(
                BackupInvoiceEntry(
                    invNum = "AB12345678",
                    invPeriod = "11512",
                    sellerName = "超商",
                    amount = 100,
                    invDate = "2026-11-28",
                    hasDetail = false,
                    exportRecords = listOf(BackupExportRecord("EQUITY_TRACKER", 1000L))
                ),
                BackupInvoiceEntry(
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
    fun testRejectsUnsupportedSchemaVersionAndCorruptJson() {
        val unsupported = """{"schemaVersion":99,"exportedAtEpochMillis":1,"invoiceCount":0,"invoices":[]}"""
        assertTrue(BackupArchiveCodec.decodeAndValidate(unsupported).isFailure)
        assertTrue(BackupArchiveCodec.decodeAndValidate("{invalid json").isFailure)
        assertTrue(BackupArchiveCodec.decodeAndValidate("   ").isFailure)
    }
}
