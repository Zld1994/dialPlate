package com.dialplate.cgmbridge.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.ProcessedReading
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BridgeNotifications {

    const val CHANNEL_KEEPALIVE = "bridge_keepalive"
    const val CHANNEL_DISCONNECT = "cgm_disconnect_alert"
    const val ID_KEEPALIVE = 1001
    const val ID_DISCONNECT = 1002

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val keepAlive = NotificationChannel(
            CHANNEL_KEEPALIVE,
            "后台保活状态（静默）",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "用于保持血糖同步与本地接收服务后台运行，不会触发手表震动"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }

        val disconnect = NotificationChannel(
            CHANNEL_DISCONNECT,
            "血糖数据断联提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "当连续超过设定时间未抓到新血糖数据时发送一次断联提醒"
            enableVibration(true)
        }

        manager.createNotificationChannel(keepAlive)
        manager.createNotificationChannel(disconnect)
    }

    fun hasPostNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildKeepAliveNotification(
        context: Context,
        reading: ProcessedReading?,
        prefs: BridgePrefs
    ): Notification {
        ensureChannels(context)
        val title = if (reading != null) {
            "表盘血糖：${reading.formattedTitle}"
        } else {
            "dialPlate 血糖桥接运行中"
        }

        val nsText = if (prefs.nightscoutEnabled) "NS:${prefs.nightscoutPort}" else "NS关闭"
        val text = if (reading != null) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(reading.timestampMs))
            "更新 $timeStr · ${reading.source.displayName} · $nsText"
        } else {
            "等待欧态通知 / 本地广播 / $nsText"
        }

        return NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_stat_glucose)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(launchMainPendingIntent(context, 0))
            .build()
    }

    fun updateKeepAliveIfActive(
        context: Context,
        reading: ProcessedReading?,
        prefs: BridgePrefs
    ) {
        if (!BridgeForegroundService.isRunning || !hasPostNotificationPermission(context)) return
        runCatching {
            val notification = buildKeepAliveNotification(context, reading, prefs)
            NotificationManagerCompat.from(context).notify(ID_KEEPALIVE, notification)
        }
    }

    fun showDisconnectAlert(context: Context, staleMinutes: Int, lastReading: ProcessedReading?) {
        if (!hasPostNotificationPermission(context)) return
        ensureChannels(context)

        val lastInfo = lastReading?.let {
            val timeStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(it.timestampMs))
            "上次值 ${it.formattedTitle}（$timeStr）"
        } ?: "尚未收到血糖数据"

        val notification = NotificationCompat.Builder(context, CHANNEL_DISCONNECT)
            .setSmallIcon(R.drawable.ic_stat_glucose)
            .setContentTitle("血糖数据已超过 ${staleMinutes} 分钟未更新")
            .setContentText("$lastInfo，表盘日程已过期，请检查欧态蓝牙与后台保活")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$lastInfo。系统日历中的表盘血糖日程已到达过期时间，请检查欧态健康连接与手机后台状态。")
            )
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(launchMainPendingIntent(context, 1))
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(ID_DISCONNECT, notification)
        }
    }

    fun cancelDisconnectAlert(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ID_DISCONNECT)
        }
    }

    private fun launchMainPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent().setPackage(context.packageName)
        launchIntent.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        return PendingIntent.getActivity(
            context,
            requestCode,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
