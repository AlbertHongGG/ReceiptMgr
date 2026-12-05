package com.receiptmgr.app.presentation.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * 系統 AppWidget 廣播接收器入口。
 */
class CarrierBarcodeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CarrierBarcodeWidget()
}
