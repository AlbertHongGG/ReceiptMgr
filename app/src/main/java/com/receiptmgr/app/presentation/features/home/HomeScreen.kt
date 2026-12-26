package com.receiptmgr.app.presentation.features.home

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.auth.CarrierAccount
import com.receiptmgr.app.presentation.components.AppSwitch
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.NavigationBarsSafeSpacer
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.SettingsDivider
import com.receiptmgr.app.presentation.components.SettingsSection
import com.receiptmgr.app.presentation.components.SettingsTile
import com.receiptmgr.app.presentation.components.barcode.BarcodeCanvas
import com.receiptmgr.app.presentation.navigation.contract.LocalCupertinoNavigator
import com.receiptmgr.app.presentation.navigation.model.AppRoute
import com.receiptmgr.app.presentation.navigation.model.LoginMode
import com.receiptmgr.app.presentation.notification.NotificationController
import com.receiptmgr.app.presentation.theme.AppColors

@Composable
fun HomeScreen(
    viewModel: HomeViewModel
) {
    val navigator = LocalCupertinoNavigator.current
    val clipboardManager = LocalClipboardManager.current
    val accountsState by viewModel.accountsState.collectAsState()
    val isDark = isSystemInDarkTheme()

    var showAccountSwitcher by remember { mutableStateOf(false) }

    val textPrimary = if (isDark) Color(0xFFE2E8F0) else Color(0xFF0F172A)
    val activeAccount = accountsState.activeAccount

    ImmersiveScaffold {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            PremiumConfigHeader(
                title = "雲端發票",
                subtitle = "CARRIER & INVOICE HUB",
                showOrbWatermark = false,
                actions = {
                    // 純 Icon 帳號切換按鈕（若有過期帳號於右上角顯示極簡警示圓點）
                    IconButton(onClick = { showAccountSwitcher = true }) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.AccountCircle,
                                contentDescription = "切換載具帳號",
                                tint = textPrimary
                            )
                            if (accountsState.hasAnyExpiredAccount) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AppColors.danger)
                                )
                            }
                        }
                    }

                    IconButton(onClick = { navigator.push(AppRoute.Settings) }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "設定",
                            tint = textPrimary
                        )
                    }
                }
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 1. 核心載具條碼大卡（僅顯示當前活躍帳號，版面與單帳號完全一致）
            when {
                activeAccount == null -> {
                    UnauthenticatedBarcodeCard(
                        title = "尚未綁定載具",
                        subtitle = "登入以啟用載具條碼與會話憑證",
                        onLogin = { navigator.push(AppRoute.Login(LoginMode.AddAccount)) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                !activeAccount.isSessionValid -> {
                    UnauthenticatedBarcodeCard(
                        title = "「${activeAccount.displayName}」會話已過期",
                        subtitle = "載具 ${activeAccount.barcode}，請重新登入",
                        onLogin = {
                            navigator.push(AppRoute.Login(LoginMode.Reauthenticate(activeAccount.id)))
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                else -> {
                    CarrierBarcodeCard(
                        account = activeAccount,
                        onCopyBarcode = {
                            clipboardManager.setText(AnnotatedString(activeAccount.barcode))
                            NotificationController.showSuccess("已複製載具條碼")
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. 發票業務服務插槽
            SettingsSection(title = "發票業務") {
                SettingsTile(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    iconColor = AppColors.primary,
                    title = "月分發票明細",
                    subtitle = "查詢載具發票清單與品項明細",
                    onTap = {
                        when {
                            activeAccount == null -> {
                                NotificationController.showWarning("請先登入以啟用發票查詢")
                                navigator.push(AppRoute.Login(LoginMode.AddAccount))
                            }

                            !activeAccount.isSessionValid -> {
                                NotificationController.showWarning("目前帳號憑證已過期，請重新登入")
                                navigator.push(AppRoute.Login(LoginMode.Reauthenticate(activeAccount.id)))
                            }

                            else -> {
                                navigator.push(AppRoute.InvoiceList)
                            }
                        }
                    }
                )
                SettingsDivider()
                SettingsTile(
                    icon = Icons.Outlined.ConfirmationNumber,
                    iconColor = AppColors.primary,
                    title = "中獎號碼",
                    subtitle = "查詢各期開獎號碼與領獎排程",
                    onTap = {
                        when {
                            activeAccount == null -> {
                                NotificationController.showWarning("請先登入以查詢中獎號碼")
                                navigator.push(AppRoute.Login(LoginMode.AddAccount))
                            }

                            !activeAccount.isSessionValid -> {
                                NotificationController.showWarning("目前帳號憑證已過期，請重新登入")
                                navigator.push(AppRoute.Login(LoginMode.Reauthenticate(activeAccount.id)))
                            }

                            else -> {
                                navigator.push(AppRoute.WinningNumbers)
                            }
                        }
                    }
                )
            }

            NavigationBarsSafeSpacer()
        }

        if (showAccountSwitcher) {
            AccountSwitcherSheet(
                state = accountsState,
                onSelectAccount = { accountId ->
                    viewModel.switchAccount(accountId)
                    showAccountSwitcher = false
                },
                onAddAccount = {
                    showAccountSwitcher = false
                    navigator.push(AppRoute.Login(LoginMode.AddAccount))
                },
                onManageAccounts = {
                    showAccountSwitcher = false
                    navigator.push(AppRoute.AccountManagement)
                },
                onDismiss = { showAccountSwitcher = false }
            )
        }
    }
}

/**
 * 手機條碼大卡：結帳時供店員掃描的實用發票載具條碼卡片。
 */
@Composable
private fun CarrierBarcodeCard(
    account: CarrierAccount,
    onCopyBarcode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(20.dp)
    val context = LocalContext.current
    val activity = context as? Activity
    var keepScreenOn by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(keepScreenOn) {
        if (keepScreenOn && activity != null) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val cardHeaderLabel = account.alias.trim().ifBlank { "手機條碼載具" }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                spotColor = if (isDark) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.12f),
                ambientColor = if (isDark) Color.Black.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(if (isDark) AppColors.surfaceDark else Color.White)
            .border(
                width = 1.dp,
                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                shape = shape
            )
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White else AppColors.textPrimaryLight)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = cardHeaderLabel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White else AppColors.textPrimaryLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "有效 • 剩餘 ${account.remainingDays} 天",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) Color.White.copy(alpha = 0.8f) else Color.Black.copy(alpha = 0.7f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                BarcodeCanvas(
                    content = account.barcode,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCopyBarcode)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "複製條碼",
                        modifier = Modifier.size(16.dp),
                        tint = AppColors.secondary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = account.barcode,
                        fontSize = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = if (isDark) Color.White else AppColors.textPrimaryLight
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "恆亮",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    AppSwitch(
                        checked = keepScreenOn,
                        onCheckedChange = { keepScreenOn = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun UnauthenticatedBarcodeCard(
    title: String,
    subtitle: String,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(20.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 8.dp,
                shape = shape,
                spotColor = if (isDark) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.12f),
                ambientColor = if (isDark) Color.Black.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.06f)
            )
            .clip(shape)
            .background(if (isDark) AppColors.surfaceDark else Color.White)
            .border(
                width = 1.dp,
                color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
                shape = shape
            )
            .padding(20.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Key,
                    contentDescription = null,
                    tint = if (isDark) Color.White else AppColors.textPrimaryLight,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color.White else AppColors.textPrimaryLight,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = if (isDark) AppColors.textSecondaryDark else AppColors.textSecondaryLight,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(20.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Color.White else AppColors.textPrimaryLight)
                    .clickable(onClick = onLogin),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "驗證登入 / 綁定載具",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.Black else Color.White
                )
            }
        }
    }
}
