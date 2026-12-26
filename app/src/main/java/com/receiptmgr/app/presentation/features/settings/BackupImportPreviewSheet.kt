package com.receiptmgr.app.presentation.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.receiptmgr.app.domain.model.backup.BackupImportPreview
import com.receiptmgr.app.presentation.components.ImmersiveBottomSheet
import com.receiptmgr.app.presentation.theme.AppColors

/**
 * 備份檔案匯入前預覽確認抽屜。
 * 顯示檔案內發票張數、含明細筆數與期別範圍，右上角確認後執行 ACID 無損合併。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupImportPreviewSheet(
    preview: BackupImportPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ImmersiveBottomSheet(
        title = "匯入備份確認",
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        contentTopSpacing = 12.dp,
        bottomPadding = 24.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFF8FAFC), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PreviewMetricRow(label = "涵蓋載具帳號", value = "${preview.accountCount} 組")
            PreviewMetricRow(label = "發票總數", value = "${preview.totalInvoices} 張")
            PreviewMetricRow(label = "含完整明細", value = "${preview.detailedInvoices} 張")
            when {
                preview.startPeriodLabel == null -> {
                    PreviewMetricRow(label = "涵蓋期別", value = "未指定")
                }

                preview.startPeriodLabel == preview.endPeriodLabel -> {
                    PreviewMetricRow(label = "涵蓋期別", value = preview.startPeriodLabel)
                }

                else -> {
                    PreviewMetricRow(label = "起始期別", value = preview.startPeriodLabel)
                    PreviewMetricRow(label = "結束期別", value = preview.endPeriodLabel ?: preview.startPeriodLabel)
                }
            }
        }
    }
}

@Composable
private fun PreviewMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = AppColors.textSecondaryLight
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.textPrimaryLight
        )
    }
}
