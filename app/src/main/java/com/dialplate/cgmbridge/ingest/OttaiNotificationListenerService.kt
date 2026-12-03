package com.dialplate.cgmbridge.ingest

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.GlucoseParser
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.NotificationLogEntry
import com.dialplate.cgmbridge.core.PipelineStatus

class OttaiNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        scanActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        handleNotification(sbn)
    }

    private fun scanActiveNotifications() {
        runCatching {
            activeNotifications?.forEach { sbn ->
                handleNotification(sbn)
            }
        }
    }

    private fun handleNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val prefs = BridgePrefs(applicationContext)
        val targets = prefs.getTargetPackageSet()
        if (targets.isNotEmpty() && pkg !in targets) return

        val notification = sbn.notification ?: return
        val extras = notification.extras

        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val ticker = notification.tickerText?.toString()?.trim().orEmpty()

        var combinedBody = listOf(text, bigText, subText, ticker)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" | ")

        val readingTimestamp = sbn.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()
        var parsed = GlucoseParser.parseNotificationText(
            title = title,
            text = combinedBody,
            timestampMs = readingTimestamp,
            customRegex = prefs.customRegex
        )

        if (parsed == null) {
            val remoteText = extractRemoteViewsText(notification)
            if (remoteText.isNotBlank()) {
                combinedBody = listOf(combinedBody, remoteText)
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
                parsed = GlucoseParser.parseNotificationText(
                    title = title,
                    text = combinedBody,
                    timestampMs = readingTimestamp,
                    customRegex = prefs.customRegex
                )
            }
        }

        val outcomeLabel = if (parsed == null) {
            "未解析到血糖"
        } else {
            val outcome = GlucosePipeline.process(applicationContext, parsed)
            when (outcome.status) {
                PipelineStatus.SYNCED -> "已同步: ${outcome.reading?.formattedTitle.orEmpty()}"
                PipelineStatus.DUPLICATE_IGNORED -> "重复读数已跳过"
                PipelineStatus.PAUSED -> "桥接已暂停"
                PipelineStatus.CALENDAR_FAILED -> outcome.syncResult?.message ?: "日历写入失败"
            }
        }

        prefs.appendNotificationLog(
            NotificationLogEntry(
                capturedAtMs = System.currentTimeMillis(),
                packageName = pkg,
                channelId = notification.channelId,
                title = title,
                text = combinedBody.ifBlank { "(无纯文本，仅有自定义视图)" },
                outcome = outcomeLabel
            )
        )
        GlucosePipeline.notifyUiChanged()
    }

    private fun extractRemoteViewsText(notification: Notification): String {
        val views: RemoteViews = notification.bigContentView ?: notification.contentView ?: return ""
        return runCatching {
            val container = FrameLayout(applicationContext)
            val inflated = views.apply(applicationContext, container)
            val texts = mutableListOf<String>()
            collectTexts(inflated, texts)
            texts.filter { it.isNotBlank() }.distinct().joinToString(" ")
        }.getOrDefault("")
    }

    private fun collectTexts(view: View, out: MutableList<String>) {
        if (view is TextView) {
            val t = view.text?.toString()?.trim().orEmpty()
            if (t.isNotEmpty()) out.add(t)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTexts(view.getChildAt(i), out)
            }
        }
    }

    companion object {
        fun isEnabled(context: Context): Boolean {
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val component = ComponentName(context, OttaiNotificationListenerService::class.java)
            return enabled.contains(component.flattenToString()) ||
                enabled.contains(component.flattenToShortString())
        }

        fun requestRebindIfEnabled(context: Context) {
            if (isEnabled(context)) {
                runCatching {
                    requestRebind(ComponentName(context, OttaiNotificationListenerService::class.java))
                }
            }
        }
    }
}
