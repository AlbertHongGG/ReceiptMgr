package com.receiptmgr.app.data.backup

import android.content.Context
import com.receiptmgr.app.data.storage.InvoiceLocalDataSource
import com.receiptmgr.app.domain.backup.BackupArchiveCodec
import com.receiptmgr.app.domain.model.backup.AccountInvoiceDetail
import com.receiptmgr.app.domain.model.backup.BackupAccountMeta
import com.receiptmgr.app.domain.model.backup.BackupExportSummary
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.BackupImportSummary
import com.receiptmgr.app.domain.model.backup.BackupInvoiceEntry
import com.receiptmgr.app.domain.model.backup.InvoiceBackupArchive
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.repository.AccountRepository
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
 * 多帳號統一發票備份服務實作（Canonical Schema v2）。
 */
class DefaultInvoiceBackupService(
    private val context: Context,
    private val invoiceLocalDataSource: InvoiceLocalDataSource,
    private val accountRepository: AccountRepository,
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

    override suspend fun backupInvoices(invoices: List<AccountInvoiceDetail>): Result<String> =
        withContext(Dispatchers.IO) {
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

                invoices.forEach { item ->
                    mergedByInvNum[item.detail.invNum] = item.toBackupEntry()
                }

                val mergedList = mergedByInvNum.values.toList()
                val archive = InvoiceBackupArchive(
                    schemaVersion = InvoiceBackupArchive.CURRENT_SCHEMA_VERSION,
                    appVersion = appVersionProvider(),
                    exportedAtEpochMillis = clock.millis(),
                    accounts = collectAccountMetas(),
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
                    accounts = collectAccountMetas(),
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
                exportRecordRepository.reload()
                invoiceRepository.clearCache()
                summary
            }
        }

    private suspend fun collectAccountMetas(): List<BackupAccountMeta> {
        return accountRepository.getState().accounts.map { acc ->
            BackupAccountMeta(
                accountId = acc.id.value,
                alias = acc.alias,
                barcode = acc.barcode
            )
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

    private fun AccountInvoiceDetail.toBackupEntry(): BackupInvoiceEntry {
        return BackupInvoiceEntry(
            accountId = accountId.value,
            invNum = detail.invNum,
            invPeriod = detail.invPeriod,
            sellerName = detail.sellerName,
            sellerBan = detail.sellerBan,
            sellerAddress = detail.sellerAddress,
            buyerBan = detail.buyerBan,
            amount = detail.amount,
            invDate = detail.invDate,
            invoiceTime = detail.invoiceTime,
            cardNo = detail.cardNo,
            hasDetail = true,
            items = detail.items
        )
    }
}
