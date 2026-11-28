package com.receiptmgr.app.presentation.features.settings

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.receiptmgr.app.data.device.BatteryOptimizationHelper
import com.receiptmgr.app.data.device.DeviceEnvironmentProvider
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.autosync.AutoSyncConfig
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.domain.model.backup.LocalBackupStats
import com.receiptmgr.app.domain.repository.AuthRepository
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.SettingsRepository
import com.receiptmgr.app.domain.service.AutoSyncScheduler
import com.receiptmgr.app.domain.service.InvoiceBackupService
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class SettingsUiState(
    val deviceUuid: String = "",
    val deviceModel: String = "",
    val osVersion: String = "",
    val appVersion: String = "",
    val isBatteryUnrestricted: Boolean = false,
    val backupStats: LocalBackupStats = LocalBackupStats(),
    val pendingImportPreview: BackupImportPreview? = null,
    val isBackupBusy: Boolean = false
)

class SettingsViewModel(
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
    private val autoSyncRepository: AutoSyncRepository,
    private val autoSyncScheduler: AutoSyncScheduler,
    private val invoiceBackupService: InvoiceBackupService,
    private val deviceEnvironmentProvider: DeviceEnvironmentProvider,
    private val batteryOptimizationHelper: BatteryOptimizationHelper
) : ViewModel() {

    private companion object {
        val BASELINE_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
    }

    val sessionState: StateFlow<SessionState> = authRepository.sessionState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SessionState.Unauthenticated)

    val apiLoggingFlow: StateFlow<Boolean> = settingsRepository.apiLoggingEnabledFlow
    val notificationLoggingFlow: StateFlow<Boolean> = settingsRepository.notificationLoggingEnabledFlow
    val autoSyncConfigFlow: StateFlow<AutoSyncConfig> = autoSyncRepository.configFlow
    val lastRunRecordFlow: StateFlow<AutoSyncRunRecord?> = autoSyncRepository.lastRunRecordFlow

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            deviceUuid = deviceEnvironmentProvider.getAndroidUuid(),
            deviceModel = deviceEnvironmentProvider.getDeviceModel(),
            osVersion = deviceEnvironmentProvider.getOsVersion(),
            appVersion = deviceEnvironmentProvider.getHostAppVersion(),
            isBatteryUnrestricted = batteryOptimizationHelper.isIgnoringBatteryOptimizations()
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        refreshBackupStats()
    }

    fun refreshBatteryStatus() {
        val unrestricted = batteryOptimizationHelper.isIgnoringBatteryOptimizations()
        _uiState.update { it.copy(isBatteryUnrestricted = unrestricted) }
    }

    fun refreshBackupStats() {
        viewModelScope.launch {
            val stats = invoiceBackupService.getLocalBackupStats()
            _uiState.update { it.copy(backupStats = stats) }
        }
    }

    fun exportBackup(openOutputStream: () -> OutputStream?) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true) }
            try {
                val stream = openOutputStream()
                if (stream == null) {
                    NotificationController.showError("無法開啟目標儲存位置")
                    return@launch
                }
                invoiceBackupService.exportAllToStream(stream).fold(
                    onSuccess = { summary ->
                        NotificationController.showSuccess("已匯出 ${summary.exportedInvoices} 張發票備份")
                    },
                    onFailure = { err ->
                        NotificationController.showError("匯出失敗：${err.message ?: "未知錯誤"}")
                    }
                )
            } finally {
                _uiState.update { it.copy(isBackupBusy = false) }
            }
        }
    }

    fun prepareImportPreview(openInputStream: () -> InputStream?) {
        if (_uiState.value.isBackupBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true) }
            try {
                val stream = openInputStream()
                if (stream == null) {
                    NotificationController.showError("無法讀取選取的備份檔案")
                    return@launch
                }
                invoiceBackupService.previewImportFromStream(stream).fold(
                    onSuccess = { preview ->
                        _uiState.update { it.copy(pendingImportPreview = preview) }
                    },
                    onFailure = { err ->
                        NotificationController.showError(err.message ?: "無效的備份檔案")
                    }
                )
            } finally {
                _uiState.update { it.copy(isBackupBusy = false) }
            }
        }
    }

    fun confirmPendingImport() {
        val preview = _uiState.value.pendingImportPreview ?: return
        if (_uiState.value.isBackupBusy) return

        viewModelScope.launch {
            _uiState.update { it.copy(isBackupBusy = true, pendingImportPreview = null) }
            try {
                invoiceBackupService.importArchive(preview.archive).fold(
                    onSuccess = { summary ->
                        val stats = invoiceBackupService.getLocalBackupStats()
                        _uiState.update { it.copy(backupStats = stats) }
                        NotificationController.showSuccess(summary.toCompactToastMessage())
                    },
                    onFailure = { err ->
                        NotificationController.showError("匯入失敗：${err.message ?: "未知錯誤"}")
                    }
                )
            } finally {
                _uiState.update { it.copy(isBackupBusy = false) }
            }
        }
    }

    fun dismissImportPreview() {
        _uiState.update { it.copy(pendingImportPreview = null) }
    }

    fun requestIgnoreBatteryOptimizations(activity: Activity) {
        batteryOptimizationHelper.requestIgnoreBatteryOptimizations(activity)
    }

    fun openSystemBatterySettings(context: Context) {
        batteryOptimizationHelper.openAppDetailsSettings(context)
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = autoSyncRepository.getCurrentConfig()
            val updated = if (enabled) {
                val baseline = current.baselineDate ?: LocalDate.now().format(BASELINE_DATE_FORMATTER)
                current.copy(enabled = true, baselineDate = baseline)
            } else {
                current.copy(enabled = false)
            }

            autoSyncRepository.updateConfig(updated)
            if (updated.enabled) {
                autoSyncScheduler.scheduleDaily(updated)
                NotificationController.showSuccess("已啟用每日 ${updated.formattedTime} 自動備份與記帳")
            } else {
                autoSyncScheduler.cancelDaily()
                NotificationController.showInfo("已關閉每日自動備份與記帳")
            }
        }
    }

    fun updateAutoSyncTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            val current = autoSyncRepository.getCurrentConfig()
            val updated = current.copy(scheduledHour = hour, scheduledMinute = minute)
            autoSyncRepository.updateConfig(updated)
            if (updated.enabled) {
                autoSyncScheduler.scheduleDaily(updated)
            }
            NotificationController.showSuccess("已更新排程時間為每日 ${updated.formattedTime}")
        }
    }

    fun triggerManualAutoSync() {
        autoSyncScheduler.triggerImmediate()
        NotificationController.showInfo("已於背景啟動發票同步與匯入檢查")
    }

    fun setApiLogging(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setApiLoggingEnabled(enabled)
            NotificationController.showInfo(if (enabled) "已啟用 API 稽核紀錄" else "已關閉 API 稽核紀錄")
        }
    }

    fun setNotificationLogging(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationLoggingEnabled(enabled)
            NotificationController.showInfo(if (enabled) "已啟用通知日誌" else "已關閉通知日誌")
        }
    }

    fun clearSession() {
        viewModelScope.launch {
            authRepository.clearSession()
            NotificationController.showSuccess("已清除會話憑證")
        }
    }
}
