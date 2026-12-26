package com.receiptmgr.app.domain.backup

import com.receiptmgr.app.domain.model.backup.BackupAccountMeta
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.invoice.BillingPeriod
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 多帳號備份檔案編解碼與嚴格驗證器 (Pure JVM Domain Codec, Schema v2)。
 *
 * 核心保證：
 * 1. 嚴格版本校驗：僅接受 Schema v2，拒絕舊版 v1 或未來未知格式。
 * 2. 歸屬強制性：每筆發票必含合法 accountId（大寫正規化），拒絕無歸屬髒資料。
 * 3. 同檔去重：重複發票優先保留具完整明細者並聯集外部匯出紀錄。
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
            return Result.failure(IllegalArgumentException("無法解析備份檔案，請確認是否為 ReceiptMgr v2 匯出的 JSON"))
        }

        if (parsed.schemaVersion != InvoiceBackupArchive.CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                IllegalArgumentException(
                    "不支援的備份格式版本：v${parsed.schemaVersion}（僅支援 v${InvoiceBackupArchive.CURRENT_SCHEMA_VERSION}）"
                )
            )
        }

        val deduped = LinkedHashMap<String, BackupInvoiceEntry>()
        for (rawEntry in parsed.invoices) {
            val cleanAccountId = rawEntry.accountId.trim().uppercase()
            val cleanInvNum = rawEntry.invNum.trim().uppercase()
            val cleanDate = rawEntry.invDate.trim()
            if (cleanAccountId.isBlank() || cleanInvNum.isBlank() || cleanDate.isBlank()) {
                continue
            }

            val normalized = rawEntry.copy(
                accountId = cleanAccountId,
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

        val cleanAccounts = parsed.accounts
            .mapNotNull { meta ->
                val cleanId = meta.accountId.trim().uppercase()
                if (cleanId.isBlank()) null else BackupAccountMeta(
                    accountId = cleanId,
                    alias = meta.alias.trim(),
                    barcode = meta.barcode.trim().uppercase().ifBlank { cleanId }
                )
            }
            .distinctBy { it.accountId }

        return Result.success(
            parsed.copy(
                accounts = cleanAccounts,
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

        val accountCount = archive.invoices
            .map { it.accountId.trim().uppercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .size

        return BackupImportPreview(
            archive = archive,
            accountCount = accountCount,
            totalInvoices = archive.invoices.size,
            detailedInvoices = archive.invoices.count { it.hasDetail },
            startPeriodLabel = periods.firstOrNull()?.displayTitle,
            endPeriodLabel = periods.lastOrNull()?.displayTitle
        )
    }
}
