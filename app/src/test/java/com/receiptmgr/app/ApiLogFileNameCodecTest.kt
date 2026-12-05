package com.receiptmgr.app.data.storage

import com.receiptmgr.app.domain.model.log.ApiCategoryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant

class ApiLogFileNameCodecTest {

    @Test
    fun `createFileName and parseMetadata round-trip accurately`() {
        val instant = Instant.parse("2026-12-05T10:15:30Z")
        val fileName = ApiLogFileNameCodec.createFileName(
            instant = instant,
            category = ApiCategoryType.INVOICE_DETAIL,
            status = 200,
            durationMs = 142L,
            randomSuffix = 654321
        )

        val tempDir = File(System.getProperty("java.io.tmpdir"), "codec_test_${System.nanoTime()}").apply {
            mkdirs()
            deleteOnExit()
        }
        val file = File(tempDir, fileName).apply {
            writeText("{}")
            deleteOnExit()
        }

        val parsed = ApiLogFileNameCodec.parseMetadata(file)
        assertNotNull(parsed)
        parsed!!
        assertEquals(fileName, parsed.id)
        assertEquals(ApiCategoryType.INVOICE_DETAIL, parsed.category)
        assertEquals(200, parsed.status)
        assertEquals(142L, parsed.durationMs)
        assertTrue(parsed.isSuccess)
        assertEquals(instant.toEpochMilli(), parsed.timestamp)
        assertEquals(ApiCategoryType.INVOICE_DETAIL.id, ApiLogFileNameCodec.extractCategoryId(fileName))
    }
}
