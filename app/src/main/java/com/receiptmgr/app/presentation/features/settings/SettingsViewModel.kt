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
import com.receiptmgr.app.domain.repository.AuthRepository
import com.receiptmgr.app.domain.repository.AutoSyncRepository
import com.receiptmgr.app.domain.repository.SettingsRepository
import com.receiptmgr.app.domain.service.AutoSyncScheduler
import com.receiptmgr.app.presentation.notification.NotificationController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class SettingsUiState(
    val deviceUuid: String = "",
    val deviceModel: String = "",
    val osVersion: String = "",
    val appVersion: String = "",
    val isBatteryUnrestricted: Boolean = false
)

class SettingsViewModel(
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
    private val autoSyncRepository: AutoSyncRepository,
    private val autoSyncScheduler: AutoSyncScheduler,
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

    fun refreshBatteryStatus() {
        val unrestricted = batteryOptimizationHelper.isIgnoringBatteryOptimizations()
        _uiState.update { it.copy(isBatteryUnrestricted = unrestricted) }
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
                NotificationController.showSuccess("啟用每日 ${updated.formattedTime} 自動備份與記帳")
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
        NotificationController.showInfo("已於背景啟動發票同步與檢查")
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
