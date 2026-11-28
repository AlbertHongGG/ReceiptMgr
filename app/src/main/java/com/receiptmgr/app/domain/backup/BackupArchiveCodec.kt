package com.receiptmgr.app.domain.backup

import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 備份檔案編解碼與嚴格驗證器 (Pure JVM Domain Codec)。
 *
 * 核心保證：
 * 1. 版本防呆：明確檢查 schemaVersion，拒絕未來不相容格式。
 * 2. 內容清理與去重：正規化 invNum，若檔案內重複出現同一張發票，優先保留具完整明細者並聯集匯出紀錄。
 * 3. 無效檔案攔截：拒絕空白、非 JSON 或缺少關鍵欄位之檔案，絕不汙染資料庫。
 */
object BackupArchiveCodec {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(archive: InvoiceBackupArchive): String {
        return json.encodeToString(archive)
    }

    fun decodeAndValidate(rawJson: String): Result<InvoiceBackupArchive> {
        if (rawJson.isBlank()) {
            return Result.failure(IllegalArgumentException("備份檔案內容為空"))
        }

        val parsed = runCatching {
            json.decodeFromString<InvoiceBackupArchive>(rawJson)
        }.getOrElse {
            return Result.failure(IllegalArgumentException("無法解析備份檔案，請確認是否為 ReceiptMgr 匯出的 JSON"))
        }

        if (parsed.schemaVersion <= 0 || parsed.schemaVersion > InvoiceBackupArchive.CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                IllegalArgumentException("不支援的備份格式版本：v${parsed.schemaVersion}")
            )
        }

        val deduped = LinkedHashMap<String, BackupInvoiceEntry>()
        for (rawEntry in parsed.invoices) {
            val cleanInvNum = rawEntry.invNum.trim().uppercase()
            val cleanDate = rawEntry.invDate.trim()
            if (cleanInvNum.isBlank() || cleanDate.isBlank()) {
                continue
            }

            val normalized = rawEntry.copy(
                invNum = cleanInvNum,
                invPeriod = rawEntry.invPeriod.trim(),
                sellerName = rawEntry.sellerName.trim(),
                invDate = cleanDate,
                hasDetail = rawEntry.hasDetail || rawEntry.items.isNotEmpty()
            )

            val existing = deduped[cleanInvNum]
            if (existing == null) {
                deduped[cleanInvNum] = normalized
            } else {
                // 同檔重複發票：優先保留有明細者，並聯集外部匯出紀錄
                val mergedExports = (existing.exportRecords + normalized.exportRecords)
                    .distinctBy { it.target }
                deduped[cleanInvNum] = when {
                    !existing.hasDetail && normalized.hasDetail -> normalized.copy(exportRecords = mergedExports)
                    else -> existing.copy(exportRecords = mergedExports)
                }
            }
        }

        val cleanList = deduped.values.toList()
        if (cleanList.isEmpty()) {
            return Result.failure(IllegalArgumentException("備份檔案中沒有有效的發票資料"))
        }

        return Result.success(
            parsed.copy(
                invoiceCount = cleanList.size,
                invoices = cleanList
            )
        )
    }

    fun buildImportPreview(archive: InvoiceBackupArchive): BackupImportPreview {
        val periods = archive.invoices
            .mapNotNull { runCatching { BillingPeriod.fromRocPeriodCode(it.invPeriod) }.getOrNull() }
            .distinct()
            .sorted()

        val periodRangeLabel = when {
            periods.isEmpty() -> "未指定期別"
            periods.size == 1 -> periods.first().displayTitle
            else -> "${periods.first().displayTitle} ～ ${periods.last().displayTitle}"
        }

        return BackupImportPreview(
            archive = archive,
            totalInvoices = archive.invoices.size,
            detailedInvoices = archive.invoices.count { it.hasDetail },
            periodRangeLabel = periodRangeLabel
        )
    }
}
