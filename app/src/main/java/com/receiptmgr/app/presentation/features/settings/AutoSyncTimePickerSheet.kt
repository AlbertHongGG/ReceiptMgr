package com.receiptmgr.app.presentation.features.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.theme.AppColors

/**
 * 每日自動排程執行時間選擇抽屜。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoSyncTimePickerSheet(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )

    ImmersiveBottomSheet(
        title = "排程執行時間",
        onDismiss = onDismiss,
        onConfirm = {
            onConfirm(timePickerState.hour, timePickerState.minute)
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TimeInput(
                state = timePickerState,
                colors = TimePickerDefaults.colors(
                    timeSelectorSelectedContainerColor = AppColors.primary,
                    timeSelectorSelectedContentColor = Color.White,
                    timeSelectorUnselectedContainerColor = Color(0xFFF1F5F9),
                    timeSelectorUnselectedContentColor = AppColors.textPrimaryLight
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
