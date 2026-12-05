package com.receiptmgr.app.data.network

import android.util.Log
import com.receiptmgr.app.data.crypto.SealedLdataPacket
import com.receiptmgr.app.data.crypto.UiaPacketCodec
import com.receiptmgr.app.data.network.dto.UiaEnvelopeResponseDto
import com.receiptmgr.app.data.network.dto.UiaLdataRequestDto
import com.receiptmgr.app.data.storage.ApiLogManager
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.model.log.ApiLogRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * UIA 登入認證網路客戶端
 * 負責發起 POST https://uia.einvoice.nat.gov.tw/mid/v1/login 請求，
 * 統整 AES-GCM 封包加密、HTTP 傳輸、錯誤碼分流與單點自動稽核記錄。
 */
class UiaAuthApiClient(
    private val apiLogManager: ApiLogManager,
    private val packetCodec: UiaPacketCodec = UiaPacketCodec(),
    private val httpExecutor: UiaHttpExecutor = UiaHttpExecutor(),
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {
    constructor(
        apiLogManager: ApiLogManager,
        packetCodec: UiaPacketCodec,
        okHttpClient: OkHttpClient
    ) : this(
        apiLogManager = apiLogManager,
        packetCodec = packetCodec,
        httpExecutor = UiaHttpExecutor(okHttpClient)
    )

    companion object {
        private const val TAG = "UiaAuthApiClient"
        private const val UIA_LOGIN_ENDPOINT = "https://uia.einvoice.nat.gov.tw/mid/v1/login"
    }

    suspend fun executeLogin(command: LoginCommand): Result<SessionCredentials> = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        var httpStatus = 0
        var durationMs = 0L
        var rawResponseBody = ""
        var rawRequestBody = ""
        var decryptedPayloadString: String? = null
        var auditError: String? = null
        var headersMap: Map<String, String> = emptyMap()
        var sealedPacket: SealedLdataPacket? = null

        try {
            // 1. 即時注入時間戳並以 AES-GCM 封裝加密三段式 ldata
            sealedPacket = packetCodec.sealLoginCommand(command)
            val requestDto = UiaLdataRequestDto(ldata = sealedPacket.ldataString)
            rawRequestBody = json.encodeToString(requestDto)

            // 2. 透過共用 UIA 傳輸執行器發送 HTTP/2 POST
            val execResult = httpExecutor.postJson(UIA_LOGIN_ENDPOINT, rawRequestBody)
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

            // 4. 解析伺服器回應外殼 (純 Kotlinx 序列化)
            val respDto = json.decodeFromString<UiaEnvelopeResponseDto>(rawResponseBody)
            val resultCode = respDto.result

            if (resultCode != 0) {
                val ex = when (resultCode) {
                    -204 -> UiaProtocolException.TimestampExpired(respDto.id, respDto.message)
                    -205 -> UiaProtocolException.DecryptionFailed(respDto.id, respDto.message)
                    else -> UiaProtocolException.ServerRejected(resultCode, respDto.id, respDto.message)
                }
                auditError = ex.message
                throw ex
            }

            val encryptedPayload = respDto.payload
            if (encryptedPayload.isNullOrBlank()) {
                val ex = UiaProtocolException.MalformedPayload("伺服器回應狀態碼為 0 但未包含 payload 密文")
                auditError = ex.message
                throw ex
            }

            // 5. 使用同一組 AES 金鑰與 IV 解密伺服器下發之 payload
            val (sessionPayload, decryptedJson) = packetCodec.unsealSessionPayload(
                encryptedPayloadBase64 = encryptedPayload,
                aesKey = sealedPacket.aesKey,
                iv = sealedPacket.iv
            )
            decryptedPayloadString = decryptedJson

            val session = SessionCredentials(
                account = command.account,
                payload = sessionPayload,
                rawPayloadJson = decryptedJson,
                rawServerResponseJson = rawResponseBody
            )

            Result.success(session)
        } catch (e: Exception) {
            Log.e(TAG, "Login API execution failed: ${e.message}", e)
            if (auditError == null) {
                auditError = e.message ?: "未知例外異常"
            }
            Result.failure(e)
        } finally {
            val finalDurationMs = if (durationMs > 0L) durationMs else System.currentTimeMillis() - startTime
            val requestAuditMap = mutableMapOf(
                "endpoint" to "/mid/v1/login",
                "account" to command.account,
                "pdid" to command.pdid,
                "device_model" to command.model,
                "os_version" to command.osVersion,
                "appver" to command.appver,
                "appbn" to command.appbn.toString(),
                "lang" to command.lang,
                "ccs" to command.ccs
            )
            sealedPacket?.let {
                requestAuditMap["ckey"] = it.ckey
                requestAuditMap["ldata"] = it.ldataString
                requestAuditMap["plaintext_preview"] = it.plaintextJson
                requestAuditMap["timestamp"] = it.timestamp.toString()
            }

            val responseAuditMap = mutableMapOf(
                "status" to httpStatus.toString(),
                "raw_response" to rawResponseBody
            )
            if (decryptedPayloadString != null) {
                responseAuditMap["decrypted_payload"] = decryptedPayloadString
            }
            if (auditError != null) {
                responseAuditMap["error"] = auditError
            }

            apiLogManager.logApiInteraction(
                ApiLogRecord(
                    endpoint = "POST /mid/v1/login",
                    agentName = "帳號授權",
                    method = "POST",
                    status = httpStatus,
                    durationMs = finalDurationMs,
                    request = requestAuditMap,
                    response = responseAuditMap,
                    requestHeaders = headersMap,
                    requestBody = rawRequestBody,
                    responseBody = rawResponseBody,
                    decryptedPayload = decryptedPayloadString,
                    error = auditError,
                    isSuccess = (auditError == null)
                )
            )
        }
    }
}
