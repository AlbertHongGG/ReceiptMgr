package com.receiptmgr.app.presentation.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.PersonAddAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.auth.AccountId
import com.receiptmgr.app.domain.model.auth.AccountRegistryState
import com.receiptmgr.app.presentation.components.CarrierAccountRow
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.theme.AppColors

/**
 * 首頁右上角點擊彈出之多載具帳號切換抽屜面板（專責切換目前檢視帳號）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSwitcherSheet(
    state: AccountRegistryState,
    onSelectAccount: (AccountId) -> Unit,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
    onDismiss: () -> Unit
) {
    ImmersiveBottomSheet(
        title = "切換載具帳號",
        onDismiss = onDismiss,
        contentTopSpacing = 12.dp,
        bottomPadding = 20.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.accounts.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFF8FAFC))
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "尚未綁定任何載具帳號",
                        fontSize = 14.sp,
                        color = AppColors.textSecondaryLight
                    )
                }
            } else {
                state.accounts.forEach { account ->
                    val isActive = state.isActive(account.id)
                    val shape = RoundedCornerShape(16.dp)
                    val bgColor = if (isActive) Color(0xFFF1F5F9) else Color(0xFFF8FAFC)
                    val borderColor = if (isActive) {
                        AppColors.textPrimaryLight.copy(alpha = 0.25f)
                    } else {
                        Color(0xFFE2E8F0)
                    }

                    CarrierAccountRow(
                        account = account,
                        isPrimary = state.isPrimary(account.id),
                        isDark = false,
                        modifier = Modifier
                            .clip(shape)
                            .background(bgColor)
                            .border(width = 1.dp, color = borderColor, shape = shape)
                            .clickable { onSelectAccount(account.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        trailing = if (isActive) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "目前使用中",
                                    tint = AppColors.textPrimaryLight,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            null
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(color = Color(0xFFE2E8F0), thickness = 1.dp)
            Spacer(modifier = Modifier.height(4.dp))

            DrawerActionTile(
                icon = Icons.Outlined.PersonAddAlt,
                label = "新增載具帳號",
                onClick = onAddAccount
            )

            DrawerActionTile(
                icon = Icons.Outlined.ManageAccounts,
                label = "管理載具帳號",
                onClick = onManageAccounts
            )
        }
    }
}

@Composable
private fun DrawerActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AppColors.textPrimaryLight,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.textPrimaryLight
        )
    }
}
