package com.receiptmgr.app.presentation.widget.theme

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider

/**
 * 桌面小工具專用的深淺色主題調色盤，對齊 AppColors 與系統日夜間模式。
 */
object WidgetTheme {
    val textPrimary: ColorProvider = ColorProvider(
        day = Color(0xFF0F172A),
        night = Color(0xFFFFFFFF)
    )

    val textSecondary: ColorProvider = ColorProvider(
        day = Color(0xB864748B),
        night = Color(0xB894A3B8)
    )
}
