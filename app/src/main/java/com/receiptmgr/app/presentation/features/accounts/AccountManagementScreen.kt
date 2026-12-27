package com.receiptmgr.app.presentation.features.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.presentation.components.AppSwitch
import com.receiptmgr.app.presentation.components.CarrierAccountRow
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.PremiumEmptyState
import com.receiptmgr.app.presentation.components.SettingsSection
import com.receiptmgr.app.presentation.components.SwipeToConfirmDrawer
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.navigation.model.LoginMode
import com.receiptmgr.app.presentation.theme.AppColors

@Composable
fun AccountManagementScreen(
    viewModel: AccountManagementViewModel
) {
    val navigator = LocalCupertinoNavigator.current
    val state by viewModel.accountsState.collectAsState()
    val isDark = isSystemInDarkTheme()
    val textSecondary = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight

    var selectedAccountId by remember { mutableStateOf<AccountId?>(null) }
    var pendingRemovalAccount by remember { mutableStateOf<CarrierAccount?>(null) }
    var selectedRemovalMode by remember { mutableStateOf(AccountRemovalMode.CREDENTIALS_ONLY) }

    val selectedAccount = selectedAccountId?.let { state.find(it) }

    ImmersiveScaffold {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                PremiumConfigHeader(
                    title = "載具帳號管理",
                    subtitle = "MULTI-ACCOUNT REGISTRY"
                )

                if (state.accounts.isEmpty()) {
                    PremiumEmptyState(
                        title = "尚未綁定載具",
                        description = "點擊下方按鈕新增財政部手機載具帳號",
                        icon = Icons.Outlined.AccountCircle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp, bottom = 120.dp)
                    )
                } else {
                    SettingsSection(title = "已連結載具") {
                        state.accounts.forEachIndexed { index, account ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = if (isDark) AppColors.borderDark else AppColors.borderLight,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            CarrierAccountRow(
                                account = account,
                                isPrimary = state.isPrimary(account.id),
                                isDark = isDark,
                                modifier = Modifier
                                    .clickable { selectedAccountId = account.id }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                trailing = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(120.dp))
                }
            }

            // 底部懸浮新增按鈕
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .shadow(
                            elevation = 12.dp,
                            shape = RoundedCornerShape(26.dp),
                            spotColor = if (isDark) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.22f)
                        )
                        .clip(RoundedCornerShape(26.dp))
                        .background(if (isDark) Color.White else AppColors.textPrimaryLight)
                        .clickable {
                            navigator.push(AppRoute.Login(LoginMode.AddAccount))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.PersonAddAlt,
                            contentDescription = "新增載具帳號",
                            tint = if (isDark) Color.Black else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "新增載具帳號",
                            color = if (isDark) Color.Black else Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (selectedAccount != null) {
            AccountDetailActionSheet(
                account = selectedAccount,
                isPrimary = state.isPrimary(selectedAccount.id),
                onSaveAlias = { newAlias ->
                    viewModel.updateAlias(selectedAccount.id, newAlias)
                },
                onSetPrimary = {
                    viewModel.setPrimaryAccount(selectedAccount.id)
                },
                onToggleAutoSync = { enabled ->
                    viewModel.setAutoSyncEnabled(selectedAccount.id, enabled)
                },
                onReauthenticate = {
                    val targetId = selectedAccount.id
                    selectedAccountId = null
                    navigator.push(AppRoute.Login(LoginMode.Reauthenticate(targetId)))
                },
                onRequestRemove = {
                    pendingRemovalAccount = selectedAccount
                    selectedRemovalMode = AccountRemovalMode.CREDENTIALS_ONLY
                    selectedAccountId = null
                },
                onDismiss = { selectedAccountId = null }
            )
        }

        pendingRemovalAccount?.let { target ->
            RemoveAccountModeDialog(
                account = target,
                selectedMode = selectedRemovalMode,
                onSelectMode = { selectedRemovalMode = it },
                onConfirm = {
                    viewModel.removeAccount(target.id, selectedRemovalMode)
                    pendingRemovalAccount = null
                },
                onDismiss = { pendingRemovalAccount = null }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountDetailActionSheet(
    account: CarrierAccount,
    isPrimary: Boolean,
    onSaveAlias: (String) -> Unit,
    onSetPrimary: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onReauthenticate: () -> Unit,
    onRequestRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var aliasInput by remember(account.id, account.alias) { mutableStateOf(account.alias) }

    ImmersiveBottomSheet(
        title = account.barcode,
        onDismiss = onDismiss,
        contentTopSpacing = 12.dp,
        bottomPadding = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = aliasInput,
                    onValueChange = { aliasInput = it },
                    label = { Text("帳號別名", fontSize = 12.sp) },
                    placeholder = { Text("例如：私人手機、公務機", fontSize = 13.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.primary,
                        unfocusedBorderColor = Color(0xFFCBD5E1)
                    ),
                    modifier = Modifier.weight(1f)
                )

                Box(
                    modifier = Modifier
                        .height(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppColors.textPrimaryLight)
                        .clickable { onSaveAlias(aliasInput) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "儲存",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF8FAFC))
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
            ) {
                SheetActionRow(
                    icon = if (isPrimary) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    iconTint = if (isPrimary) AppColors.warning else AppColors.primary,
                    title = if (isPrimary) "目前為主帳號" else "設為主帳號",
                    subtitle = "桌面小工具預設載具",
                    onClick = if (isPrimary) null else onSetPrimary
                )

                HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(horizontal = 14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        tint = if (account.autoSyncEnabled) AppColors.success else AppColors.textSecondaryLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "每日自動記帳",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.textPrimaryLight
                        )
                        Text(
                            text = "自 ${formatBaselineShort(account.autoSyncBaselineDate)} 起",
                            fontSize = 11.sp,
                            color = AppColors.textSecondaryLight
                        )
                    }
                    AppSwitch(
                        checked = account.autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync
                    )
                }

                HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(horizontal = 14.dp))

                SheetActionRow(
                    icon = Icons.Default.Key,
                    iconTint = AppColors.primary,
                    title = "重新驗證登入",
                    subtitle = if (account.isSessionValid) "刷新憑證效期" else "憑證已過期",
                    onClick = onReauthenticate
                )

                HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(horizontal = 14.dp))

                SheetActionRow(
                    icon = Icons.Default.DeleteOutline,
                    iconTint = AppColors.danger,
                    title = "移除帳號",
                    subtitle = "登出並管理本地資料",
                    titleColor = AppColors.danger,
                    onClick = onRequestRemove
                )
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    titleColor: Color = AppColors.textPrimaryLight,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.textSecondaryLight
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoveAccountModeDialog(
    account: CarrierAccount,
    selectedMode: AccountRemovalMode,
    onSelectMode: (AccountRemovalMode) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var readyToSwipe by remember(account.id) { mutableStateOf(false) }

    if (readyToSwipe) {
        val desc = when (selectedMode) {
            AccountRemovalMode.CREDENTIALS_ONLY ->
                "登出「${account.displayName}」，保留本地發票紀錄。"
            AccountRemovalMode.CREDENTIALS_AND_INVOICES ->
                "登出「${account.displayName}」，並永久刪除該帳號本地發票。"
        }
        SwipeToConfirmDrawer(
            title = "確認移除帳號",
            description = desc,
            sliderTitle = "SLIDE TO REMOVE",
            onConfirm = onConfirm,
            onDismiss = onDismiss
        )
    } else {
        ImmersiveBottomSheet(
            title = "選擇移除方式",
            onDismiss = onDismiss,
            contentTopSpacing = 12.dp,
            bottomPadding = 24.dp
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RemovalModeOption(
                    title = "僅清除憑證",
                    subtitle = "保留本地歷史發票紀錄",
                    selected = selectedMode == AccountRemovalMode.CREDENTIALS_ONLY,
                    onClick = { onSelectMode(AccountRemovalMode.CREDENTIALS_ONLY) }
                )

                RemovalModeOption(
                    title = "清除憑證與本地發票",
                    subtitle = "一併刪除發票、明細與匯出紀錄",
                    selected = selectedMode == AccountRemovalMode.CREDENTIALS_AND_INVOICES,
                    onClick = { onSelectMode(AccountRemovalMode.CREDENTIALS_AND_INVOICES) }
                )

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppColors.danger)
                        .clickable { readyToSwipe = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "下一步：滑動確認移除",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun RemovalModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Color(0xFFF1F5F9) else Color(0xFFF8FAFC))
            .border(
                width = 1.dp,
                color = if (selected) AppColors.textPrimaryLight.copy(alpha = 0.35f) else Color(0xFFE2E8F0),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.textPrimaryLight
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = AppColors.textSecondaryLight
            )
        }
    }
}

private fun formatBaselineShort(baselineDate: String): String {
    if (baselineDate.length != 8) return baselineDate
    return "${baselineDate.substring(4, 6)}/${baselineDate.substring(6, 8)}"
}
