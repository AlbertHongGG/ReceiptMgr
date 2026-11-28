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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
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
import com.receiptmgr.app.domain.model.auth.SessionState
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunRecord
import com.receiptmgr.app.presentation.components.AppSwitch
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.SettingsDivider
import com.receiptmgr.app.presentation.components.SettingsSection
import com.receiptmgr.app.presentation.components.SettingsTile
import com.receiptmgr.app.presentation.components.SwipeToConfirmDrawer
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

    val sessionState by viewModel.sessionState.collectAsState()
    val apiLogging by viewModel.apiLoggingFlow.collectAsState()
    val notificationLogging by viewModel.notificationLoggingFlow.collectAsState()
    val autoSyncConfig by viewModel.autoSyncConfigFlow.collectAsState()
    val lastRunRecord by viewModel.lastRunRecordFlow.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    var showClearSessionDrawer by remember { mutableStateOf(false) }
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

    // 每次返回畫面時即時刷新電池狀態與本地備份統計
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

            // 第一分組：會話管理
            SettingsSection(title = "會話管理") {
                when (val state = sessionState) {
                    is SessionState.Authenticated -> {
                        SettingsTile(
                            icon = Icons.Default.AccountCircle,
                            iconColor = AppColors.primary,
                            title = "載具帳號",
                            subtitle = "${state.credentials.barcode} (剩餘 ${state.credentials.remainingDays} 天)",
                            onTap = { navigator.push(AppRoute.Login) }
                        )
                        SettingsDivider()
                        SettingsTile(
                            icon = Icons.Default.DeleteOutline,
                            iconColor = AppColors.danger,
                            title = "清除會話",
                            subtitle = "抹除本機會話金鑰",
                            isDestructive = true,
                            onTap = { showClearSessionDrawer = true }
                        )
                    }

                    is SessionState.Expired -> {
                        SettingsTile(
                            icon = Icons.Default.Key,
                            iconColor = AppColors.primary,
                            title = "會話已過期",
                            subtitle = "${state.credentials.barcode}，點擊重新登入",
                            onTap = { navigator.push(AppRoute.Login) }
                        )
                    }

                    is SessionState.Unauthenticated -> {
                        SettingsTile(
                            icon = Icons.Default.Key,
                            iconColor = AppColors.primary,
                            title = "尚未授權",
                            subtitle = "點擊綁定載具條碼",
                            onTap = { navigator.push(AppRoute.Login) }
                        )
                    }
                }
            }

            // 第二分組：自動記帳排程
            SettingsSection(title = "自動記帳排程") {
                SettingsTile(
                    icon = Icons.Default.Sync,
                    iconColor = if (autoSyncConfig.enabled) AppColors.success else AppColors.primary,
                    title = "每日自動備份與記帳",
                    subtitle = if (autoSyncConfig.enabled) {
                        "${formatBaselineDate(autoSyncConfig.baselineDate)} 起自動匯入"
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

            // 第四分組：系統（整併電池最佳化與日誌稽核）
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

        if (showClearSessionDrawer) {
            SwipeToConfirmDrawer(
                title = "確認清除會話",
                description = "此操作將抹除金鑰及憑證，需重新登入。",
                sliderTitle = "SLIDE TO CLEAR",
                onConfirm = {
                    viewModel.clearSession()
                    showClearSessionDrawer = false
                },
                onDismiss = { showClearSessionDrawer = false }
            )
        }
    }
}

private fun formatBaselineDate(baselineDate: String?): String {
    if (baselineDate == null || baselineDate.length != 8) return "今日"
    return "${baselineDate.substring(4, 6)}/${baselineDate.substring(6, 8)}"
}

private fun formatLastRunSubtitle(record: AutoSyncRunRecord?): String {
    if (record == null) return "尚未執行"
    val timeText = Instant.ofEpochMilli(record.executedAtEpochMillis)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("MM/dd HH:mm"))
    return "$timeText · ${record.compactStatusLabel}"
}
