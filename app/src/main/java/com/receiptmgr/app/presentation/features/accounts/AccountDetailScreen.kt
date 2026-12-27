package com.receiptmgr.app.presentation.features.accounts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.presentation.components.AppSwitch
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.SettingsDivider
import com.receiptmgr.app.presentation.components.SettingsSection
import com.receiptmgr.app.presentation.components.SettingsTile
import com.receiptmgr.app.presentation.components.SwipeToConfirmDrawer
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.navigation.model.LoginMode
import com.receiptmgr.app.presentation.theme.AppColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailScreen(
    accountId: AccountId,
    viewModel: AccountManagementViewModel
) {
    val navigator = LocalCupertinoNavigator.current
    val state by viewModel.accountsState.collectAsState()
    val account = state.find(accountId)
    val isDark = isSystemInDarkTheme()

    var showAliasSheet by remember { mutableStateOf(false) }
    var showRemoveDrawer by remember { mutableStateOf(false) }
    var deleteLocalInvoices by remember { mutableStateOf(false) }

    LaunchedEffect(state.isInitialized, account) {
        if (state.isInitialized && account == null) {
            navigator.pop()
        }
    }

    if (account == null) return

    val isPrimary = state.isPrimary(account.id)
    val statusText = if (account.isSessionValid) "剩餘 ${account.remainingDays} 天" else "憑證已過期"

    ImmersiveScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            PremiumConfigHeader(
                title = account.displayName,
                subtitle = "${account.barcode} · $statusText",
                showOrbWatermark = true
            )

            // 分組一：基本設定
            SettingsSection(title = "基本設定") {
                SettingsTile(
                    icon = Icons.Default.Badge,
                    iconColor = AppColors.primary,
                    title = "帳號別名",
                    subtitle = account.alias.trim().ifBlank { "未設定" },
                    onTap = { showAliasSheet = true }
                )
                SettingsDivider()
                SettingsTile(
                    icon = if (isPrimary) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    iconColor = if (isPrimary) AppColors.warning else AppColors.primary,
                    title = "設為主帳號",
                    subtitle = "桌面小工具預設載具",
                    trailing = {
                        AppSwitch(
                            checked = isPrimary,
                            onCheckedChange = { checked ->
                                if (checked && !isPrimary) {
                                    viewModel.setPrimaryAccount(account.id)
                                }
                            }
                        )
                    }
                )
            }

            // 分組二：同步與憑證
            SettingsSection(title = "同步與憑證") {
                SettingsTile(
                    icon = Icons.Default.Sync,
                    iconColor = if (account.autoSyncEnabled) AppColors.success else AppColors.primary,
                    title = "每日自動記帳",
                    subtitle = "自 ${formatBaselineShort(account.autoSyncBaselineDate)} 起",
                    trailing = {
                        AppSwitch(
                            checked = account.autoSyncEnabled,
                            onCheckedChange = { viewModel.setAutoSyncEnabled(account.id, it) }
                        )
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.Key,
                    iconColor = if (account.isSessionValid) AppColors.primary else AppColors.warning,
                    title = "重新驗證登入",
                    subtitle = if (account.isSessionValid) "刷新憑證效期" else "憑證已過期",
                    onTap = {
                        navigator.push(AppRoute.Login(LoginMode.Reauthenticate(account.id)))
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Default.DeleteOutline,
                    title = "移除載具帳號",
                    subtitle = "清除憑證或本地發票",
                    isDestructive = true,
                    onTap = {
                        deleteLocalInvoices = false
                        showRemoveDrawer = true
                    }
                )
            }

            NavigationBarsSafeSpacer()
        }

        if (showAliasSheet) {
            var aliasInput by remember(account.alias) { mutableStateOf(account.alias) }
            ImmersiveBottomSheet(
                title = "編輯帳號別名",
                onDismiss = { showAliasSheet = false },
                onConfirm = {
                    viewModel.updateAlias(account.id, aliasInput)
                    showAliasSheet = false
                },
                contentTopSpacing = 12.dp,
                bottomPadding = 24.dp
            ) {
                OutlinedTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    placeholder = { Text("例如：私人手機、公務機", fontSize = 14.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.primary,
                        unfocusedBorderColor = Color(0xFFCBD5E1),
                        focusedTextColor = AppColors.textPrimaryLight,
                        unfocusedTextColor = AppColors.textPrimaryLight
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (showRemoveDrawer) {

            SwipeToConfirmDrawer(
                title = "確認移除「${account.displayName}」",
                sliderTitle = if (deleteLocalInvoices) "SLIDE TO OBLITERATE" else "SLIDE TO REMOVE",
                confirmedTitle = if (deleteLocalInvoices) "RELEASE TO DELETE" else "RELEASE TO REMOVE",
                extraContent = {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isDark) AppColors.surfaceDark else AppColors.surfaceLight,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "一併刪除本地發票",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDark) AppColors.textPrimaryDark else AppColors.textPrimaryLight
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "永久清除發票、明細與匯出紀錄",
                                    fontSize = 11.sp,
                                    color = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            AppSwitch(
                                checked = deleteLocalInvoices,
                                onCheckedChange = { deleteLocalInvoices = it }
                            )
                        }
                    }
                },
                onConfirm = {
                    val mode = if (deleteLocalInvoices) {
                        AccountRemovalMode.CREDENTIALS_AND_INVOICES
                    } else {
                        AccountRemovalMode.CREDENTIALS_ONLY
                    }
                    showRemoveDrawer = false
                    viewModel.removeAccount(account.id, mode)
                },
                onDismiss = { showRemoveDrawer = false }
            )
        }
    }
}

private fun formatBaselineShort(baselineDate: String): String {
    if (baselineDate.length != 8) return baselineDate
    return "${baselineDate.substring(4, 6)}/${baselineDate.substring(6, 8)}"
}
