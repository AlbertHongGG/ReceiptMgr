package com.receiptmgr.app.domain.widget

/**
 * 桌面載具條碼小工具之最小必要展示狀態投影 (UI Projection)。
 * 不包含任何敏感登入憑證 (token / skey / iv)，亦不受會話過期影響。
 */
sealed interface CarrierWidgetSnapshot {
    /**
     * 已綁定有效載具條碼，可於桌面呈現條碼。
     */
    data class Ready(val barcode: String) : CarrierWidgetSnapshot

    /**
     * 尚未綁定載具或無合法條碼內容，顯示引導登入畫面。
     */
    data object Unauthenticated : CarrierWidgetSnapshot
}
