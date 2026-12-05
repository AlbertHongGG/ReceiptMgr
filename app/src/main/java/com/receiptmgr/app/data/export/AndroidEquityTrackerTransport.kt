package com.receiptmgr.app.data.export

import android.content.Context
import android.net.Uri
import android.os.Bundle
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportItemResult
import com.receiptmgr.app.domain.model.integration.equitytracker.BatchExportResult
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerProtocol
import com.receiptmgr.app.domain.model.integration.equitytracker.EquityTrackerReceiptPayloadDto
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportItemOutcome
import com.receiptmgr.app.domain.model.integration.equitytracker.ExportMode
import com.receiptmgr.app.domain.service.ReceiptTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray

/**
 * 透過 Android ContentProvider.call() 與 EquityTracker 進行無頭批次 IPC 通訊 (Protocol v4)。
 *
 * 優勢：
 * 1. 完全符合 Android 10–15 背景執行規範（無須啟動 Activity，不受 BAL 限制）。
 * 2. 支援單次批次傳輸與逐筆同步回執 (IMPORTED / ALREADY_EXISTS / FAILED)。
 * 3. 受 signature 級別自訂權限保護，確保跨 App 通訊安全。
 */
class AndroidEquityTrackerTransport(
    private val context: Context,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
) : ReceiptTransport {

    companion object {
        const val TARGET_AUTHORITY = "com.jasonhong.equitytracker.receipt.import"
        const val METHOD_IMPORT_BATCH = "import_receipts_batch"
        const val PROTOCOL_VERSION = EquityTrackerProtocol.SCHEMA_VERSION

        private const val KEY_SCHEMA_VERSION = "schema_version"
        private const val KEY_PAYLOADS_JSON = "payloads_json"
        private const val KEY_IMPORT_MODE = "import_mode"
        private const val KEY_SOURCE_APP = "source_app"
        private const val KEY_STATUS = "status"
        private const val KEY_ERROR_MESSAGE = "error_message"
        private const val KEY_RESULTS_JSON = "results_json"
        private const val STATUS_OK = "OK"
    }

    override suspend fun sendBatch(
        payloads: List<EquityTrackerReceiptPayloadDto>,
        exportMode: ExportMode
    ): BatchExportResult = withContext(Dispatchers.IO) {
        if (payloads.isEmpty()) {
            return@withContext BatchExportResult(items = emptyList())
        }

        val providerUri = Uri.parse("content://$TARGET_AUTHORITY")
        val extras = Bundle().apply {
            putInt(KEY_SCHEMA_VERSION, PROTOCOL_VERSION)
            putString(KEY_PAYLOADS_JSON, json.encodeToString(payloads))
            putString(KEY_IMPORT_MODE, exportMode.name)
            putString(KEY_SOURCE_APP, context.packageName)
        }

        val response = try {
            context.contentResolver.call(providerUri, METHOD_IMPORT_BATCH, null, extras)
        } catch (e: SecurityException) {
            return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = "跨 App 匯入權限驗證失敗，請確認兩支 App 使用相同簽章"
            )
        } catch (e: IllegalArgumentException) {
            return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = "尚未安裝 EquityTracker 或記帳軟體版本過舊"
            )
        } catch (e: Exception) {
            return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = "呼叫 EquityTracker 失敗：${e.message ?: "未知錯誤"}"
            )
        }

        if (response == null) {
            return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = "無法連線至 EquityTracker 匯入服務"
            )
        }

        val status = response.getString(KEY_STATUS)
        if (status != STATUS_OK) {
            val errorMsg = response.getString(KEY_ERROR_MESSAGE) ?: "EquityTracker 拒絕本次匯入"
            return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = errorMsg
            )
        }

        val resultsJson = response.getString(KEY_RESULTS_JSON)
            ?: return@withContext BatchExportResult(
                items = emptyList(),
                fatalError = "EquityTracker 回執格式缺失"
            )

        parseResultsJson(resultsJson, payloads)
    }

    private fun parseResultsJson(
        resultsJson: String,
        payloads: List<EquityTrackerReceiptPayloadDto>
    ): BatchExportResult {
        return try {
            val array = JSONArray(resultsJson)
            val parsedItems = ArrayList<BatchExportItemResult>(array.length())

            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val index = obj.optInt("index", i)
                val key = if (obj.isNull("idempotencyKey")) {
                    payloads.getOrNull(index)?.idempotencyKey
                } else {
                    obj.optString("idempotencyKey").ifBlank { null }
                }
                val itemStatus = obj.optString("status", "FAILED")
                val insertedCount = obj.optInt("insertedCount", 0)
                val errorMsg = if (obj.isNull("error")) null else obj.optString("error")

                val outcome = when (itemStatus) {
                    "IMPORTED" -> ExportItemOutcome.Imported(insertedCount)
                    "ALREADY_EXISTS" -> ExportItemOutcome.AlreadyExists
                    else -> ExportItemOutcome.Failed(errorMsg ?: "寫入失敗")
                }

                parsedItems.add(
                    BatchExportItemResult(
                        index = index,
                        idempotencyKey = key,
                        outcome = outcome
                    )
                )
            }

            BatchExportResult(items = parsedItems)
        } catch (e: Exception) {
            BatchExportResult(
                items = emptyList(),
                fatalError = "解析 EquityTracker 回執失敗：${e.message}"
            )
        }
    }
}
