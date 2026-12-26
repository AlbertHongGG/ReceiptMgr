package com.receiptmgr.app.presentation.features.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AccountManagementViewModel(
    private val accountRepository: AccountRepository
) : ViewModel() {

    val accountsState: StateFlow<AccountRegistryState> = accountRepository.accountsState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountRegistryState.Uninitialized)

    fun switchActiveAccount(accountId: AccountId) {
        viewModelScope.launch {
            val target = accountRepository.getAccount(accountId) ?: return@launch
            accountRepository.switchActiveAccount(accountId)
            NotificationController.showInfo("已切換檢視「${target.displayName}」")
        }
    }

    fun setPrimaryAccount(accountId: AccountId) {
        viewModelScope.launch {
            val target = accountRepository.getAccount(accountId) ?: return@launch
            accountRepository.setPrimaryAccount(accountId)
            NotificationController.showSuccess("已將「${target.displayName}」設為主帳號")
        }
    }

    fun updateAlias(accountId: AccountId, alias: String) {
        viewModelScope.launch {
            accountRepository.updateAlias(accountId, alias)
            NotificationController.showSuccess("已更新帳號別名")
        }
    }

    fun setAutoSyncEnabled(accountId: AccountId, enabled: Boolean) {
        viewModelScope.launch {
            val target = accountRepository.getAccount(accountId) ?: return@launch
            accountRepository.updateAutoSyncSetting(accountId = accountId, enabled = enabled)
            val action = if (enabled) "已開啟" else "已暫停"
            NotificationController.showInfo("${action}「${target.displayName}」自動記帳")
        }
    }

    fun removeAccount(accountId: AccountId, mode: AccountRemovalMode) {
        viewModelScope.launch {
            val target = accountRepository.getAccount(accountId) ?: return@launch
            accountRepository.removeAccount(accountId, mode)
            val msg = when (mode) {
                AccountRemovalMode.CREDENTIALS_ONLY -> "已登出「${target.displayName}」（保留本地發票）"
                AccountRemovalMode.CREDENTIALS_AND_INVOICES -> "已移除「${target.displayName}」與該帳號發票"
            }
            NotificationController.showSuccess(msg)
        }
    }
}
