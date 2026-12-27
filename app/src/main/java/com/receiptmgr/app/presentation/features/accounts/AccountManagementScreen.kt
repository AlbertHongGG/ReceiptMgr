package com.receiptmgr.app.presentation.features.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.CarrierAccountRow
import com.receiptmgr.app.presentation.components.ImmersiveScaffold
import com.receiptmgr.app.presentation.components.PremiumConfigHeader
import com.receiptmgr.app.presentation.components.PremiumEmptyState
import com.receiptmgr.app.presentation.components.SettingsSection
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
                                    .clickable {
                                        navigator.push(AppRoute.AccountDetail(account.id))
                                    }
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
    }
}
