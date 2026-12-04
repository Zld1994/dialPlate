package com.dialplate.cgmbridge.core

enum class InputSource {
    NOTIFICATION,
    LOCAL_BROADCAST,
    JUGGLUCO_BROADCAST,
    LOCAL_NIGHTSCOUT,
    MANUAL_TEST
}

enum class CalendarWindowMode(val key: String) {
    IN_PROGRESS("IN_PROGRESS"),
    UPCOMING("UPCOMING");

    companion object {
        fun fromKey(key: String?): CalendarWindowMode =
            entries.firstOrNull { it.key == key } ?: IN_PROGRESS
    }
}

enum class CalendarUpdateStrategy(val key: String) {
    UPDATE_IN_PLACE("UPDATE_IN_PLACE"),
    DELETE_AND_INSERT("DELETE_AND_INSERT");

    companion object {
        fun fromKey(key: String?): CalendarUpdateStrategy =
            entries.firstOrNull { it.key == key } ?: UPDATE_IN_PLACE
    }
}

data class RawGlucoseInput(
    val mmol: Double,
    val trendArrow: String,
    val timestampMs: Long,
    val source: InputSource,
    val sourceTimeLabel: String? = null,
    val rawSummary: String = ""
)

data class ProcessedReading(
    val mmol: Double,
    val deltaMmol: Double?,
    val trendArrow: String,
    val formattedTitle: String,
    val timestampMs: Long,
    val source: InputSource,
    val sourceTimeLabel: String?
)

data class NotificationLogEntry(
    val capturedAtMs: Long,
    val packageName: String,
    val channelId: String?,
    val title: String,
    val text: String,
    val outcome: String
)

data class CalendarOption(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val color: Int
)
