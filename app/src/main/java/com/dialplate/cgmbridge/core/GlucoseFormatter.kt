package com.dialplate.cgmbridge.core

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object GlucoseFormatter {

    fun roundToOneDecimal(value: Double): Double =
        (value * 10.0).roundToInt() / 10.0

    fun computeDelta(
        previous: ProcessedReading?,
        currentMmol: Double,
        currentTimeMs: Long,
        maxGapMinutes: Int = 30
    ): Double? {
        if (previous == null) return null
        val gapMs = currentTimeMs - previous.timestampMs
        if (gapMs < 0L || gapMs > maxGapMinutes * 60_000L) return null
        return roundToOneDecimal(roundToOneDecimal(currentMmol) - roundToOneDecimal(previous.mmol))
    }

    fun formatTitle(
        mmol: Double,
        deltaMmol: Double?,
        trendArrow: String,
        lowThreshold: Double = 3.9,
        highThreshold: Double = 10.0
    ): String {
        val normalizedMmol = roundToOneDecimal(mmol)
        val prefix = when {
            normalizedMmol > highThreshold -> "▲"
            normalizedMmol < lowThreshold -> "▼"
            else -> ""
        }
        val valueStr = String.format(Locale.US, "%.1f", normalizedMmol)
        val base = "$prefix$valueStr$trendArrow"
        if (deltaMmol == null) return base

        val normalizedDelta = roundToOneDecimal(deltaMmol)
        val deltaStr = when {
            abs(normalizedDelta) < 0.05 -> "0.0"
            normalizedDelta > 0 -> String.format(Locale.US, "+%.1f", normalizedDelta)
            else -> String.format(Locale.US, "%.1f", normalizedDelta)
        }
        return "$base $deltaStr"
    }

    fun isDuplicateReading(previous: ProcessedReading?, input: RawGlucoseInput): Boolean {
        if (input.source == InputSource.MANUAL_TEST || previous == null) return false

        val sameMmol = abs(roundToOneDecimal(previous.mmol) - roundToOneDecimal(input.mmol)) < 0.05
        if (!sameMmol) return false

        // The notification's time label only contains HH:mm, so it repeats every day.
        // A label match therefore only proves duplication while it is still recent;
        // after a long pause (e.g. sensor stopped for a day) the same label is a new reading.
        if (input.source == InputSource.NOTIFICATION &&
            !input.sourceTimeLabel.isNullOrBlank() &&
            previous.sourceTimeLabel == input.sourceTimeLabel &&
            abs(input.timestampMs - previous.timestampMs) <= ReadingTimePolicy.DUPLICATE_REPOST_WINDOW_MS
        ) {
            return true
        }

        return abs(input.timestampMs - previous.timestampMs) < 30_000L &&
            previous.trendArrow == input.trendArrow
    }

    fun inferTrendArrow(
        previous: ProcessedReading?,
        currentMmol: Double,
        currentTimeMs: Long
    ): String {
        if (previous == null) return ""
        val gapMs = currentTimeMs - previous.timestampMs
        if (gapMs < 60_000L || gapMs > 15 * 60_000L) return ""
        val rateMgdlPerMin = ((currentMmol - previous.mmol) * 18.0182) / (gapMs / 60_000.0)
        return when {
            rateMgdlPerMin >= 3.5 -> "↑↑"
            rateMgdlPerMin >= 2.0 -> "↑"
            rateMgdlPerMin >= 1.0 -> "↗"
            rateMgdlPerMin > -1.0 -> "→"
            rateMgdlPerMin > -2.0 -> "↘"
            rateMgdlPerMin > -3.5 -> "↓"
            else -> "↓↓"
        }
    }
}
