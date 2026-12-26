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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRemovalMode
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.presentation.components.AppSwitch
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
                        description = "點擊下方按鈕新增第一組財政部手機載具帳號",
                        icon = Icons.Outlined.AccountCircle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp, bottom = 120.dp)
                    )
                } else {
                    SettingsSection(title = "已連結載具（${state.accounts.size}）") {
                        state.accounts.forEachIndexed { index, account ->
                            if (index > 0) {
                                HorizontalDivider(
                                    color = if (isDark) AppColors.borderDark else AppColors.borderLight,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            AccountListItem(
                                account = account,
                                isActive = state.isActive(account.id),
                                isPrimary = state.isPrimary(account.id),
                                isDark = isDark,
                                onClick = { selectedAccountId = account.id }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "主帳號固定供桌面載具小工具與系統預設對象使用；自動記帳則會於每日排程自動處理所有已啟用帳號。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )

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
                isActive = state.isActive(selectedAccount.id),
                isPrimary = state.isPrimary(selectedAccount.id),
                onSaveAlias = { newAlias ->
                    viewModel.updateAlias(selectedAccount.id, newAlias)
                },
                onSwitchActive = {
                    viewModel.switchActiveAccount(selectedAccount.id)
                    selectedAccountId = null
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

@Composable
private fun AccountListItem(
    account: CarrierAccount,
    isActive: Boolean,
    isPrimary: Boolean,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val textPrimary = if (isDark) AppColors.textPrimaryDark else AppColors.textPrimaryLight
    val textSecondary = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (account.isSessionValid) AppColors.success else AppColors.danger)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = account.displayName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                if (isPrimary) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color.White else AppColors.textPrimaryLight)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "主帳號",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color.Black else Color.White
                        )
                    }
                }

                if (isActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.06f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "檢視中",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = textSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "${account.barcode} · ${account.maskedPhone}",
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = textSecondary
            )

            Spacer(modifier = Modifier.height(3.dp))

            val authText = if (account.isSessionValid) "有效 ${account.remainingDays} 天" else "憑證已過期"
            val syncText = if (account.autoSyncEnabled) {
                "自動記帳開啟（${formatBaselineShort(account.autoSyncBaselineDate)} 起）"
            } else {
                "自動記帳已停用"
            }
            Text(
                text = "$authText · $syncText",
                fontSize = 11.sp,
                color = if (account.isSessionValid) textSecondary else AppColors.danger
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountDetailActionSheet(
    account: CarrierAccount,
    isActive: Boolean,
    isPrimary: Boolean,
    onSaveAlias: (String) -> Unit,
    onSwitchActive: () -> Unit,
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
            // 別名編輯列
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

            // 操作項目卡片
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFFF8FAFC))
                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(16.dp))
            ) {
                if (!isActive) {
                    SheetActionRow(
                        icon = Icons.Outlined.CheckCircle,
                        iconTint = AppColors.primary,
                        title = "切換為目前檢視帳號",
                        subtitle = "首頁條碼與發票清單將切換至此載具",
                        onClick = onSwitchActive
                    )
                    HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(horizontal = 14.dp))
                }

                SheetActionRow(
                    icon = if (isPrimary) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    iconTint = if (isPrimary) AppColors.warning else AppColors.primary,
                    title = if (isPrimary) "目前為主帳號" else "設為主帳號",
                    subtitle = "桌面載具條碼小工具固定顯示主帳號",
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
                            text = "參與每日自動記帳",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.textPrimaryLight
                        )
                        Text(
                            text = "基準日 ${formatBaselineShort(account.autoSyncBaselineDate)} 起之新發票自動匯入",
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
                    subtitle = if (account.isSessionValid) "刷新 180 天憑證效期" else "憑證已過期，點擊重新登入",
                    onClick = onReauthenticate
                )

                HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(horizontal = 14.dp))

                SheetActionRow(
                    icon = Icons.Default.DeleteOutline,
                    iconTint = AppColors.danger,
                    title = "移除此載具帳號",
                    subtitle = "登出並選擇是否保留本地歷史發票",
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
                "將登出「${account.displayName}」並清除憑證，本地已保存的歷史發票仍會保留。"
            AccountRemovalMode.CREDENTIALS_AND_INVOICES ->
                "將登出「${account.displayName}」並永久刪除該帳號底下的本地發票與明細。"
        }
        SwipeToConfirmDrawer(
            title = "確認移除載具帳號",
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
                    title = "僅清除登入憑證（保留歷史發票）",
                    subtitle = "重新登入同一載具後即可再次瀏覽既有發票紀錄",
                    selected = selectedMode == AccountRemovalMode.CREDENTIALS_ONLY,
                    onClick = { onSelectMode(AccountRemovalMode.CREDENTIALS_ONLY) }
                )

                RemovalModeOption(
                    title = "清除憑證並刪除該帳號本地發票",
                    subtitle = "同時移除此帳號底下的發票表頭、品項明細與匯出紀錄",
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
