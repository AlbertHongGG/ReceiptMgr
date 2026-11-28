package com.receiptmgr.app.presentation.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.components.LoopingWheelPicker
import com.receiptmgr.app.presentation.theme.AppColors
import java.util.Locale

/**
 * 每日自動排程執行時間選擇抽屜（緊湊型 EquityTracker 風格無限滾輪）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoSyncTimePickerSheet(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val hours = remember { List(24) { String.format(Locale.US, "%02d", it) } }
    val minutes = remember { List(60) { String.format(Locale.US, "%02d", it) } }

    var selectedHour by remember(initialHour) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var selectedMinute by remember(initialMinute) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    val itemHeight = 44.dp
    val wheelHeight = 190.dp

    ImmersiveBottomSheet(
        title = "排程執行時間",
        onDismiss = onDismiss,
        onConfirm = { onConfirm(selectedHour, selectedMinute) },
        contentTopSpacing = 10.dp,
        bottomPadding = 20.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(wheelHeight)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            // 中央固定選取膠囊
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        color = Color.Black.copy(alpha = 0.045f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = Color.Black.copy(alpha = 0.06f),
                        shape = RoundedCornerShape(16.dp)
                    )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LoopingWheelPicker(
                    items = hours,
                    initialIndex = selectedHour,
                    onSelectedIndexChanged = { selectedHour = it },
                    itemHeight = itemHeight,
                    wheelHeight = wheelHeight,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.textPrimaryLight.copy(alpha = 0.45f),
                    modifier = Modifier.padding(bottom = 2.dp)
                )

                LoopingWheelPicker(
                    items = minutes,
                    initialIndex = selectedMinute,
                    onSelectedIndexChanged = { selectedMinute = it },
                    itemHeight = itemHeight,
                    wheelHeight = wheelHeight,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
