package com.dialplate.cgmbridge.core

/**
 * Chooses the timestamp used for an incoming CGM notification.
 *
 * A [StatusBarNotification.getPostTime] value is normally fresh, but some OEM
 * notification managers keep the first-post time when an existing ongoing
 * notification is updated. In that case using postTime would make every new
 * reading look days old: the heartbeat would never refresh and the calendar
 * event would expire almost immediately. Live posts therefore use the receive
 * time, while a listener-reconnect scan still uses postTime so a stale active
 * notification left over from a previous sensor session is not replayed.
 */
object ReadingTimePolicy {

    const val DUPLICATE_REPOST_WINDOW_MS = 15 * 60_000L
    private const val MIN_SCAN_AGE_MINUTES = 5

    fun timestampForNotification(
        postTimeMs: Long,
        nowMs: Long,
        isActiveScan: Boolean
    ): Long {
        if (!isActiveScan) return nowMs
        return postTimeMs.takeIf { it > 0L } ?: nowMs
    }

    fun isStaleActiveNotification(
        postTimeMs: Long,
        nowMs: Long,
        disconnectAlertMinutes: Int
    ): Boolean {
        if (postTimeMs <= 0L) return false
        val maxAgeMs = disconnectAlertMinutes.coerceAtLeast(MIN_SCAN_AGE_MINUTES) * 60_000L
        return nowMs - postTimeMs > maxAgeMs
    }
}
