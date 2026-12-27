package com.receiptmgr.app.presentation.navigation.model

import com.receiptmgr.app.domain.model.auth.AccountId

/**
 * 登入授權頁面啟動模式。
 */
sealed interface LoginMode {
    /** 新增一組全新載具帳號。 */
    data object AddAccount : LoginMode

    /** 針對既有帳號重新驗證並原地刷新憑證。 */
    data class Reauthenticate(val accountId: AccountId) : LoginMode
}

sealed interface AppRoute {
    val key: String

    data object Home : AppRoute {
        override val key: String = "route_home"
    }

    data class Login(val mode: LoginMode = LoginMode.AddAccount) : AppRoute {
        override val key: String = when (mode) {
            is LoginMode.AddAccount -> "route_login_add"
            is LoginMode.Reauthenticate -> "route_login_reauth_${mode.accountId.value}"
        }
    }

    data object AccountManagement : AppRoute {
        override val key: String = "route_account_management"
    }

    data class AccountDetail(val accountId: AccountId) : AppRoute {
        override val key: String = "route_account_detail_${accountId.value}"
    }

    data object Settings : AppRoute {
        override val key: String = "route_settings"
    }

    data object ApiLogs : AppRoute {
        override val key: String = "route_api_logs"
    }

    data class ApiLogDetail(val rawJson: String) : AppRoute {
        override val key: String = "route_api_log_detail_${rawJson.hashCode()}"
    }

    data object NotificationLogs : AppRoute {
        override val key: String = "route_notification_logs"
    }

    data object InvoiceList : AppRoute {
        override val key: String = "route_invoice_list"
    }

    data class InvoiceDetail(
        val accountId: AccountId,
        val invNum: String,
        val invDate: String
    ) : AppRoute {
        override val key: String = "route_invoice_detail_${accountId.value}_${invNum}_$invDate"
    }

    data object WinningNumbers : AppRoute {
        override val key: String = "route_winning_numbers"
    }
}
