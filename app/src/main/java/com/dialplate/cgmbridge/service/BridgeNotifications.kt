package com.dialplate.cgmbridge.service

import android.Manifest
import android.annotation.SuppressLint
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
import com.dialplate.cgmbridge.core.AppLocaleHelper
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
        val loc = AppLocaleHelper.localizedContext(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val keepAlive = NotificationChannel(
            CHANNEL_KEEPALIVE,
            loc.getString(R.string.channel_keepalive_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = loc.getString(R.string.channel_keepalive_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }

        val disconnect = NotificationChannel(
            CHANNEL_DISCONNECT,
            loc.getString(R.string.channel_disconnect_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = loc.getString(R.string.channel_disconnect_desc)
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

    /** Returns true if the silent keep-alive channel exists and is disabled by the user. */
    fun isKeepAliveChannelHidden(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(CHANNEL_KEEPALIVE) ?: return false
        return channel.importance == NotificationManager.IMPORTANCE_NONE
    }

    /** Returns true when disconnect alerts can be delivered by both app and channel settings. */
    fun isDisconnectChannelEnabled(context: Context): Boolean {
        if (!hasPostNotificationPermission(context)) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(CHANNEL_DISCONNECT)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun buildKeepAliveNotification(
        context: Context,
        reading: ProcessedReading?,
        prefs: BridgePrefs
    ): Notification {
        ensureChannels(context)
        val loc = AppLocaleHelper.localizedContext(context)
        val locale = loc.resources.configuration.locales[0] ?: Locale.getDefault()

        val title = if (reading != null) {
            loc.getString(R.string.notif_keepalive_title_reading, reading.formattedTitle)
        } else {
            loc.getString(R.string.notif_keepalive_title_idle)
        }

        val nsText = if (prefs.nightscoutEnabled) {
            loc.getString(R.string.notif_keepalive_ns_on, prefs.nightscoutPort)
        } else {
            loc.getString(R.string.notif_keepalive_ns_off)
        }

        val text = if (reading != null) {
            val timeStr = SimpleDateFormat("HH:mm", locale).format(Date(reading.timestampMs))
            loc.getString(
                R.string.notif_keepalive_text_reading,
                timeStr,
                AppLocaleHelper.sourceLabel(loc, reading.source),
                nsText
            )
        } else {
            loc.getString(R.string.notif_keepalive_text_idle, nsText)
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
            .addAction(
                R.drawable.ic_pause_circle,
                loc.getString(R.string.notif_action_stop),
                stopBridgePendingIntent(context, 2)
            )
            .build()
    }

    @SuppressLint("MissingPermission")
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

    @SuppressLint("MissingPermission")
    fun showDisconnectAlert(context: Context, staleMinutes: Int, lastReading: ProcessedReading?) {
        if (!hasPostNotificationPermission(context)) return
        ensureChannels(context)
        val loc = AppLocaleHelper.localizedContext(context)
        val locale = loc.resources.configuration.locales[0] ?: Locale.getDefault()

        val lastInfo = lastReading?.let {
            val timeStr = SimpleDateFormat("HH:mm", locale).format(Date(it.timestampMs))
            loc.getString(R.string.notif_disconnect_last_reading, it.formattedTitle, timeStr)
        } ?: loc.getString(R.string.notif_disconnect_no_reading)

        val notification = NotificationCompat.Builder(context, CHANNEL_DISCONNECT)
            .setSmallIcon(R.drawable.ic_stat_glucose)
            .setContentTitle(loc.getString(R.string.notif_disconnect_title, staleMinutes))
            .setContentText(loc.getString(R.string.notif_disconnect_text, lastInfo))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(loc.getString(R.string.notif_disconnect_big_text, lastInfo))
            )
            .setAutoCancel(true)
            .setOngoing(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(launchMainPendingIntent(context, 1))
            .addAction(
                R.drawable.ic_pause_circle,
                loc.getString(R.string.notif_action_stop),
                stopBridgePendingIntent(context, 3)
            )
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

    fun cancelKeepAlive(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(ID_KEEPALIVE)
        }
    }

    private fun stopBridgePendingIntent(context: Context, requestCode: Int): PendingIntent {
        val stopIntent = Intent(context, BridgeForegroundService::class.java).apply {
            action = BridgeForegroundService.ACTION_STOP
        }
        return PendingIntent.getService(
            context,
            requestCode,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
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
