package com.receiptmgr.app.data.storage

import android.content.Context
import android.util.Log
import com.receiptmgr.app.domain.model.log.ApiCategoryType
import com.receiptmgr.app.domain.model.log.ApiLogModel
import com.receiptmgr.app.domain.model.log.ApiLogRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import kotlin.random.Random

/**
 * API 通訊稽核日誌管理器 (ApiLogManager)。
 *
 * 核心架構：
 * 1. 單一序列執行緒通道 (limitedParallelism(1))：保證磁碟讀寫與記憶體 StateFlow 更新嚴格依序，杜絕競態。
 * 2. 增量狀態更新 (O(1) / 記憶體過濾)：寫入與刪除後直接增量更新 logsFlow，徹底消滅 O(N²) 全目錄重掃。
 * 3. 容量上限自動修剪 (MAX_LOG_COUNT = 200)：自動淘汰最舊日誌檔，防止磁碟與記憶體無限膨脹。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ApiLogManager(
    context: Context,
    logDirectory: File? = null,
    externalScope: CoroutineScope? = null
) {

    companion object {
        private const val TAG = "ApiLogManager"
        private const val PREF_KEY_LOGGING_ENABLED = "pref_api_logging_enabled"
        private const val PREFS_NAME = "receipt_mgr_settings"
        const val MAX_LOG_COUNT = 200
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val logDir: File = (logDirectory ?: File(context.filesDir, "logs/api")).apply {
        if (!exists()) mkdirs()
    }

    private val logJson = Json {
        prettyPrint = true
        encodeDefaults = false
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    private val serialDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = externalScope ?: CoroutineScope(SupervisorJob() + serialDispatcher)

    private val _logsFlow = MutableStateFlow<List<ApiLogModel>>(emptyList())
    val logsFlow: StateFlow<List<ApiLogModel>> = _logsFlow.asStateFlow()

    init {
        reload()
    }

    fun isLoggingEnabled(): Boolean {
        return prefs.getBoolean(PREF_KEY_LOGGING_ENABLED, true)
    }

    fun setLoggingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(PREF_KEY_LOGGING_ENABLED, enabled).apply()
    }

    fun logApiInteraction(record: ApiLogRecord) {
        if (!isLoggingEnabled()) return

        scope.launch {
            try {
                val now = Instant.now()
                val randomSuffix = Random.nextInt(100000, 999999)
                val category = ApiCategoryType.fromEndpoint(record.endpoint)
                val fileName = ApiLogFileNameCodec.createFileName(
                    instant = now,
                    category = category,
                    status = record.status,
                    durationMs = record.durationMs,
                    randomSuffix = randomSuffix
                )
                val file = File(logDir, fileName)

                val recordToWrite = if (record.timestamp.isEmpty()) {
                    record.copy(
                        timestamp = ApiLogFileNameCodec.formatIsoTimestamp(now),
                        categoryId = category.id,
                        agentName = category.displayName
                    )
                } else {
                    record.copy(
                        categoryId = category.id,
                        agentName = category.displayName
                    )
                }

                file.writeText(logJson.encodeToString(recordToWrite))

                val newModel = ApiLogModel(
                    id = fileName,
                    file = file,
                    title = category.displayName,
                    endpoint = recordToWrite.endpoint.ifBlank { category.displayName },
                    method = recordToWrite.method,
                    status = recordToWrite.status,
                    durationMs = recordToWrite.durationMs,
                    displayTime = ApiLogFileNameCodec.formatDisplayTime(now),
                    timestamp = now.toEpochMilli(),
                    category = category,
                    isSuccess = recordToWrite.isSuccess
                )

                val updated = buildList(capacity = minOf(_logsFlow.value.size + 1, MAX_LOG_COUNT)) {
                    add(newModel)
                    addAll(_logsFlow.value)
                }

                if (updated.size > MAX_LOG_COUNT) {
                    val kept = updated.take(MAX_LOG_COUNT)
                    updated.drop(MAX_LOG_COUNT).forEach { evicted ->
                        runCatching { if (evicted.file.exists()) evicted.file.delete() }
                    }
                    _logsFlow.value = kept
                } else {
                    _logsFlow.value = updated
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write API log: ${e.message}", e)
            }
        }
    }

    fun reload() {
        scope.launch {
            val allEntries = loadAllEntries()
            if (allEntries.size > MAX_LOG_COUNT) {
                val kept = allEntries.take(MAX_LOG_COUNT)
                allEntries.drop(MAX_LOG_COUNT).forEach { evicted ->
                    runCatching { if (evicted.file.exists()) evicted.file.delete() }
                }
                _logsFlow.value = kept
            } else {
                _logsFlow.value = allEntries
            }
        }
    }

    private fun loadAllEntries(): List<ApiLogModel> {
        val files = logDir.listFiles { f -> f.extension == "json" } ?: return emptyList()
        return files.mapNotNull { file ->
            ApiLogFileNameCodec.parseMetadata(file)
        }.sortedByDescending { it.timestampMillis }
    }

    /**
     * 清空指定分類之日誌（若傳入 null 或 ALL 則清空全部）
     */
    fun clearLogsByCategory(category: ApiCategoryType?) {
        if (category == null || category == ApiCategoryType.ALL) {
            clearAllLogs()
            return
        }

        scope.launch {
            try {
                val files = logDir.listFiles { f -> f.extension == "json" } ?: emptyArray()
                for (file in files) {
                    val categoryId = ApiLogFileNameCodec.extractCategoryId(file.name)
                    if (categoryId != null && categoryId.equals(category.id, ignoreCase = true)) {
                        file.delete()
                    }
                }
                _logsFlow.value = _logsFlow.value.filterNot { it.category == category }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear logs for category $category: ${e.message}", e)
            }
        }
    }

    /**
     * 刪除單一檔案（用於拖曳至垃圾桶）
     */
    fun clearLog(file: File) {
        scope.launch {
            try {
                if (file.exists()) {
                    file.delete()
                }
                _logsFlow.value = _logsFlow.value.filterNot { it.id == file.name }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete log file: ${file.name}", e)
            }
        }
    }

    /**
     * 清空全部日誌
     */
    fun clearAllLogs() {
        scope.launch {
            try {
                logDir.listFiles()?.forEach { it.delete() }
                _logsFlow.value = emptyList()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear all API logs: ${e.message}", e)
            }
        }
    }
}
