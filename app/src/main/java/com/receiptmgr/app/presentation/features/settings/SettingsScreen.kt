package com.receiptmgr.app.presentation.features.settings

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.presentation.components.AppSwitch
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.SettingsDivider
import com.receiptmgr.app.presentation.components.SettingsSection
import com.receiptmgr.app.presentation.components.SettingsTile
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.notification.NotificationController
import com.receiptmgr.app.presentation.theme.AppColors
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel
) {
    val navigator = LocalCupertinoNavigator.current
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val accountsState by viewModel.accountsState.collectAsState()
    val apiLogging by viewModel.apiLoggingFlow.collectAsState()
    val notificationLogging by viewModel.notificationLoggingFlow.collectAsState()
    val autoSyncConfig by viewModel.autoSyncConfigFlow.collectAsState()
    val lastRunRecord by viewModel.lastRunRecordFlow.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    var showBatteryGuideSheet by remember { mutableStateOf(false) }
    var showTimePickerSheet by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup { context.contentResolver.openOutputStream(uri) }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareImportPreview { context.contentResolver.openInputStream(uri) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshBatteryStatus()
                viewModel.refreshBackupStats()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ImmersiveScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            PremiumConfigHeader(
                title = "偏好設定",
                subtitle = "SYSTEM CONFIGURATION"
            )

            // 第一分組：載具帳號管理
            SettingsSection(title = "載具帳號") {
                SettingsTile(
                    icon = Icons.Default.AccountCircle,
                    iconColor = if (accountsState.hasAnyExpiredAccount) AppColors.warning else AppColors.primary,
                    title = "載具帳號管理",
                    subtitle = formatAccountSummarySubtitle(accountsState),
                    onTap = { navigator.push(AppRoute.AccountManagement) }
                )
            }

            // 第二分組：自動記帳排程
            SettingsSection(title = "自動記帳排程") {
                val enabledAccountsCount = accountsState.autoSyncEnabledAccounts.size
                SettingsTile(
                    icon = Icons.Default.Sync,
                    iconColor = if (autoSyncConfig.enabled) AppColors.success else AppColors.primary,
                    title = "每日自動備份與記帳",
                    subtitle = if (autoSyncConfig.enabled) {
                        if (enabledAccountsCount > 0) "已啟用 $enabledAccountsCount 組載具自動匯入" else "尚未啟用任何載具帳號"
                    } else {
                        "未啟用"
                    },
                    trailing = {
                        AppSwitch(
                            checked = autoSyncConfig.enabled,
                            onCheckedChange = { viewModel.setAutoSyncEnabled(it) }
                        )
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.Schedule,
                    iconColor = AppColors.primary,
                    title = "排程執行時間",
                    subtitle = "每日 ${autoSyncConfig.formattedTime}",
                    onTap = { showTimePickerSheet = true }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.History,
                    iconColor = AppColors.primary,
                    title = "上次執行狀態",
                    subtitle = formatLastRunSubtitle(lastRunRecord),
                    onTap = { viewModel.triggerManualAutoSync() },
                    trailing = {
                        IconButton(onClick = { viewModel.triggerManualAutoSync() }) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "立即執行",
                                tint = AppColors.primary
                            )
                        }
                    }
                )
            }

            // 第三分組：資料備份
            SettingsSection(title = "資料備份") {
                SettingsTile(
                    icon = Icons.Default.CloudUpload,
                    iconColor = AppColors.primary,
                    title = "匯出備份",
                    subtitle = if (uiState.backupStats.totalInvoices > 0) {
                        "共 ${uiState.backupStats.totalInvoices} 張發票"
                    } else {
                        "尚無本地發票"
                    },
                    onTap = {
                        if (uiState.backupStats.totalInvoices == 0) {
                            NotificationController.showInfo("目前尚無本地發票可匯出")
                        } else {
                            val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
                            exportBackupLauncher.launch("ReceiptMgr_Backup_$timestamp.json")
                        }
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.CloudDownload,
                    iconColor = AppColors.primary,
                    title = "匯入備份",
                    subtitle = "從 JSON 合併還原",
                    onTap = {
                        importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                    }
                )
            }

            // 第四分組：系統
            SettingsSection(title = "系統") {
                SettingsTile(
                    icon = Icons.Default.BatteryChargingFull,
                    iconColor = if (uiState.isBatteryUnrestricted) AppColors.success else AppColors.warning,
                    title = "電池最佳化",
                    subtitle = if (uiState.isBatteryUnrestricted) "無限制" else "受限制",
                    onTap = { showBatteryGuideSheet = true }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.History,
                    iconColor = AppColors.primary,
                    title = "通知日誌",
                    subtitle = "通知與排程紀錄",
                    onTap = { navigator.push(AppRoute.NotificationLogs) },
                    trailing = {
                        AppSwitch(
                            checked = notificationLogging,
                            onCheckedChange = { viewModel.setNotificationLogging(it) }
                        )
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.DataObject,
                    iconColor = AppColors.primary,
                    title = "API 日誌",
                    subtitle = "封包與伺服器回應",
                    onTap = { navigator.push(AppRoute.ApiLogs) },
                    trailing = {
                        AppSwitch(
                            checked = apiLogging,
                            onCheckedChange = { viewModel.setApiLogging(it) }
                        )
                    }
                )
            }

            // 第五分組：終端環境
            SettingsSection(title = "終端環境") {
                SettingsTile(
                    icon = Icons.Default.Fingerprint,
                    iconColor = AppColors.primary,
                    title = "Android UUID",
                    subtitle = uiState.deviceUuid,
                    trailing = {
                        IconButton(onClick = {
                            clipboardManager.setText(AnnotatedString(uiState.deviceUuid))
                            NotificationController.showSuccess("已複製 UUID")
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "複製",
                                tint = AppColors.secondary
                            )
                        }
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.PhoneAndroid,
                    iconColor = AppColors.primary,
                    title = "裝置型號",
                    subtitle = uiState.deviceModel
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.Smartphone,
                    iconColor = AppColors.primary,
                    title = "系統版本",
                    subtitle = "Android ${uiState.osVersion}"
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.Info,
                    iconColor = AppColors.primary,
                    title = "應用程式版本",
                    subtitle = "v${uiState.appVersion}"
                )
            }

            NavigationBarsSafeSpacer()
        }

        uiState.pendingImportPreview?.let { preview ->
            BackupImportPreviewSheet(
                preview = preview,
                onConfirm = { viewModel.confirmPendingImport() },
                onDismiss = { viewModel.dismissImportPreview() }
            )
        }

        if (showBatteryGuideSheet) {
            BatteryGuideBottomSheet(
                isUnrestricted = uiState.isBatteryUnrestricted,
                onRequestUnrestricted = {
                    val activity = context as? Activity
                    if (activity != null) {
                        viewModel.requestIgnoreBatteryOptimizations(activity)
                    }
                },
                onOpenSystemBatterySettings = {
                    viewModel.openSystemBatterySettings(context)
                },
                onDismiss = { showBatteryGuideSheet = false }
            )
        }

        if (showTimePickerSheet) {
            AutoSyncTimePickerSheet(
                initialHour = autoSyncConfig.scheduledHour,
                initialMinute = autoSyncConfig.scheduledMinute,
                onConfirm = { hour, minute ->
                    viewModel.updateAutoSyncTime(hour, minute)
                    showTimePickerSheet = false
                },
                onDismiss = { showTimePickerSheet = false }
            )
        }
    }
}

private fun formatAccountSummarySubtitle(state: AccountRegistryState): String {
    if (state.accounts.isEmpty()) return "尚未綁定載具"
    val expiredCount = state.accounts.count { !it.isSessionValid }
    val primaryName = state.primaryAccount?.displayName
    return when {
        expiredCount > 0 -> "共 ${state.accounts.size} 組載具 · $expiredCount 組憑證已過期"
        primaryName != null -> "共 ${state.accounts.size} 組載具 · 主帳號：$primaryName"
        else -> "共 ${state.accounts.size} 組載具"
    }
}

private fun formatLastRunSubtitle(record: AutoSyncRunRecord?): String {
    if (record == null) return "尚未執行"
    val timeText = Instant.ofEpochMilli(record.executedAtEpochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
    return "$timeText · ${record.compactStatusLabel}"
}
