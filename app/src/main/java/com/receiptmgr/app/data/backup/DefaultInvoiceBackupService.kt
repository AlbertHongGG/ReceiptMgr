package com.receiptmgr.app.data.backup

import android.content.Context
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.backup.BackupArchiveCodec
import com.receiptmgr.app.domain.model.backup.BackupExportSummary
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.repository.ExportRecordRepository
import com.receiptmgr.app.domain.repository.InvoiceRepository
import com.receiptmgr.app.domain.service.InvoiceBackupService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * 統一發票備份服務實作（取代舊 LocalInvoiceBackupService，全面統一使用 Canonical Schema v1）。
 *
 * 職責：
 * 1. 每日自動同步私有快照（App 內部目錄，保留最近 30 份）。
 * 2. 完整發票庫 JSON 匯出（含全部表頭、品項與匯出紀錄，排除敏感登入憑證）。
 * 3. 匯入檔案驗證預覽與 ACID 無損合併還原，還原後同步刷新記憶體快取與匯出紀錄流。
 */
class DefaultInvoiceBackupService(
    private val context: Context,
    private val invoiceLocalDataSource: InvoiceLocalDataSource,
    private val exportRecordRepository: ExportRecordRepository,
    private val invoiceRepository: InvoiceRepository,
    private val appVersionProvider: () -> String,
    private val clock: Clock = Clock.systemDefaultZone()
) : InvoiceBackupService {

    companion object {
        private const val BACKUP_DIR_PATH = "backups/invoices"
        private const val MAX_RETAINED_SNAPSHOTS = 30
        private val FILE_DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE
    }

    override suspend fun backupInvoices(invoices: List<InvoiceDetail>): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val backupDir = File(context.filesDir, BACKUP_DIR_PATH)
            if (!backupDir.exists()) {
                backupDir.mkdirs()
            }

            val todayStr = LocalDate.now(clock).format(FILE_DATE_FORMAT)
            val targetFile = File(backupDir, "backup_$todayStr.json")

            val mergedByInvNum = LinkedHashMap<String, BackupInvoiceEntry>()
            if (targetFile.exists()) {
                runCatching {
                    BackupArchiveCodec.decodeAndValidate(targetFile.readText()).getOrNull()
                        ?.invoices
                        ?.forEach { mergedByInvNum[it.invNum] = it }
                }
            }

            invoices.forEach { detail ->
                mergedByInvNum[detail.invNum] = detail.toBackupEntry()
            }

            val mergedList = mergedByInvNum.values.toList()
            val archive = InvoiceBackupArchive(
                schemaVersion = InvoiceBackupArchive.CURRENT_SCHEMA_VERSION,
                appVersion = appVersionProvider(),
                exportedAtEpochMillis = clock.millis(),
                invoiceCount = mergedList.size,
                invoices = mergedList
            )

            val tempFile = File(backupDir, "backup_$todayStr.json.tmp")
            tempFile.writeText(BackupArchiveCodec.encode(archive))
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeText(tempFile.readText())
                tempFile.delete()
            }

            pruneOldSnapshots(backupDir)
            targetFile.absolutePath
        }
    }

    override suspend fun getLocalBackupStats(): LocalBackupStats {
        return invoiceLocalDataSource.getLocalBackupStats()
    }

    override suspend fun exportAllToStream(outputStream: OutputStream): Result<BackupExportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val entries = invoiceLocalDataSource.getAllInvoicesForBackup()
                val archive = InvoiceBackupArchive(
                    schemaVersion = InvoiceBackupArchive.CURRENT_SCHEMA_VERSION,
                    appVersion = appVersionProvider(),
                    exportedAtEpochMillis = clock.millis(),
                    invoiceCount = entries.size,
                    invoices = entries
                )
                val encoded = BackupArchiveCodec.encode(archive)
                outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(encoded)
                }
                BackupExportSummary(
                    exportedInvoices = entries.size,
                    detailedInvoices = entries.count { it.hasDetail }
                )
            }
        }

    override suspend fun previewImportFromStream(inputStream: InputStream): Result<BackupImportPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawJson = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val archive = BackupArchiveCodec.decodeAndValidate(rawJson).getOrThrow()
                BackupArchiveCodec.buildImportPreview(archive)
            }
        }

    override suspend fun importArchive(archive: InvoiceBackupArchive): Result<BackupImportSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val summary = invoiceLocalDataSource.importBackupEntries(archive.invoices)
                // 還原後同步刷新記憶體狀態與發票期別快取
                exportRecordRepository.reload()
                invoiceRepository.clearCache()
                summary
            }
        }

    private fun pruneOldSnapshots(backupDir: File) {
        val snapshotFiles = backupDir.listFiles { file ->
            file.isFile && file.name.startsWith("backup_") && file.name.endsWith(".json")
        }?.sortedByDescending { it.name } ?: return

        if (snapshotFiles.size > MAX_RETAINED_SNAPSHOTS) {
            snapshotFiles.drop(MAX_RETAINED_SNAPSHOTS).forEach { it.delete() }
        }
    }

    private fun InvoiceDetail.toBackupEntry(): BackupInvoiceEntry {
        return BackupInvoiceEntry(
            invNum = invNum,
            invPeriod = invPeriod,
            sellerName = sellerName,
            sellerBan = sellerBan,
            sellerAddress = sellerAddress,
            buyerBan = buyerBan,
            amount = amount,
            invDate = invDate,
            invoiceTime = invoiceTime,
            cardNo = cardNo,
            hasDetail = true,
            items = items
        )
    }
}
