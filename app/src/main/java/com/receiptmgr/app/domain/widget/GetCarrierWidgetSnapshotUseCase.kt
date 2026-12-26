package com.receiptmgr.app.domain.widget

import com.receiptmgr.app.domain.barcode.BarcodeEncoder
import com.receiptmgr.app.domain.repository.AccountRepository

/**
 * 讀取系統指定之「主帳號」並投影為桌面小工具展示狀態。
 * 只要主帳號存在合法載具條碼即回傳 [CarrierWidgetSnapshot.Ready]，不受前台切換檢視帳號或憑證過期影響。
 */
class GetCarrierWidgetSnapshotUseCase(
    private val accountRepository: AccountRepository,
    private val barcodeEncoder: BarcodeEncoder
) {
    suspend operator fun invoke(): CarrierWidgetSnapshot {
        val primaryAccount = accountRepository.getPrimaryAccount()
            ?: return CarrierWidgetSnapshot.Unauthenticated
        val normalizedBarcode = primaryAccount.barcode.trim().uppercase()
        if (normalizedBarcode.isBlank() || !barcodeEncoder.isValid(normalizedBarcode)) {
            return CarrierWidgetSnapshot.Unauthenticated
        }
        return CarrierWidgetSnapshot.Ready(barcode = normalizedBarcode)
    }
}
