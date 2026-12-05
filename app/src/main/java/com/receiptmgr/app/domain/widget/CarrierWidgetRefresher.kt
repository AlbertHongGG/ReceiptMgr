package com.receiptmgr.app.domain.widget

/**
 * 桌面小工具刷新埠介面 (DIP Port)。
 * 供領域/資料層於登入或登出後通知桌面小工具同步狀態，而不反向依賴 Glance 框架。
 */
interface CarrierWidgetRefresher {
    suspend fun refreshAll()
}
