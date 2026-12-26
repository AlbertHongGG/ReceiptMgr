package com.receiptmgr.app.presentation.features.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.data.device.DeviceEnvironmentProvider
import com.receiptmgr.app.domain.model.auth.DeviceFingerprint
import com.receiptmgr.app.domain.model.auth.LoginCommand
import com.receiptmgr.app.domain.model.auth.TargetAppSpec
import com.receiptmgr.app.domain.model.auth.UiaProtocolException
import com.receiptmgr.app.domain.repository.AccountRepository
import com.receiptmgr.app.presentation.navigation.model.LoginMode
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val alias: String = "",
    val account: String = "",
    val password: String = "",
    val isReauthMode: Boolean = false,
    val appver: String = TargetAppSpec.DEFAULT_TARGET_APP_VER,
    val appbn: Int = TargetAppSpec.DEFAULT_TARGET_APP_BN,
    val appId: String = TargetAppSpec.DEFAULT_APP_ID,
    val deviceModel: String = "",
    val osVersion: String = "",
    val androidId: String = "",
    val ptoken: String = TargetAppSpec.DEFAULT_PTOKEN,
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val error: String? = null
) {
    val phone: String get() = account
    val pdid: String get() = "${DeviceFingerprint.PREFIX_ANDROID}$androidId"
}

/**
 * 載具登入授權視圖模型。
 * 嚴格依 [LoginMode] 建構生命週期：
 * - [LoginMode.AddAccount]：全新空白表單（支援選填帳號別名）。
 * - [LoginMode.Reauthenticate]：自動預填指定帳號之門號與別名，重新驗證並原地刷新憑證。
 */
class LoginViewModel(
    private val mode: LoginMode,
    private val accountRepository: AccountRepository,
    private val deviceEnvironmentProvider: DeviceEnvironmentProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LoginUiState(
            isReauthMode = mode is LoginMode.Reauthenticate,
            appver = TargetAppSpec.DEFAULT_TARGET_APP_VER,
            appbn = TargetAppSpec.DEFAULT_TARGET_APP_BN,
            appId = TargetAppSpec.DEFAULT_APP_ID,
            deviceModel = deviceEnvironmentProvider.getDeviceModel(),
            osVersion = deviceEnvironmentProvider.getOsVersion(),
            androidId = deviceEnvironmentProvider.getAndroidId(),
            ptoken = deviceEnvironmentProvider.getPtoken()
        )
    )
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        if (mode is LoginMode.Reauthenticate) {
            viewModelScope.launch {
                val target = accountRepository.getAccount(mode.accountId)
                if (target != null) {
                    _uiState.update {
                        it.copy(
                            account = target.phone,
                            alias = target.alias
                        )
                    }
                }
            }
        }
    }

    fun onAliasChange(value: String) {
        _uiState.update { it.copy(alias = value, error = null, isSuccess = false) }
    }

    fun onAccountChange(value: String) {
        _uiState.update { it.copy(account = value.trim(), error = null, isSuccess = false) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null, isSuccess = false) }
    }

    fun onDeviceModelChange(value: String) {
        _uiState.update { it.copy(deviceModel = value.trim()) }
    }

    fun onOsVersionChange(value: String) {
        _uiState.update { it.copy(osVersion = value.trim()) }
    }

    fun onAndroidIdChange(value: String) {
        _uiState.update { it.copy(androidId = value.trim()) }
    }

    fun onPtokenChange(value: String) {
        _uiState.update { it.copy(ptoken = value.trim()) }
    }

    fun onAppverChange(value: String) {
        _uiState.update { it.copy(appver = value.trim()) }
    }

    fun onAppbnChange(value: String) {
        val bn = value.trim().toIntOrNull() ?: TargetAppSpec.DEFAULT_TARGET_APP_BN
        _uiState.update { it.copy(appbn = bn) }
    }

    fun resetDefaults() {
        val fingerprint = deviceEnvironmentProvider.getDeviceFingerprint()
        _uiState.update {
            it.copy(
                appver = TargetAppSpec.DEFAULT_TARGET_APP_VER,
                appbn = TargetAppSpec.DEFAULT_TARGET_APP_BN,
                appId = TargetAppSpec.DEFAULT_APP_ID,
                deviceModel = fingerprint.model,
                osVersion = fingerprint.osVersion,
                androidId = fingerprint.androidId,
                ptoken = fingerprint.ptoken,
                error = null,
                isSuccess = false
            )
        }
        NotificationController.showInfo("已重設為官方標準規格 (版號: ${TargetAppSpec.DEFAULT_TARGET_APP_VER}, 碼號: ${TargetAppSpec.DEFAULT_TARGET_APP_BN})")
    }

    fun executeLogin(onSuccess: (() -> Unit)? = null) {
        val current = _uiState.value
        if (current.account.isBlank() || current.password.isBlank()) {
            val errMsg = "請輸入帳號與密碼"
            _uiState.update { it.copy(error = errMsg) }
            NotificationController.showWarning(errMsg)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null, isSuccess = false) }

            val command = LoginCommand(
                account = current.account,
                password = current.password,
                targetSpec = TargetAppSpec(
                    appId = current.appId,
                    appver = current.appver,
                    appbn = current.appbn
                ),
                deviceFingerprint = DeviceFingerprint(
                    model = current.deviceModel,
                    osVersion = current.osVersion,
                    androidId = current.androidId,
                    ptoken = current.ptoken
                )
            )

            val result = accountRepository.login(command = command, alias = current.alias)
            result.onSuccess { account ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSuccess = true,
                        error = null
                    )
                }
                val actionText = if (current.isReauthMode) "重新驗證成功" else "登入成功"
                NotificationController.showSuccess("$actionText，已綁定載具 ${account.barcode}")
                onSuccess?.invoke()
            }.onFailure { ex ->
                val errorMsg = when (ex) {
                    is UiaProtocolException.DecryptionFailed ->
                        "伺服器密文解密失敗 (-205): 請確認 AES-GCM 密碼學與 Tag"
                    is UiaProtocolException.TimestampExpired ->
                        "伺服器時間戳過期或重放攔截 (-204): 請確認系統時鐘即時性"
                    is UiaProtocolException.ServerRejected ->
                        "登入遭伺服器拒絕 (代碼: ${ex.resultCode})"
                    is UiaProtocolException.TransportFailure ->
                        "伺服器網路傳輸失敗: HTTP ${ex.httpStatus}"
                    else ->
                        ex.message ?: "登入失敗"
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isSuccess = false,
                        error = errorMsg
                    )
                }
                NotificationController.showError(errorMsg)
            }
        }
    }
}
