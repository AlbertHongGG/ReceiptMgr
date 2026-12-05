package com.receiptmgr.app.presentation.widget.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.receiptmgr.app.domain.barcode.BarcodeEncoder
import com.receiptmgr.app.domain.barcode.code39.Code39Encoder
import kotlin.math.ceil

/**
 * 桌面小工具專用的高銳利條碼點陣圖渲染器。
 *
 * 1. 100% 重用領域層 [BarcodeEncoder] 產生幾何模型，零重複編碼邏輯。
 * 2. 採用整數像素模組寬度對齊 (Integer Module Pixel-Snapping) 並關閉抗鋸齒，
 *    且 Bitmap 寬度嚴格等於 `totalUnits * modulePx`，完全消除多餘餘數白邊，
 *    確保條碼在容器內飽滿展開且維持嚴格 2:1 寬窄比。
 * 3. 使用 [Bitmap.Config.RGB_565] 並嚴格限制最大像素尺寸，避免觸發 RemoteViews Binder 記憶體上限。
 */
class BarcodeBitmapRenderer(
    private val encoder: BarcodeEncoder = Code39Encoder(quietZoneUnits = DEFAULT_WIDGET_QUIET_ZONE_UNITS)
) {
    companion object {
        const val DEFAULT_WIDGET_QUIET_ZONE_UNITS = 8
        private const val MAX_BITMAP_WIDTH_PX = 1080
        private const val MIN_BITMAP_HEIGHT_PX = 48
        private const val MAX_BITMAP_HEIGHT_PX = 240
        private const val MIN_MODULE_WIDTH_PX = 2
    }

    fun render(
        content: String,
        targetWidthPx: Int,
        targetHeightPx: Int
    ): Bitmap? {
        if (!encoder.isValid(content)) return null

        val pattern = encoder.encode(content)
        val totalUnits = pattern.totalUnits
        if (totalUnits <= 0) return null

        val safeTargetWidth = targetWidthPx.coerceIn(totalUnits * MIN_MODULE_WIDTH_PX, MAX_BITMAP_WIDTH_PX)
        val safeTargetHeight = targetHeightPx.coerceIn(MIN_BITMAP_HEIGHT_PX, MAX_BITMAP_HEIGHT_PX)

        val maxSupportedModulePx = (MAX_BITMAP_WIDTH_PX / totalUnits).coerceAtLeast(MIN_MODULE_WIDTH_PX)
        val desiredModulePx = ceil(safeTargetWidth.toDouble() / totalUnits).toInt()
        val modulePx = desiredModulePx.coerceIn(MIN_MODULE_WIDTH_PX, maxSupportedModulePx)

        val bitmapWidthPx = totalUnits * modulePx
        val bitmap = Bitmap.createBitmap(bitmapWidthPx, safeTargetHeight, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val barPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
            isFilterBitmap = false
        }

        var currentX = (pattern.quietZoneUnits * modulePx).toFloat()
        val heightFloat = safeTargetHeight.toFloat()

        for (element in pattern.elements) {
            val elementWidthPx = (element.unitWidth * modulePx).toFloat()
            if (element.isBar) {
                canvas.drawRect(
                    currentX,
                    0f,
                    currentX + elementWidthPx,
                    heightFloat,
                    barPaint
                )
            }
            currentX += elementWidthPx
        }

        return bitmap
    }
}
