package com.dialplate.cgmbridge.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.Locale
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import kotlin.math.roundToInt

object GlucoseParser {

    private const val MGDL_FACTOR = 18.0182

    private val UNIT_NUMBER_REGEX = Pattern.compile(
        """(\d{1,3}(?:[.,]\d{1,2})?)\s*(mmol\s*/?\s*l|mmol|mg\s*/?\s*dl|mg)\b""",
        Pattern.CASE_INSENSITIVE
    )

    private val DECIMAL_FALLBACK_REGEX = Pattern.compile(
        """(?<![.\d:])(\d{1,2}[.,]\d{1,2})(?![.\d:])"""
    )

    private val TIME_LABEL_REGEX = Pattern.compile(
        """(?:更新时间|更新|last\s+updated|updated\s+at|updated|time)\s*[:：]?\s*(\d{1,2}:\d{2}(?:\s*[AP]M\b)?|[^\s·|,，]+)""",
        Pattern.CASE_INSENSITIVE
    )

    private val GLUCOSE_CONTEXT_HINTS = listOf(
        "mmol", "mg/dl", "血糖", "葡萄糖", "cgm", "更新时间",
        "glucose", "updated", "ottai", "dexcom", "libre", "sibionics", "bg",
        "↑↑", "⇈", "↑", "↗", "→", "↘", "↓", "↓↓", "⇊"
    )

    fun mgdlToMmol(mgdl: Double): Double =
        ((mgdl / MGDL_FACTOR) * 10.0).roundToInt() / 10.0

    fun parseNotificationText(
        title: String,
        text: String,
        timestampMs: Long,
        customRegex: String? = null
    ): RawGlucoseInput? {
        val cleanTitle = title.trim()
        val cleanText = text.trim()
        val combined = listOf(cleanTitle, cleanText).filter { it.isNotEmpty() }.joinToString(" ")
        if (combined.isBlank()) return null

        val mmol = extractCustomMmol(cleanText, combined, customRegex)
            ?: extractUnitMmol(cleanText)
            ?: extractUnitMmol(combined)
            ?: extractDecimalFallback(cleanText, combined)
            ?: return null

        val trendArrow = parseTrendArrow(combined)
        val sourceTimeLabel = extractTimeLabel(combined)

        return RawGlucoseInput(
            mmol = GlucoseFormatter.roundToOneDecimal(mmol),
            trendArrow = trendArrow,
            timestampMs = timestampMs,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = sourceTimeLabel,
            rawSummary = cleanText.ifBlank { cleanTitle }
        )
    }

    private fun extractCustomMmol(
        primaryText: String,
        combinedText: String,
        customRegex: String?
    ): Double? {
        if (customRegex.isNullOrBlank()) return null
        return try {
            val pattern = Pattern.compile(customRegex)
            val matcher = pattern.matcher(primaryText).takeIf { it.find() }
                ?: pattern.matcher(combinedText).takeIf { it.find() }
                ?: return null
            val rawGroup = if (matcher.groupCount() >= 1) matcher.group(1) else matcher.group(0)
            val rawVal = rawGroup?.replace(',', '.')?.toDoubleOrNull() ?: return null
            normalizeReadingValue(rawVal, combinedText.lowercase(Locale.US).contains("mg"))
        } catch (_: PatternSyntaxException) {
            null
        }
    }

    private fun extractUnitMmol(input: String): Double? {
        if (input.isBlank()) return null
        val matcher = UNIT_NUMBER_REGEX.matcher(input)
        while (matcher.find()) {
            val rawNum = matcher.group(1)?.replace(',', '.')?.toDoubleOrNull() ?: continue
            val unit = matcher.group(2)?.lowercase(Locale.US) ?: ""
            val isMg = unit.startsWith("mg")
            val normalized = normalizeReadingValue(rawNum, isMg)
            if (normalized != null) return normalized
        }
        return null
    }

    private fun extractDecimalFallback(primaryText: String, combinedText: String): Double? {
        val lower = combinedText.lowercase(Locale.US)
        if (GLUCOSE_CONTEXT_HINTS.none { lower.contains(it) }) return null
        val target = primaryText.ifBlank { combinedText }
        val matcher = DECIMAL_FALLBACK_REGEX.matcher(target)
        while (matcher.find()) {
            val value = matcher.group(1)?.replace(',', '.')?.toDoubleOrNull() ?: continue
            if (value in 1.0..35.0) return value
        }
        return null
    }

    private fun normalizeReadingValue(rawVal: Double, isMgdl: Boolean): Double? {
        return if (isMgdl) {
            if (rawVal in 20.0..600.0) mgdlToMmol(rawVal) else null
        } else {
            when {
                rawVal in 1.0..35.0 -> rawVal
                rawVal in 36.0..600.0 -> mgdlToMmol(rawVal)
                else -> null
            }
        }
    }

    private fun extractTimeLabel(input: String): String? {
        val matcher = TIME_LABEL_REGEX.matcher(input)
        return if (matcher.find()) matcher.group(1)?.trim()?.takeIf { it.isNotEmpty() } else null
    }

    fun parseTrendArrow(input: String?): String {
        if (input.isNullOrBlank()) return ""
        val trimmed = input.trim()

        val symbolMatches = listOf(
            "↑↑" to "↑↑",
            "⇈" to "↑↑",
            "↓↓" to "↓↓",
            "⇊" to "↓↓",
            "↗" to "↗",
            "⬈" to "↗",
            "↘" to "↘",
            "⬊" to "↘",
            "↑" to "↑",
            "↓" to "↓",
            "→" to "→",
            "➡" to "→"
        )
        for ((token, arrow) in symbolMatches) {
            if (trimmed.contains(token)) return arrow
        }

        val textMatches = listOf(
            "快速上升" to "↑↑",
            "急剧上升" to "↑↑",
            "缓慢上升" to "↗",
            "稳步上升" to "↗",
            "快速下降" to "↓↓",
            "急剧下降" to "↓↓",
            "缓慢下降" to "↘",
            "稳步下降" to "↘",
            "上升" to "↑",
            "下降" to "↓",
            "平稳" to "→",
            "稳定" to "→",
            "rising quickly" to "↑↑",
            "rapidly rising" to "↑↑",
            "rising slowly" to "↗",
            "falling quickly" to "↓↓",
            "rapidly falling" to "↓↓",
            "falling slowly" to "↘",
            "rising" to "↑",
            "falling" to "↓",
            "steady" to "→",
            "stable" to "→",
            "doubleup" to "↑↑",
            "singleup" to "↑",
            "fortyfiveup" to "↗",
            "flat" to "→",
            "fortyfivedown" to "↘",
            "singledown" to "↓",
            "doubledown" to "↓↓",
            "upup" to "↑↑",
            "downdown" to "↓↓"
        )
        val lower = trimmed.lowercase(Locale.US)
        for ((keyword, arrow) in textMatches) {
            if (lower.contains(keyword)) return arrow
        }
        return ""
    }

    fun parseNightscoutEntriesJson(body: String, fallbackNowMs: Long = System.currentTimeMillis()): RawGlucoseInput? {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return null

        val candidates = mutableListOf<JSONObject>()
        try {
            when {
                trimmed.startsWith("[") -> {
                    val arr = JSONArray(trimmed)
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { candidates.add(it) }
                    }
                }
                trimmed.startsWith("{") -> {
                    candidates.add(JSONObject(trimmed))
                }
                else -> return null
            }
        } catch (_: Exception) {
            return null
        }

        var bestObj: JSONObject? = null
        var bestDate = Long.MIN_VALUE
        var bestMmol = Double.NaN

        for (obj in candidates) {
            val sgv = when {
                obj.has("sgv") -> obj.optDouble("sgv", Double.NaN)
                obj.has("mbg") -> obj.optDouble("mbg", Double.NaN)
                else -> Double.NaN
            }
            if (sgv.isNaN() || sgv <= 0.0) continue

            val units = obj.optString("units", "").lowercase(Locale.US)
            val mmol = if (units.contains("mmol") && sgv in 1.0..35.0) {
                GlucoseFormatter.roundToOneDecimal(sgv)
            } else if (sgv in 20.0..600.0) {
                mgdlToMmol(sgv)
            } else if (sgv in 1.0..35.0) {
                GlucoseFormatter.roundToOneDecimal(sgv)
            } else {
                continue
            }

            val dateMs = parseEntryTimestamp(obj, fallbackNowMs)
            if (dateMs >= bestDate) {
                bestDate = dateMs
                bestObj = obj
                bestMmol = mmol
            }
        }

        val chosen = bestObj ?: return null
        val direction = parseTrendArrow(chosen.optString("direction", ""))
        return RawGlucoseInput(
            mmol = bestMmol,
            trendArrow = direction,
            timestampMs = bestDate,
            source = InputSource.LOCAL_NIGHTSCOUT,
            sourceTimeLabel = null,
            rawSummary = "NS sgv=${chosen.opt("sgv")} dir=${chosen.optString("direction")}"
        )
    }

    private fun parseEntryTimestamp(obj: JSONObject, fallbackNowMs: Long): Long {
        val dateVal = obj.optLong("date", -1L)
        if (dateVal > 0L) {
            return if (dateVal < 1_000_000_000_000L) dateVal * 1000L else dateVal
        }
        val dateString = obj.optString("dateString", "")
        if (dateString.isNotBlank()) {
            try {
                return Instant.parse(dateString).toEpochMilli()
            } catch (_: Exception) {
            }
        }
        return fallbackNowMs
    }
}
