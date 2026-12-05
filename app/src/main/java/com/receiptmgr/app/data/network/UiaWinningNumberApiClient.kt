package com.receiptmgr.app.data.network

import android.util.Log
import com.receiptmgr.app.data.network.dto.UiaListWinRequestDataDto
import com.receiptmgr.app.data.network.dto.UiaListWinRequestDto
import com.receiptmgr.app.data.network.dto.UiaListWinResponseDto
import com.receiptmgr.app.data.network.dto.UiaWinPeriodItemDto
import com.receiptmgr.app.data.storage.ApiLogManager
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.model.log.ApiCategoryType
import com.receiptmgr.app.domain.model.log.ApiLogRecord
import com.receiptmgr.app.domain.model.lottery.RemitSchedule
import com.receiptmgr.app.domain.model.lottery.WinningNumberSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * UIA 統一發票中獎號碼 API 客戶端。
 * 負責發起 POST https://uia.einvoice.nat.gov.tw/mid/v1/listwin，
 * 解析各期中獎號碼與自動匯款排程，並擷取伺服器輪換後的新 token。
 */
class UiaWinningNumberApiClient(
    private val apiLogManager: ApiLogManager? = null,
    private val httpExecutor: UiaHttpExecutor = UiaHttpExecutor(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {
    companion object {
        private const val TAG = "UiaWinningNumberApi"
        private const val UIA_LISTWIN_ENDPOINT = "https://uia.einvoice.nat.gov.tw/mid/v1/listwin"
    }

    data class ListWinApiResult(
        val sheets: List<WinningNumberSheet>,
        val rotatedToken: String?
    )

    suspend fun fetchWinningNumbers(
        accessToken: String,
        periods: List<String>
    ): Result<ListWinApiResult> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        var httpStatus = 0
        var durationMs = 0L
        var rawResponseBody = ""
        var rawRequestBody = ""
        var maskedRequestBody = ""
        var auditError: String? = null
        var headersMap: Map<String, String> = emptyMap()

        try {
            val requestDto = UiaListWinRequestDto(
                data = UiaListWinRequestDataDto(periods = periods),
                accessToken = accessToken
            )
            rawRequestBody = json.encodeToString(requestDto)
            maskedRequestBody = json.encodeToString(
                requestDto.copy(accessToken = maskAccessToken(accessToken))
            )

            val execResult = httpExecutor.postJson(UIA_LISTWIN_ENDPOINT, rawRequestBody)
            httpStatus = execResult.httpStatus
            durationMs = execResult.durationMs
            rawResponseBody = execResult.rawResponseBody
            headersMap = execResult.requestHeaders

            if (!execResult.isSuccessful) {
                val ex = UiaProtocolException.TransportFailure(
                    httpStatus = httpStatus,
                    rawBody = rawResponseBody,
                    message = "HTTP 請求失敗 ($httpStatus): ${rawResponseBody.ifEmpty { execResult.statusMessage }}"
                )
                auditError = ex.message
                throw ex
            }

            val respDto = json.decodeFromString<UiaListWinResponseDto>(rawResponseBody)
            if (respDto.result != 0) {
                val ex = mapResultCodeToException(respDto)
                auditError = ex.message
                throw ex
            }

            val payload = respDto.payload ?: run {
                val ex = UiaProtocolException.MalformedPayload("伺服器回應狀態碼為 0 但未包含 payload")
                auditError = ex.message
                throw ex
            }

            val sheets = payload.list.map { it.toDomain() }
            Result.success(
                ListWinApiResult(
                    sheets = sheets,
                    rotatedToken = payload.token?.takeIf { it.isNotBlank() }
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "ListWin API execution failed: ${e.message}", e)
            if (auditError == null) {
                auditError = e.message ?: "未知例外異常"
            }
            if (durationMs == 0L) {
                durationMs = System.currentTimeMillis() - startTime
            }
            Result.failure(e)
        } finally {
            val requestAuditMap = mapOf(
                "endpoint" to "/mid/v1/listwin",
                "periods" to periods.joinToString(",")
            )
            val responseAuditMap = buildMap<String, String> {
                put("status", httpStatus.toString())
                put("raw_response", rawResponseBody)
                auditError?.let { put("error", it) }
            }

            apiLogManager?.logApiInteraction(
                ApiLogRecord(
                    endpoint = "POST /mid/v1/listwin",
                    agentName = "中獎號碼",
                    method = "POST",
                    status = httpStatus,
                    durationMs = durationMs,
                    categoryId = ApiCategoryType.WINNING_NUMBERS.id,
                    request = requestAuditMap,
                    response = responseAuditMap,
                    requestHeaders = headersMap,
                    requestBody = maskedRequestBody.ifEmpty { rawRequestBody },
                    responseBody = rawResponseBody,
                    error = auditError,
                    isSuccess = (auditError == null)
                )
            )
        }
    }

    private fun mapResultCodeToException(respDto: UiaListWinResponseDto): UiaProtocolException {
        return when (respDto.result) {
            -201, -354, 401 -> UiaProtocolException.SessionInvalidated(
                resultCode = respDto.result,
                serverId = respDto.id,
                serverMessage = respDto.message
            )
            901 -> UiaProtocolException.NoPeriodData(respDto.id, respDto.message)
            429 -> UiaProtocolException.TooManyRequests(respDto.id, respDto.message)
            -204 -> UiaProtocolException.TimestampExpired(respDto.id, respDto.message)
            -205 -> UiaProtocolException.DecryptionFailed(respDto.id, respDto.message)
            else -> UiaProtocolException.ServerRejected(respDto.result, respDto.id, respDto.message)
        }
    }

    private fun UiaWinPeriodItemDto.toDomain(): WinningNumberSheet {
        var specialPrize = ""
        var grandPrize = ""
        var firstPrizes = emptyList<String>()

        for (group in winData) {
            when (group.type) {
                "ss" -> specialPrize = group.nums.firstOrNull().orEmpty()
                "s" -> grandPrize = group.nums.firstOrNull().orEmpty()
                "t" -> firstPrizes = group.nums
            }
        }

        return WinningNumberSheet(
            periodCode = period,
            startTimestampSeconds = startTs,
            endTimestampSeconds = endTs,
            specialPrize = specialPrize,
            grandPrize = grandPrize,
            firstPrizes = firstPrizes,
            remitSchedules = rmts.map {
                RemitSchedule(
                    type = it.type,
                    modifyAtSeconds = it.modifyAt,
                    transferAtSeconds = it.transferAt
                )
            }
        )
    }

    private fun maskAccessToken(accessToken: String): String {
        val parts = accessToken.split("|", limit = 2)
        if (parts.size != 2) return "***"
        val tok = parts[1]
        val preview = if (tok.length > 8) tok.take(8) else tok
        return "${parts[0]}|$preview***"
    }
}
