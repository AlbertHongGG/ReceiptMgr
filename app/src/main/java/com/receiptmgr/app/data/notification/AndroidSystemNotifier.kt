package com.receiptmgr.app.data.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.receiptmgr.app.MainActivity
import com.receiptmgr.app.R
import com.receiptmgr.app.data.storage.NotificationLogManager
import com.receiptmgr.app.domain.model.autosync.AutoSyncRunResult
import com.receiptmgr.app.domain.model.autosync.AutoSyncTriggerSource
import com.receiptmgr.app.domain.model.common.NotificationType
import com.receiptmgr.app.domain.service.SystemNotifier

/**
 * Android 系統通知實作：負責背景多帳號自動同步結果之通知列推播，並同步寫入 App 通知日誌。
 */
class AndroidSystemNotifier(
    private val context: Context,
    private val notificationLogManager: NotificationLogManager
) : SystemNotifier {

    companion object {
        const val CHANNEL_ID = "daily_auto_sync_channel"
        private const val CHANNEL_NAME = "每日自動記帳通知"
        private const val CHANNEL_DESCRIPTION = "每日定時檢查多載具發票、本地備份與自動匯入記帳軟體的執行結果通知"
        private const val NOTIFICATION_ID_AUTO_SYNC = 41001
    }

    private val notificationManager: NotificationManager by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun ensureChannelsCreated() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESCRIPTION
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun notifyAutoSyncResult(
        result: AutoSyncRunResult,
        triggerSource: AutoSyncTriggerSource
    ) {
        val summary = result.toSummaryMessage()

        val logType = when (result) {
            is AutoSyncRunResult.Success -> NotificationType.SUCCESS
            is AutoSyncRunResult.PartialSuccess -> NotificationType.WARNING
            is AutoSyncRunResult.NoNewInvoices -> NotificationType.INFO
            is AutoSyncRunResult.SkippedDisabled,
            is AutoSyncRunResult.SkippedNoAccounts -> NotificationType.INFO
            is AutoSyncRunResult.SkippedSessionExpired -> NotificationType.WARNING
            is AutoSyncRunResult.Failed -> NotificationType.ERROR
        }
        notificationLogManager.logNotification(logType, "[自動記帳] $summary")

        val shouldPostOsNotification = when (result) {
            is AutoSyncRunResult.SkippedDisabled -> false
            is AutoSyncRunResult.SkippedNoAccounts,
            is AutoSyncRunResult.NoNewInvoices -> triggerSource == AutoSyncTriggerSource.MANUAL
            is AutoSyncRunResult.Success,
            is AutoSyncRunResult.PartialSuccess,
            is AutoSyncRunResult.SkippedSessionExpired,
            is AutoSyncRunResult.Failed -> true
        }
        if (!shouldPostOsNotification) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        ensureChannelsCreated()

        val title = when (result) {
            is AutoSyncRunResult.Success -> "發票自動記帳完成"
            is AutoSyncRunResult.PartialSuccess -> "發票自動記帳部分異常"
            is AutoSyncRunResult.NoNewInvoices -> "發票檢查完成"
            is AutoSyncRunResult.SkippedNoAccounts -> "無啟用自動記帳的載具"
            is AutoSyncRunResult.SkippedSessionExpired -> "自動記帳已暫停（請重新登入）"
            is AutoSyncRunResult.Failed -> "發票自動記帳失敗"
            is AutoSyncRunResult.SkippedDisabled -> return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_AUTO_SYNC,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager.notify(NOTIFICATION_ID_AUTO_SYNC, notification)
    }
}
