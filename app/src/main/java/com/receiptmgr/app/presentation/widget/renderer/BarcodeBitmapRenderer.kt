package com.receiptmgr.app.presentation.widget.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.receiptmgr.app.domain.barcode.BarcodeEncoder
import com.receiptmgr.app.domain.barcode.code39.Code39Encoder

/**
 * 桌面小工具專用的高銳利條碼點陣圖渲染器。
 *
 * 1. 100% 重用領域層 [BarcodeEncoder] 產生幾何模型，零重複編碼邏輯。
 * 2. 採用整數像素模組寬度對齊 (Integer Module Pixel-Snapping) 並關閉抗鋸齒，
 *    杜絕縮放插值造成的邊緣模糊，確保光學／雷射掃描槍 100% 辨識率。
 * 3. 使用 [Bitmap.Config.RGB_565] 並嚴格限制最大像素尺寸，避免觸發 RemoteViews Binder 記憶體上限。
 */
class BarcodeBitmapRenderer(
    private val encoder: BarcodeEncoder = Code39Encoder.Default
) {
    companion object {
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

        val minRequiredWidth = totalUnits * MIN_MODULE_WIDTH_PX
        val safeTargetWidth = targetWidthPx.coerceIn(minRequiredWidth, MAX_BITMAP_WIDTH_PX)
        val safeTargetHeight = targetHeightPx.coerceIn(MIN_BITMAP_HEIGHT_PX, MAX_BITMAP_HEIGHT_PX)

        val modulePx = (safeTargetWidth / totalUnits).coerceAtLeast(MIN_MODULE_WIDTH_PX)
        val drawnWidthPx = totalUnits * modulePx
        val bitmapWidthPx = safeTargetWidth.coerceAtLeast(drawnWidthPx)
        val horizontalPaddingPx = (bitmapWidthPx - drawnWidthPx) / 2f

        val bitmap = Bitmap.createBitmap(bitmapWidthPx, safeTargetHeight, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val barPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
            isFilterBitmap = false
        }

        var currentX = horizontalPaddingPx + (pattern.quietZoneUnits * modulePx)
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
