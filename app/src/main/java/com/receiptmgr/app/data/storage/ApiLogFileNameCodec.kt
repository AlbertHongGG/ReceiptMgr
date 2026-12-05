package com.receiptmgr.app.data.storage

import com.receiptmgr.app.domain.model.log.ApiCategoryType
import com.receiptmgr.app.domain.model.log.ApiLogModel
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * API 日誌檔名編解碼純函式物件。
 * 使用執行緒安全且不可變的 [DateTimeFormatter]，避免在大量檔案解析時反覆配置 SimpleDateFormat。
 */
object ApiLogFileNameCodec {

    private val zoneId: ZoneId get() = ZoneId.systemDefault()

    private val fileDateFormatter = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
    private val fileTimeFormatter = DateTimeFormatter.ofPattern("HHmmss", Locale.US)
    private val fileKeyFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.US)
    private val displayFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val isoMillisFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

    fun createFileName(
        instant: Instant,
        category: ApiCategoryType,
        status: Int,
        durationMs: Long,
        randomSuffix: Int
    ): String {
        val localDateTime = LocalDateTime.ofInstant(instant, zoneId)
        val datePart = fileDateFormatter.format(localDateTime)
        val timePart = fileTimeFormatter.format(localDateTime)
        return "${datePart}_${timePart}_${category.id}_${status}_${durationMs}_${randomSuffix}.json"
    }

    fun formatIsoTimestamp(instant: Instant): String {
        return isoMillisFormatter.format(LocalDateTime.ofInstant(instant, zoneId))
    }

    fun formatDisplayTime(instant: Instant): String {
        return displayFormatter.format(LocalDateTime.ofInstant(instant, zoneId))
    }

    fun extractCategoryId(fileName: String): String? {
        val parts = fileName.removeSuffix(".json").split("_")
        if (parts.size < 6) return parts.getOrNull(2)
        return parts.subList(2, parts.size - 3).joinToString("_")
    }

    fun parseMetadata(file: File): ApiLogModel? {
        return runCatching {
            val parts = file.name.removeSuffix(".json").split("_")
            val parsedInstant = parseInstantFromParts(parts) ?: Instant.ofEpochMilli(file.lastModified())
            val categoryId = if (parts.size >= 6) {
                parts.subList(2, parts.size - 3).joinToString("_")
            } else {
                parts.getOrNull(2)
            }
            val category = ApiCategoryType.fromId(categoryId) ?: ApiCategoryType.AUTH
            val status = if (parts.size >= 6) {
                parts[parts.size - 3].toIntOrNull() ?: 200
            } else {
                parts.getOrNull(3)?.toIntOrNull() ?: 200
            }
            val durationMs = if (parts.size >= 6) {
                parts[parts.size - 2].toLongOrNull() ?: 0L
            } else {
                parts.getOrNull(4)?.toLongOrNull() ?: 0L
            }

            ApiLogModel(
                id = file.name,
                file = file,
                title = category.displayName,
                endpoint = if (category == ApiCategoryType.AUTH) "POST /mid/v1/login" else category.displayName,
                method = "POST",
                status = status,
                durationMs = durationMs,
                displayTime = formatDisplayTime(parsedInstant),
                timestamp = parsedInstant.toEpochMilli(),
                category = category,
                isSuccess = status in 200..299
            )
        }.getOrNull()
    }

    private fun parseInstantFromParts(parts: List<String>): Instant? {
        if (parts.size < 2) return null
        val dateStr = parts[0]
        val timeStr = parts[1]
        if (dateStr.length != 8 || timeStr.length < 6) return null
        return runCatching {
            val localDateTime = LocalDateTime.parse("${dateStr}_${timeStr.take(6)}", fileKeyFormatter)
            localDateTime.atZone(zoneId).toInstant()
        }.getOrNull()
    }
}
