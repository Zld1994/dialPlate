package com.dialplate.cgmbridge.core

enum class InputSource(val displayName: String) {
    NOTIFICATION("欧态通知栏"),
    LOCAL_BROADCAST("本地广播"),
    LOCAL_NIGHTSCOUT("本地 Nightscout"),
    MANUAL_TEST("手动测试")
}

enum class CalendarWindowMode(val key: String, val label: String) {
    IN_PROGRESS("IN_PROGRESS", "进行中 [当前 ~ +15分]"),
    UPCOMING("UPCOMING", "即将开始 [+1分 ~ +16分]");

    companion object {
        fun fromKey(key: String?): CalendarWindowMode =
            entries.firstOrNull { it.key == key } ?: IN_PROGRESS
    }
}

enum class CalendarUpdateStrategy(val key: String, val label: String) {
    UPDATE_IN_PLACE("UPDATE_IN_PLACE", "原地更新同一条事件（推荐）"),
    DELETE_AND_INSERT("DELETE_AND_INSERT", "删旧建新触发同步");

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
