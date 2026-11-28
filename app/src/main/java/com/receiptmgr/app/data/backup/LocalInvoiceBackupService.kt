package com.receiptmgr.app.data.backup

import android.content.Context
import com.receiptmgr.app.domain.model.invoice.InvoiceDetail
import com.receiptmgr.app.domain.service.InvoiceBackupService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Serializable
data class BackedUpLineItemDto(
    val rowNum: Int,
    val description: String,
    val quantity: String,
    val unitPrice: String,
    val amount: Long
)

@Serializable
data class BackedUpInvoiceDto(
    val invNum: String,
    val invPeriod: String,
    val sellerName: String,
    val sellerBan: String,
    val sellerAddress: String,
    val amount: Long,
    val invDate: String,
    val invoiceTime: String,
    val cardNo: String,
    val items: List<BackedUpLineItemDto>
)

@Serializable
data class DailyBackupSnapshotDto(
    val schemaVersion: Int = 1,
    val backupDate: String,
    val updatedAtEpochMillis: Long,
    val invoices: List<BackedUpInvoiceDto>
)

/**
 * App 私有目錄本地 JSON 快照備份服務實作。
 *
 * 設計重點：
 * 1. 發票表頭與明細已先落盤於 SQLite，此服務額外於 App 私有目錄產出每日結構化 JSON 快照，
 *    為日後「匯入 / 匯出備份檔」功能提供穩定且與 DB 解耦的檔案格式。
 * 2. 同日多次觸發會依 invNum 合併去重，不覆蓋當日較早備份的發票。
 * 3. 自動輪替保留最近 30 份每日快照，防止佔用過多空間。
 */
class LocalInvoiceBackupService(
    private val context: Context,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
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

            // 合併當日既有快照（依 invNum 去重，以最新資料為主）
            val mergedByInvNum = LinkedHashMap<String, BackedUpInvoiceDto>()
            if (targetFile.exists()) {
                runCatching {
                    val existing = json.decodeFromString<DailyBackupSnapshotDto>(targetFile.readText())
                    existing.invoices.forEach { mergedByInvNum[it.invNum] = it }
                }
            }

            invoices.forEach { detail ->
                mergedByInvNum[detail.invNum] = detail.toBackupDto()
            }

            val snapshot = DailyBackupSnapshotDto(
                backupDate = todayStr,
                updatedAtEpochMillis = clock.millis(),
                invoices = mergedByInvNum.values.toList()
            )

            // 原子寫入（先寫暫存檔再 rename，避免寫到一半斷電損壞檔案）
            val tempFile = File(backupDir, "backup_$todayStr.json.tmp")
            tempFile.writeText(json.encodeToString(snapshot))
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeText(tempFile.readText())
                tempFile.delete()
            }

            pruneOldSnapshots(backupDir)
            targetFile.absolutePath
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

    private fun InvoiceDetail.toBackupDto(): BackedUpInvoiceDto {
        return BackedUpInvoiceDto(
            invNum = invNum,
            invPeriod = invPeriod,
            sellerName = sellerName,
            sellerBan = sellerBan,
            sellerAddress = sellerAddress,
            amount = amount.toLong(),
            invDate = invDate,
            invoiceTime = invoiceTime,
            cardNo = cardNo,
            items = items.map { item ->
                BackedUpLineItemDto(
                    rowNum = item.rowNum,
                    description = item.description,
                    quantity = item.quantity,
                    unitPrice = item.unitPrice,
                    amount = item.amount.toLong()
                )
            }
        )
    }
}
