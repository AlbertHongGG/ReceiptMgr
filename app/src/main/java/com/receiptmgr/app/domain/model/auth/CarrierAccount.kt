package com.receiptmgr.app.domain.model.auth

import kotlinx.serialization.Serializable

/**
 * 單一載具帳號之憑證驗證狀態。
 */
enum class AccountAuthStatus {
    AUTHENTICATED,
    EXPIRED
}

/**
 * 移除單一載具帳號時之本地資料處置模式。
 */
enum class AccountRemovalMode {
    /** 僅抹除登入憑證與帳號設定，保留本地歷史發票紀錄。 */
    CREDENTIALS_ONLY,

    /** 抹除登入憑證並連同刪除該帳號底下的本地發票、明細與匯出紀錄。 */
    CREDENTIALS_AND_INVOICES
}

/**
 * 多帳號系統核心聚合實體：代表一組獨立的財政部手機載具帳號。
 */
@Serializable
data class CarrierAccount(
    val id: AccountId,
    val alias: String = "",
    val credentials: SessionCredentials,
    val autoSyncEnabled: Boolean = true,
    val autoSyncBaselineDate: String,
    val sessionInvalidated: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    init {
        require(autoSyncBaselineDate.length == 8 && autoSyncBaselineDate.all { it.isDigit() }) {
            "autoSyncBaselineDate must be 8-digit YYYYMMDD, got '$autoSyncBaselineDate'"
        }
    }

    val barcode: String
        get() = credentials.barcode

    val phone: String
        get() = credentials.account

    /**
     * 顯示優先順序：使用者自訂別名 > 財政部暱稱 > 載具條碼。
     */
    val displayName: String
        get() = alias.trim()
            .ifBlank { credentials.nickName.trim() }
            .ifBlank { barcode }

    val maskedPhone: String
        get() {
            val raw = phone.trim()
            return if (raw.length == 10 && raw.all { it.isDigit() }) {
                "${raw.substring(0, 4)}***${raw.substring(7)}"
            } else {
                raw
            }
        }

    val isSessionValid: Boolean
        get() = !sessionInvalidated && !credentials.isExpired && credentials.ssMe.isNotBlank()

    val authStatus: AccountAuthStatus
        get() = if (isSessionValid) AccountAuthStatus.AUTHENTICATED else AccountAuthStatus.EXPIRED

    val remainingDays: Int
        get() = if (sessionInvalidated) 0 else credentials.remainingDays
}
