package com.receiptmgr.app.domain.model.auth

/**
 * UIA 伺服器狀態碼列舉
 */
enum class UiaResultCode(val code: Int, val description: String) {
    SUCCESS(0, "成功"),
    TOKEN_MISSING_OR_INVALID(401, "沒有 Token 或驗證有誤"),
    TOO_MANY_REQUESTS(429, "目前使用人數過多，服務分流中"),
    SYSTEM_ERROR(500, "系統執行錯誤"),
    NO_PERIOD_DATA(901, "無此期別資料（可能尚未開獎或期別過舊）"),
    PERIOD_ERROR(902, "期別格式錯誤"),
    PARAMETER_ERROR(903, "參數錯誤"),
    INVALID_SESSION(-201, "無效的時期 / Session 失效"),
    TIMESTAMP_EXPIRED(-204, "伺服器時間戳過期或觸發重放攔截"),
    DECRYPTION_FAILED(-205, "伺服器無法解密請求密文 (格式或金鑰對齊錯誤)"),
    DUPLICATE_LOGIN(-354, "重複登入（已被其他裝置踢出）"),
    UNKNOWN(-999, "未知伺服器狀態碼");

    companion object {
        fun fromCode(code: Int): UiaResultCode {
            return entries.firstOrNull { it.code == code } ?: UNKNOWN
        }
    }
}

/**
 * UIA 協定層強型別例外體系
 */
sealed class UiaProtocolException(
    message: String,
    cause: Throwable? = null
) : Exception(message, cause) {

    /**
     * 代碼 -204: 伺服器解密成功，但 timestamp 過期或觸發 anti-replay 機制
     */
    class TimestampExpired(
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException(
        "伺服器時間戳過期或重放攔截 (代碼: -204, id: ${serverId ?: "無"}, 訊息: ${serverMessage ?: "無"})"
    )

    /**
     * 代碼 -205: 伺服器自 Byte 0 解密失敗 (非 Byte 0 對齊、含 Nonce 前置或金鑰錯誤)
     */
    class DecryptionFailed(
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException(
        "伺服器密文解密失敗 (代碼: -205, id: ${serverId ?: "無"}, 訊息: ${serverMessage ?: "無"})"
    )

    /**
     * 其他伺服器業務拒絕代碼 (如密碼錯誤、帳號鎖定等)
     */
    class ServerRejected(
        val resultCode: Int,
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException(
        "伺服器拒絕登入 (代碼: $resultCode, id: ${serverId ?: "無"}, 訊息: ${serverMessage ?: "無"})"
    )

    /**
     * 密文解密異常或 Payload 格式損毀
     */
    class MalformedPayload(
        message: String,
        cause: Throwable? = null
    ) : UiaProtocolException(message, cause)

    /**
     * HTTP 傳輸層失敗 (如 404, 500, 502 等)
     */
    class TransportFailure(
        val httpStatus: Int,
        val rawBody: String,
        message: String = "HTTP 請求失敗 (狀態碼: $httpStatus)"
    ) : UiaProtocolException(message)

    /**
     * 代碼 -201 / -354 / 401: UIA Session 失效、重複登入被踢出或 Token 無效
     */
    class SessionInvalidated(
        val resultCode: Int,
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException(
        when (resultCode) {
            -354 -> "帳號已在其他裝置重複登入，請重新登入 (代碼: -354)"
            401 -> "授權憑證無效或遺失，請重新登入 (代碼: 401)"
            else -> "登入會話已失效，請重新登入 (代碼: $resultCode)"
        }
    )

    /**
     * 代碼 901: 尚無此期別開獎資料（尚未開獎或期別過舊）
     */
    class NoPeriodData(
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException("尚無此期別開獎資料 (代碼: 901)")

    /**
     * 代碼 429: 伺服器流量分流限制
     */
    class TooManyRequests(
        val serverId: String?,
        val serverMessage: String?
    ) : UiaProtocolException("目前查詢人數過多，請稍後再試 (代碼: 429)")
}
