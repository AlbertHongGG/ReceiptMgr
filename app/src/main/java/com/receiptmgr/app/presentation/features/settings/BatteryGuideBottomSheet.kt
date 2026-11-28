package com.receiptmgr.app.presentation.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.theme.AppColors

/**
 * 電池最佳化狀態與雙向切換引導抽屜。
 * 右上角統一提供精緻圓形操作鈕：
 * - 受限制時：點擊直接請求設為無限制
 * - 已無限制時：點擊開啟系統應用程式電池設定頁，可隨時切回受限制 / 最佳化
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryGuideBottomSheet(
    isUnrestricted: Boolean,
    onRequestUnrestricted: () -> Unit,
    onOpenSystemBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    ImmersiveBottomSheet(
        title = "電池最佳化",
        onDismiss = onDismiss,
        contentTopSpacing = 12.dp,
        bottomPadding = 28.dp,
        trailingAction = {
            IconButton(
                onClick = if (isUnrestricted) onOpenSystemBatterySettings else onRequestUnrestricted,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = if (isUnrestricted) Icons.Rounded.Tune else Icons.Rounded.BatteryChargingFull,
                    contentDescription = if (isUnrestricted) "前往系統調整電池設定" else "啟用無限制",
                    tint = if (isUnrestricted) AppColors.primary else AppColors.success,
                    modifier = Modifier.size(26.dp)
                )
            }
        },
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DualRingBadge(isUnrestricted = isUnrestricted)

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = if (isUnrestricted) "已設置為無限制" else "背景執行受限制",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.textPrimaryLight,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (isUnrestricted) {
                    "排程可於休眠時準時執行"
                } else {
                    "避免深度休眠延遲每日排程"
                },
                fontSize = 13.sp,
                color = AppColors.textSecondaryLight,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
        }
    }
}

@Composable
private fun DualRingBadge(isUnrestricted: Boolean) {
    val outerColor = if (isUnrestricted) Color(0xFFDCFCE7) else Color(0xFFFEF3C7)
    val innerColor = if (isUnrestricted) Color(0xFFBBF7D0) else Color(0xFFFDE68A)
    val iconTint = if (isUnrestricted) Color(0xFF16A34A) else Color(0xFFD97706)
    val iconVector = if (isUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.BatteryAlert

    Box(
        modifier = Modifier
            .size(72.dp)
            .background(outerColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .background(innerColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
