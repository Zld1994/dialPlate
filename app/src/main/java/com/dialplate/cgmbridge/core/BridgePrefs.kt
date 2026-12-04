package com.dialplate.cgmbridge.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class BridgePrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var bridgeEnabled: Boolean
        get() = prefs.getBoolean(KEY_BRIDGE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BRIDGE_ENABLED, value).apply()

    var cgmProfileId: String
        get() = prefs.getString(KEY_CGM_PROFILE, CgmPreset.OTTAI_5M.id) ?: CgmPreset.OTTAI_5M.id
        set(value) = prefs.edit().putString(KEY_CGM_PROFILE, value).apply()

    var targetPackages: String
        get() = prefs.getString(KEY_TARGET_PACKAGES, DEFAULT_TARGET_PACKAGES) ?: DEFAULT_TARGET_PACKAGES
        set(value) = prefs.edit().putString(KEY_TARGET_PACKAGES, value.trim()).apply()

    var customRegex: String
        get() = prefs.getString(KEY_CUSTOM_REGEX, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_REGEX, value.trim()).apply()

    var lowThreshold: Float
        get() = prefs.getFloat(KEY_LOW_THRESHOLD, DEFAULT_LOW_THRESHOLD)
        set(value) = prefs.edit().putFloat(KEY_LOW_THRESHOLD, value).apply()

    var highThreshold: Float
        get() = prefs.getFloat(KEY_HIGH_THRESHOLD, DEFAULT_HIGH_THRESHOLD)
        set(value) = prefs.edit().putFloat(KEY_HIGH_THRESHOLD, value).apply()

    var calendarDisplayMinutes: Int
        get() = prefs.getInt(KEY_CAL_DISPLAY_MINUTES, DEFAULT_CAL_DISPLAY_MINUTES).coerceIn(2, 60)
        set(value) = prefs.edit().putInt(KEY_CAL_DISPLAY_MINUTES, value.coerceIn(2, 60)).apply()

    var disconnectAlertMinutes: Int
        get() = prefs.getInt(KEY_DISCONNECT_ALERT_MINUTES, DEFAULT_DISCONNECT_ALERT_MINUTES).coerceIn(5, 180)
        set(value) = prefs.edit().putInt(KEY_DISCONNECT_ALERT_MINUTES, value.coerceIn(5, 180)).apply()

    var minWriteIntervalSec: Int
        get() = prefs.getInt(KEY_MIN_WRITE_INTERVAL_SEC, DEFAULT_MIN_WRITE_INTERVAL_SEC).coerceIn(0, 600)
        set(value) = prefs.edit().putInt(KEY_MIN_WRITE_INTERVAL_SEC, value.coerceIn(0, 600)).apply()

    var staleAlertEnabled: Boolean
        get() = prefs.getBoolean(KEY_STALE_ALERT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_STALE_ALERT_ENABLED, value).apply()

    var nightscoutEnabled: Boolean
        get() = prefs.getBoolean(KEY_NIGHTSCOUT_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NIGHTSCOUT_ENABLED, value).apply()

    var nightscoutPort: Int
        get() = prefs.getInt(KEY_NIGHTSCOUT_PORT, DEFAULT_NIGHTSCOUT_PORT)
        set(value) = prefs.edit().putInt(KEY_NIGHTSCOUT_PORT, value.coerceIn(1024, 65535)).apply()

    var nightscoutSecret: String
        get() = prefs.getString(KEY_NIGHTSCOUT_SECRET, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NIGHTSCOUT_SECRET, value.trim()).apply()

    var targetCalendarId: Long
        get() = prefs.getLong(KEY_TARGET_CALENDAR_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_TARGET_CALENDAR_ID, value).apply()

    var windowMode: CalendarWindowMode
        get() = CalendarWindowMode.fromKey(prefs.getString(KEY_WINDOW_MODE, null))
        set(value) = prefs.edit().putString(KEY_WINDOW_MODE, value.key).apply()

    var updateStrategy: CalendarUpdateStrategy
        get() = CalendarUpdateStrategy.fromKey(prefs.getString(KEY_UPDATE_STRATEGY, null))
        set(value) = prefs.edit().putString(KEY_UPDATE_STRATEGY, value.key).apply()

    var lastEventId: Long
        get() = prefs.getLong(KEY_LAST_EVENT_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_LAST_EVENT_ID, value).apply()

    var lastEventCalendarId: Long
        get() = prefs.getLong(KEY_LAST_EVENT_CALENDAR_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_LAST_EVENT_CALENDAR_ID, value).apply()

    var lastEventEndMs: Long
        get() = prefs.getLong(KEY_LAST_EVENT_END_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_EVENT_END_MS, value).apply()

    var lastSeenAtMs: Long
        get() = prefs.getLong(KEY_LAST_SEEN_AT_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SEEN_AT_MS, value).apply()

    var disconnectAlertSent: Boolean
        get() = prefs.getBoolean(KEY_DISCONNECT_ALERT_SENT, false)
        set(value) = prefs.edit().putBoolean(KEY_DISCONNECT_ALERT_SENT, value).apply()

    var lastCalendarSyncStatus: String
        get() = prefs.getString(KEY_LAST_SYNC_STATUS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SYNC_STATUS, value).apply()

    var lastCalendarSyncTimeMs: Long
        get() = prefs.getLong(KEY_LAST_SYNC_TIME_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_TIME_MS, value).apply()

    fun migrateToV2IfNeeded(): Boolean {
        if (prefs.getBoolean(KEY_SCHEMA_V2_MIGRATED, false)) return false

        var adjustedDisplay = false
        if (prefs.contains(KEY_LEGACY_TTL_MINUTES)) {
            val legacyTtl = prefs.getInt(KEY_LEGACY_TTL_MINUTES, DEFAULT_DISCONNECT_ALERT_MINUTES)
            disconnectAlertMinutes = legacyTtl.coerceIn(5, 180)
            val preset = CgmPreset.fromId(cgmProfileId)
            calendarDisplayMinutes = preset.defaultDisplayMinutes
            adjustedDisplay = true
        }
        if (prefs.contains(KEY_TARGET_PACKAGES) &&
            prefs.getString(KEY_TARGET_PACKAGES, "")?.trim() == "com.ottai.tag"
        ) {
            targetPackages = DEFAULT_TARGET_PACKAGES
        }
        prefs.edit().putBoolean(KEY_SCHEMA_V2_MIGRATED, true).apply()
        return adjustedDisplay
    }

    fun getLastReading(): ProcessedReading? {
        val ts = prefs.getLong(KEY_LAST_READING_TS, -1L)
        if (ts <= 0L) return null
        val mmol = prefs.getFloat(KEY_LAST_READING_MMOL, -1f)
        if (mmol <= 0f) return null
        val hasDelta = prefs.getBoolean(KEY_LAST_READING_HAS_DELTA, false)
        val delta = if (hasDelta) prefs.getFloat(KEY_LAST_READING_DELTA, 0f).toDouble() else null
        val trend = prefs.getString(KEY_LAST_READING_TREND, "") ?: ""
        val title = prefs.getString(KEY_LAST_READING_TITLE, "") ?: ""
        val sourceName = prefs.getString(KEY_LAST_READING_SOURCE, InputSource.NOTIFICATION.name)
        val source = runCatching { InputSource.valueOf(sourceName ?: InputSource.NOTIFICATION.name) }
            .getOrDefault(InputSource.NOTIFICATION)
        val timeLabel = prefs.getString(KEY_LAST_READING_TIME_LABEL, null)
        return ProcessedReading(
            mmol = mmol.toDouble(),
            deltaMmol = delta,
            trendArrow = trend,
            formattedTitle = title,
            timestampMs = ts,
            source = source,
            sourceTimeLabel = timeLabel
        )
    }

    fun saveLastReading(reading: ProcessedReading) {
        prefs.edit()
            .putFloat(KEY_LAST_READING_MMOL, reading.mmol.toFloat())
            .putBoolean(KEY_LAST_READING_HAS_DELTA, reading.deltaMmol != null)
            .putFloat(KEY_LAST_READING_DELTA, (reading.deltaMmol ?: 0.0).toFloat())
            .putString(KEY_LAST_READING_TREND, reading.trendArrow)
            .putString(KEY_LAST_READING_TITLE, reading.formattedTitle)
            .putLong(KEY_LAST_READING_TS, reading.timestampMs)
            .putString(KEY_LAST_READING_SOURCE, reading.source.name)
            .putString(KEY_LAST_READING_TIME_LABEL, reading.sourceTimeLabel)
            .apply()
    }

    fun appendNotificationLog(entry: NotificationLogEntry) {
        val current = getNotificationLogs().toMutableList()
        current.add(0, entry)
        val trimmed = current.take(MAX_NOTIFICATION_LOGS)
        val arr = JSONArray()
        for (item in trimmed) {
            arr.put(
                JSONObject().apply {
                    put("capturedAtMs", item.capturedAtMs)
                    put("packageName", item.packageName)
                    put("channelId", item.channelId ?: "")
                    put("title", item.title)
                    put("text", item.text)
                    put("outcome", item.outcome)
                }
            )
        }
        prefs.edit().putString(KEY_NOTIFICATION_LOGS, arr.toString()).apply()
    }

    fun getNotificationLogs(): List<NotificationLogEntry> {
        val raw = prefs.getString(KEY_NOTIFICATION_LOGS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        NotificationLogEntry(
                            capturedAtMs = obj.optLong("capturedAtMs", 0L),
                            packageName = obj.optString("packageName", ""),
                            channelId = obj.optString("channelId", "").ifBlank { null },
                            title = obj.optString("title", ""),
                            text = obj.optString("text", ""),
                            outcome = obj.optString("outcome", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearNotificationLogs() {
        prefs.edit().remove(KEY_NOTIFICATION_LOGS).apply()
    }

    companion object {
        private const val PREFS_NAME = "dialplate_prefs"
        private const val MAX_NOTIFICATION_LOGS = 20

        const val DEFAULT_TARGET_PACKAGES = "com.ottai.*"
        const val DEFAULT_LOW_THRESHOLD = 3.9f
        const val DEFAULT_HIGH_THRESHOLD = 10.0f
        const val DEFAULT_CAL_DISPLAY_MINUTES = 6
        const val DEFAULT_DISCONNECT_ALERT_MINUTES = 15
        const val DEFAULT_MIN_WRITE_INTERVAL_SEC = 0
        const val DEFAULT_NIGHTSCOUT_PORT = 17580
        const val ALT_NIGHTSCOUT_PORT = 17590

        private const val KEY_BRIDGE_ENABLED = "bridge_enabled"
        private const val KEY_CGM_PROFILE = "cgm_profile"
        private const val KEY_TARGET_PACKAGES = "target_packages"
        private const val KEY_CUSTOM_REGEX = "custom_regex"
        private const val KEY_LOW_THRESHOLD = "low_threshold"
        private const val KEY_HIGH_THRESHOLD = "high_threshold"
        private const val KEY_LEGACY_TTL_MINUTES = "ttl_minutes"
        private const val KEY_CAL_DISPLAY_MINUTES = "calendar_display_minutes"
        private const val KEY_DISCONNECT_ALERT_MINUTES = "disconnect_alert_minutes"
        private const val KEY_MIN_WRITE_INTERVAL_SEC = "min_write_interval_sec"
        private const val KEY_SCHEMA_V2_MIGRATED = "schema_v2_migrated"
        private const val KEY_STALE_ALERT_ENABLED = "stale_alert_enabled"
        private const val KEY_NIGHTSCOUT_ENABLED = "nightscout_enabled"
        private const val KEY_NIGHTSCOUT_PORT = "nightscout_port"
        private const val KEY_NIGHTSCOUT_SECRET = "nightscout_secret"
        private const val KEY_TARGET_CALENDAR_ID = "target_calendar_id"
        private const val KEY_WINDOW_MODE = "window_mode"
        private const val KEY_UPDATE_STRATEGY = "update_strategy"
        private const val KEY_LAST_EVENT_ID = "last_event_id"
        private const val KEY_LAST_EVENT_CALENDAR_ID = "last_event_calendar_id"
        private const val KEY_LAST_EVENT_END_MS = "last_event_end_ms"
        private const val KEY_LAST_SEEN_AT_MS = "last_seen_at_ms"
        private const val KEY_DISCONNECT_ALERT_SENT = "disconnect_alert_sent"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        private const val KEY_LAST_SYNC_TIME_MS = "last_sync_time_ms"
        private const val KEY_LAST_READING_MMOL = "last_reading_mmol"
        private const val KEY_LAST_READING_HAS_DELTA = "last_reading_has_delta"
        private const val KEY_LAST_READING_DELTA = "last_reading_delta"
        private const val KEY_LAST_READING_TREND = "last_reading_trend"
        private const val KEY_LAST_READING_TITLE = "last_reading_title"
        private const val KEY_LAST_READING_TS = "last_reading_ts"
        private const val KEY_LAST_READING_SOURCE = "last_reading_source"
        private const val KEY_LAST_READING_TIME_LABEL = "last_reading_time_label"
        private const val KEY_NOTIFICATION_LOGS = "notification_logs"
    }
}
