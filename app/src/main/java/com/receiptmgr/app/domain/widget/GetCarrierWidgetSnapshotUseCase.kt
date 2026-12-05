package com.receiptmgr.app.domain.widget

import com.receiptmgr.app.data.storage.SessionDataSource
import com.receiptmgr.app.domain.barcode.BarcodeEncoder

/**
 * 讀取本地會話並投影為桌面小工具展示狀態之 UseCase。
 * 只要本地存在合法載具條碼即回傳 [CarrierWidgetSnapshot.Ready]，不受帳號會話是否過期影響。
 */
class GetCarrierWidgetSnapshotUseCase(
    private val sessionDataSource: SessionDataSource,
    private val barcodeEncoder: BarcodeEncoder
) {
    suspend operator fun invoke(): CarrierWidgetSnapshot {
        val session = sessionDataSource.getSession() ?: return CarrierWidgetSnapshot.Unauthenticated
        val normalizedBarcode = session.barcode.trim().uppercase()
        if (normalizedBarcode.isBlank() || !barcodeEncoder.isValid(normalizedBarcode)) {
            return CarrierWidgetSnapshot.Unauthenticated
        }
        return CarrierWidgetSnapshot.Ready(barcode = normalizedBarcode)
    }
}
