package com.receiptmgr.app.domain.model.auth

import kotlinx.serialization.Serializable

/**
 * 載具帳號強型別識別主鍵。
 * 以正規化大寫載具條碼（如 "/8J722KT"）為主鍵，確保編譯期型別安全且跨裝置還原可自然對齊。
 */
@Serializable
@JvmInline
value class AccountId(val value: String) {
    init {
        require(value.isNotBlank()) { "AccountId must not be blank" }
    }

    override fun toString(): String = value

    companion object {
        fun from(raw: String): AccountId {
            val normalized = raw.trim().uppercase()
            require(normalized.isNotBlank()) { "AccountId raw value must not be blank" }
            return AccountId(normalized)
        }
    }
}
