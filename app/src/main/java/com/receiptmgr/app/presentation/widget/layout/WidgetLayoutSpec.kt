package com.receiptmgr.app.presentation.widget.layout

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 桌面小工具尺寸級距。
 */
enum class WidgetSizeTier {
    /** 精簡橫幅 (如 4×1)：隱藏頂部列，將垂直空間優先分配給條碼 */
    COMPACT_WIDE,

    /** 窄幅卡片 (如 2×2 / 3×2)：隱藏右側副標，縮小水平內距以最大化條碼寬度 */
    NARROW,

    /** 標準卡片 (如 4×2，預設)：三層黃金比例對稱排版 */
    STANDARD,

    /** 寬裕展示卡 (如 4×3 以上)：條碼設高度上限避免拉長變形，保持優雅留白 */
    EXPANDED
}

/**
 * 純邏輯比例佈局規格器。
 * 依據系統實際分配給小工具的 [DpSize] 精確計算各元素尺寸、圓角、字級與固定垂直間距，
 * 避免使用無上限的彈性留白撐開版面，確保實機網格下維持緊湊、對稱且精緻的視覺比例。
 */
data class WidgetLayoutSpec(
    val tier: WidgetSizeTier,
    val cornerRadius: Dp,
    val horizontalPadding: Dp,
    val verticalPadding: Dp,
    val showHeaderRow: Boolean,
    val showBrandBadge: Boolean,
    val useCompactFooter: Boolean,
    val dotSize: Dp,
    val dotToTitleGap: Dp,
    val titleFontSize: TextUnit,
    val brandFontSize: TextUnit,
    val headerToBarcodeGap: Dp,
    val barcodeHeight: Dp,
    val barcodeToFooterGap: Dp,
    val barcodePlateCornerRadius: Dp,
    val barcodePlatePaddingHorizontal: Dp,
    val barcodePlatePaddingVertical: Dp,
    val codeFontSize: TextUnit
) {
    companion object {
        private const val COMPACT_HEIGHT_THRESHOLD_DP = 110f
        private const val NARROW_WIDTH_THRESHOLD_DP = 220f
        private const val EXPANDED_HEIGHT_THRESHOLD_DP = 195f

        fun from(size: DpSize): WidgetLayoutSpec {
            val widthDp = size.width.value.coerceAtLeast(120f)
            val heightDp = size.height.value.coerceAtLeast(60f)

            val tier = when {
                heightDp < COMPACT_HEIGHT_THRESHOLD_DP -> WidgetSizeTier.COMPACT_WIDE
                widthDp < NARROW_WIDTH_THRESHOLD_DP -> WidgetSizeTier.NARROW
                heightDp > EXPANDED_HEIGHT_THRESHOLD_DP -> WidgetSizeTier.EXPANDED
                else -> WidgetSizeTier.STANDARD
            }

            return when (tier) {
                WidgetSizeTier.COMPACT_WIDE -> WidgetLayoutSpec(
                    tier = tier,
                    cornerRadius = 18.dp,
                    horizontalPadding = 14.dp,
                    verticalPadding = 10.dp,
                    showHeaderRow = false,
                    showBrandBadge = false,
                    useCompactFooter = true,
                    dotSize = 6.dp,
                    dotToTitleGap = 6.dp,
                    titleFontSize = 11.sp,
                    brandFontSize = 10.sp,
                    headerToBarcodeGap = 0.dp,
                    barcodeHeight = (heightDp * 0.56f).coerceIn(38f, 54f).dp,
                    barcodeToFooterGap = 6.dp,
                    barcodePlateCornerRadius = 8.dp,
                    barcodePlatePaddingHorizontal = 2.dp,
                    barcodePlatePaddingVertical = 4.dp,
                    codeFontSize = 13.sp
                )

                WidgetSizeTier.NARROW -> WidgetLayoutSpec(
                    tier = tier,
                    cornerRadius = 18.dp,
                    horizontalPadding = 12.dp,
                    verticalPadding = 12.dp,
                    showHeaderRow = true,
                    showBrandBadge = false,
                    useCompactFooter = false,
                    dotSize = 6.dp,
                    dotToTitleGap = 6.dp,
                    titleFontSize = 12.sp,
                    brandFontSize = 10.sp,
                    headerToBarcodeGap = 8.dp,
                    barcodeHeight = (heightDp * 0.42f).coerceIn(50f, 68f).dp,
                    barcodeToFooterGap = 8.dp,
                    barcodePlateCornerRadius = 8.dp,
                    barcodePlatePaddingHorizontal = 2.dp,
                    barcodePlatePaddingVertical = 4.dp,
                    codeFontSize = 15.sp
                )

                WidgetSizeTier.STANDARD -> WidgetLayoutSpec(
                    tier = tier,
                    cornerRadius = 20.dp,
                    horizontalPadding = 16.dp,
                    verticalPadding = 14.dp,
                    showHeaderRow = true,
                    showBrandBadge = true,
                    useCompactFooter = false,
                    dotSize = 7.dp,
                    dotToTitleGap = 8.dp,
                    titleFontSize = 13.sp,
                    brandFontSize = 10.sp,
                    headerToBarcodeGap = (heightDp * 0.065f).coerceIn(8f, 13f).dp,
                    barcodeHeight = (heightDp * 0.45f).coerceIn(60f, 82f).dp,
                    barcodeToFooterGap = (heightDp * 0.065f).coerceIn(8f, 13f).dp,
                    barcodePlateCornerRadius = 10.dp,
                    barcodePlatePaddingHorizontal = 2.dp,
                    barcodePlatePaddingVertical = 5.dp,
                    codeFontSize = 17.sp
                )

                WidgetSizeTier.EXPANDED -> WidgetLayoutSpec(
                    tier = tier,
                    cornerRadius = 22.dp,
                    horizontalPadding = 20.dp,
                    verticalPadding = 18.dp,
                    showHeaderRow = true,
                    showBrandBadge = true,
                    useCompactFooter = false,
                    dotSize = 8.dp,
                    dotToTitleGap = 8.dp,
                    titleFontSize = 14.sp,
                    brandFontSize = 11.sp,
                    headerToBarcodeGap = 14.dp,
                    barcodeHeight = (heightDp * 0.42f).coerceIn(72f, 96f).dp,
                    barcodeToFooterGap = 14.dp,
                    barcodePlateCornerRadius = 12.dp,
                    barcodePlatePaddingHorizontal = 4.dp,
                    barcodePlatePaddingVertical = 6.dp,
                    codeFontSize = 19.sp
                )
            }
        }
    }
}
