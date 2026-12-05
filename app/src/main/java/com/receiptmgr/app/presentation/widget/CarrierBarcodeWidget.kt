package com.receiptmgr.app.presentation.widget

import android.content.Context
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.receiptmgr.app.ReceiptMgrApplication
import com.receiptmgr.app.domain.widget.CarrierWidgetSnapshot
import com.receiptmgr.app.presentation.widget.layout.WidgetLayoutSpec
import com.receiptmgr.app.presentation.widget.ui.CarrierBarcodeWidgetContent

/**
 * 桌面載具條碼小工具主體 (Jetpack Glance)。
 * 採用 [SizeMode.Exact]，依據系統分配的實際尺寸動態計算排版比例與像素對齊條碼。
 */
class CarrierBarcodeWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as ReceiptMgrApplication).appContainer
        val snapshot = container.getCarrierWidgetSnapshotUseCase()
        val renderer = container.barcodeBitmapRenderer
        val density = context.resources.displayMetrics.density

        provideContent {
            val size = LocalSize.current
            val spec = WidgetLayoutSpec.from(size)
            val barcodeBitmap = remember(snapshot, size, density) {
                when (snapshot) {
                    is CarrierWidgetSnapshot.Ready -> {
                        val contentWidthDp = (
                            size.width.value -
                                (spec.horizontalPadding.value * 2f) -
                                (spec.barcodePlatePaddingHorizontal.value * 2f)
                            ).coerceAtLeast(120f)
                        val contentHeightDp = (
                            spec.barcodeHeight.value -
                                (spec.barcodePlatePaddingVertical.value * 2f)
                            ).coerceAtLeast(32f)
                        renderer.render(
                            content = snapshot.barcode,
                            targetWidthPx = (contentWidthDp * density).toInt(),
                            targetHeightPx = (contentHeightDp * density).toInt()
                        )
                    }

                    is CarrierWidgetSnapshot.Unauthenticated -> null
                }
            }

            CarrierBarcodeWidgetContent(
                snapshot = snapshot,
                spec = spec,
                barcodeBitmap = barcodeBitmap
            )
        }
    }
}
