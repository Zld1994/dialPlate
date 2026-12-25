package com.dialplate.cgmbridge.core

import android.content.Context
import com.dialplate.cgmbridge.calendar.CalendarSyncManager
import com.dialplate.cgmbridge.calendar.CalendarSyncResult
import com.dialplate.cgmbridge.service.BridgeNotifications
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class PipelineStatus {
    SYNCED,
    DUPLICATE_IGNORED,
    STALE_IGNORED,
    PAUSED,
    THROTTLED,
    CALENDAR_FAILED
}

data class PipelineOutcome(
    val status: PipelineStatus,
    val reading: ProcessedReading? = null,
    val syncResult: CalendarSyncResult? = null
)

object GlucosePipeline {

    private val lock = Any()
    private val _events = MutableSharedFlow<Long>(replay = 1, extraBufferCapacity = 32)
    val events = _events.asSharedFlow()

    fun process(context: Context, input: RawGlucoseInput): PipelineOutcome {
        val appContext = context.applicationContext
        synchronized(lock) {
            val prefs = BridgePrefs(appContext)
            if (!prefs.bridgeEnabled && input.source != InputSource.MANUAL_TEST) {
                return PipelineOutcome(PipelineStatus.PAUSED)
            }

            val previous = prefs.getLastReading()
            if (GlucoseFormatter.isDuplicateReading(previous, input)) {
                return PipelineOutcome(PipelineStatus.DUPLICATE_IGNORED, reading = previous)
            }

            val now = System.currentTimeMillis()
            // Never let an older replayed notification overwrite the current reading
            // or move the watch schedule backwards.
            if (input.source != InputSource.MANUAL_TEST &&
                previous != null &&
                input.timestampMs + 30_000L < previous.timestampMs
            ) {
                return PipelineOutcome(PipelineStatus.STALE_IGNORED, reading = previous)
            }
            val resolvedArrow = input.trendArrow.ifBlank {
                GlucoseFormatter.inferTrendArrow(previous, input.mmol, input.timestampMs)
            }

            val delta = GlucoseFormatter.computeDelta(
                previous = previous,
                currentMmol = input.mmol,
                currentTimeMs = input.timestampMs
            )

            val title = GlucoseFormatter.formatTitle(
                mmol = input.mmol,
                deltaMmol = delta,
                trendArrow = resolvedArrow,
                lowThreshold = prefs.lowThreshold.toDouble(),
                highThreshold = prefs.highThreshold.toDouble()
            )

            val processed = ProcessedReading(
                mmol = GlucoseFormatter.roundToOneDecimal(input.mmol),
                deltaMmol = delta,
                trendArrow = resolvedArrow,
                formattedTitle = title,
                timestampMs = input.timestampMs,
                source = input.source,
                sourceTimeLabel = input.sourceTimeLabel
            )

            prefs.saveLastReading(processed)
            if ((now - input.timestampMs) < prefs.disconnectAlertMinutes * 60_000L) {
                prefs.lastSeenAtMs = now
                prefs.disconnectAlertSent = false
                BridgeNotifications.cancelDisconnectAlert(appContext)
            }

            val minIntervalMs = prefs.minWriteIntervalSec.coerceIn(0, 600) * 1000L
            val shouldThrottle = input.source != InputSource.MANUAL_TEST &&
                minIntervalMs > 0L &&
                (now - prefs.lastCalendarSyncTimeMs) < minIntervalMs &&
                now < (prefs.lastEventEndMs - 30_000L)

            if (shouldThrottle) {
                BridgeNotifications.updateKeepAliveIfActive(appContext, processed, prefs)
                notifyUiChanged()
                return PipelineOutcome(PipelineStatus.THROTTLED, processed)
            }

            val syncResult = CalendarSyncManager.upsertReading(appContext, processed, prefs)
            BridgeNotifications.updateKeepAliveIfActive(appContext, processed, prefs)
            notifyUiChanged()

            return if (syncResult.ok) {
                PipelineOutcome(PipelineStatus.SYNCED, processed, syncResult)
            } else {
                PipelineOutcome(PipelineStatus.CALENDAR_FAILED, processed, syncResult)
            }
        }
    }

    fun runManualTest(context: Context): CalendarSyncResult {
        val appContext = context.applicationContext
        synchronized(lock) {
            val prefs = BridgePrefs(appContext)
            val now = System.currentTimeMillis()
            val title = GlucoseFormatter.formatTitle(
                mmol = 6.4,
                deltaMmol = 0.2,
                trendArrow = "→",
                lowThreshold = prefs.lowThreshold.toDouble(),
                highThreshold = prefs.highThreshold.toDouble()
            )
            val sample = ProcessedReading(
                mmol = 6.4,
                deltaMmol = 0.2,
                trendArrow = "→",
                formattedTitle = title,
                timestampMs = now,
                source = InputSource.MANUAL_TEST,
                sourceTimeLabel = null
            )
            prefs.saveLastReading(sample)
            prefs.lastSeenAtMs = now
            prefs.disconnectAlertSent = false
            BridgeNotifications.cancelDisconnectAlert(appContext)
            val result = CalendarSyncManager.upsertReading(appContext, sample, prefs)
            BridgeNotifications.updateKeepAliveIfActive(appContext, sample, prefs)
            notifyUiChanged()
            return result
        }
    }

    fun notifyUiChanged() {
        _events.tryEmit(System.currentTimeMillis())
    }
}
