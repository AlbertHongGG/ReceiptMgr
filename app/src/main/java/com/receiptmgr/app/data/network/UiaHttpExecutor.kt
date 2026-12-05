package com.receiptmgr.app.data.network

import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayInputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * UIA 軌道共用 HTTP 傳輸執行器。
 * 統一封裝財政部 uia.einvoice.nat.gov.tw 之 HTTP/2 標頭、雙重 GZIP 防禦解壓與耗時量測，
 * 供 UiaAuthApiClient 與 UiaWinningNumberApiClient 共同組合使用。
 */
class UiaHttpExecutor(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) {
    companion object {
        private const val TAG = "UiaHttpExecutor"
        private const val UIA_HOST = "uia.einvoice.nat.gov.tw"
        private const val USER_AGENT = "okhttp/5.3.0"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }

    data class HttpExecutionResult(
        val httpStatus: Int,
        val isSuccessful: Boolean,
        val statusMessage: String,
        val rawResponseBody: String,
        val requestHeaders: Map<String, String>,
        val durationMs: Long
    )

    fun postJson(url: String, jsonBody: String): HttpExecutionResult {
        val startTime = System.currentTimeMillis()
        // 注意：嚴禁手動設定 "Accept-Encoding: gzip"，以允許 OkHttp 的 BridgeInterceptor 自動執行透明 GZIP 解壓縮
        val httpRequest = Request.Builder()
            .url(url)
            .header("Host", UIA_HOST)
            .header("User-Agent", USER_AGENT)
            .header("Content-Type", "application/json; charset=utf-8")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val headersMap = buildMap {
            httpRequest.headers.forEach { (name, value) ->
                put(name, value)
            }
        }

        val response = okHttpClient.newCall(httpRequest).execute()
        val durationMs = System.currentTimeMillis() - startTime
        val rawBody = extractResponseBodyString(response)

        return HttpExecutionResult(
            httpStatus = response.code,
            isSuccessful = response.isSuccessful,
            statusMessage = response.message,
            rawResponseBody = rawBody,
            requestHeaders = headersMap,
            durationMs = durationMs
        )
    }

    /**
     * 安全提取回應主體文字，具備雙重 GZIP 防禦機制：
     * 1. OkHttp 未自動解壓時依 Content-Encoding: gzip 進行解壓
     * 2. 檢測前兩個位元組是否為 GZIP 魔數 (0x1F, 0x8B)，若是則自動解壓，杜絕亂碼
     */
    private fun extractResponseBodyString(response: Response): String {
        val responseBody = response.body ?: return ""
        val rawBytes = responseBody.bytes()
        if (rawBytes.isEmpty()) return ""

        val encoding = response.header("Content-Encoding")
        val isGzipHeader = encoding?.equals("gzip", ignoreCase = true) == true
        val isGzipMagic = rawBytes.size >= 2 &&
            rawBytes[0] == 0x1F.toByte() &&
            rawBytes[1] == 0x8B.toByte()

        return if (isGzipHeader || isGzipMagic) {
            try {
                GZIPInputStream(ByteArrayInputStream(rawBytes)).bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
            } catch (e: Exception) {
                Log.w(TAG, "GZIP decompression fallback failed, using raw string: ${e.message}")
                String(rawBytes, Charsets.UTF_8)
            }
        } else {
            String(rawBytes, Charsets.UTF_8)
        }
    }
}
