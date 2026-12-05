package com.receiptmgr.app.presentation.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.receiptmgr.app.domain.widget.CarrierWidgetRefresher

/**
 * 透過 Jetpack Glance 更新所有已加入桌面之載具條碼小工具。
 */
class GlanceCarrierWidgetRefresher(
    private val context: Context
) : CarrierWidgetRefresher {
    override suspend fun refreshAll() {
        CarrierBarcodeWidget().updateAll(context)
    }
}
