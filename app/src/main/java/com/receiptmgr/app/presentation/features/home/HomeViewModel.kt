package com.receiptmgr.app.presentation.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val accountRepository: AccountRepository
) : ViewModel() {

    val accountsState: StateFlow<AccountRegistryState> = accountRepository.accountsState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountRegistryState.Uninitialized)

    fun switchAccount(accountId: AccountId) {
        viewModelScope.launch {
            val target = accountRepository.getAccount(accountId) ?: return@launch
            if (accountsState.value.activeAccountId == accountId) return@launch
            accountRepository.switchActiveAccount(accountId)
            NotificationController.showInfo("已切換至「${target.displayName}」")
        }
    }
}
