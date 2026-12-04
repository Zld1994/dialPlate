package com.dialplate.cgmbridge.ui

import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucoseFormatter
import com.dialplate.cgmbridge.core.ProcessedReading

/** Clinical range classification for the latest glucose reading. */
enum class GlucoseZone {
    EMPTY,
    NORMAL,
    HIGH,
    LOW
}

/** Priority-ordered sync and connection health states for the Hero status indicator. */
enum class SyncHealthState {
    BRIDGE_PAUSED,
    SERVICE_STOPPED,
    SETUP_INCOMPLETE,
    DISCONNECTED,
    WATCH_CARD_HIDDEN,
    SYNCING_LIVE,
    WAITING_FOR_DATA
}

/** Snapshot of permission, battery exemption, and notification channel visibility checks. */
data class PermissionSnapshot(
    val notificationListenerGranted: Boolean,
    val calendarGranted: Boolean,
    val postNotificationGranted: Boolean,
    val batteryIgnored: Boolean,
    val keepAliveChannelHidden: Boolean,
    val disconnectChannelEnabled: Boolean
) {
    val requiredCompletedCount: Int
        get() = listOf(
            notificationListenerGranted,
            calendarGranted,
            postNotificationGranted,
            batteryIgnored
        ).count { it }

    val requiredTotalCount: Int
        get() = 4

    val allRequiredReady: Boolean
        get() = requiredCompletedCount == requiredTotalCount
}

/** Immutable UI state derived from preferences, service status, permissions, and current time. */
data class BridgeUiSnapshot(
    val glucoseZone: GlucoseZone,
    val syncHealth: SyncHealthState,
    val hasReading: Boolean,
    val missingDelta: Boolean,
    val heartbeatTimeMs: Long,
    val heartbeatAgeMinutes: Long,
    val remainingWatchSpanMinutes: Long,
    val isPastWatchSpan: Boolean,
    val isDisconnected: Boolean,
    val shouldShowRestartService: Boolean,
    val shouldShowPortConflictBanner: Boolean,
    val shouldWarnDisplayWindow: Boolean
)

/** Pure state calculator deriving all Hero, fault banner, and warning states. */
object BridgeUiStateCalculator {

    fun compute(
        bridgeEnabled: Boolean,
        serviceRunning: Boolean,
        nightscoutEnabled: Boolean,
        nightscoutPortConflict: Boolean,
        selectedPreset: CgmPreset,
        targetPackages: String,
        lowThreshold: Double,
        highThreshold: Double,
        calendarDisplayMinutes: Int,
        disconnectAlertMinutes: Int,
        disconnectAlertSent: Boolean,
        lastSeenAtMs: Long,
        lastEventId: Long,
        lastEventEndMs: Long,
        lastReading: ProcessedReading?,
        permissions: PermissionSnapshot,
        nowMs: Long
    ): BridgeUiSnapshot {
        val glucoseZone = if (lastReading == null) {
            GlucoseZone.EMPTY
        } else {
            val rounded = GlucoseFormatter.roundToOneDecimal(lastReading.mmol)
            when {
                rounded > highThreshold -> GlucoseZone.HIGH
                rounded < lowThreshold -> GlucoseZone.LOW
                else -> GlucoseZone.NORMAL
            }
        }

        val heartbeatTimeMs = if (lastSeenAtMs > 0L) {
            lastSeenAtMs
        } else {
            lastReading?.timestampMs ?: 0L
        }

        val heartbeatAgeMinutes = if (heartbeatTimeMs > 0L) {
            (nowMs - heartbeatTimeMs).coerceAtLeast(0L) / 60_000L
        } else {
            0L
        }

        val isDisconnected = lastReading != null && (
            disconnectAlertSent ||
                (heartbeatTimeMs > 0L && (nowMs - heartbeatTimeMs) >= disconnectAlertMinutes * 60_000L)
            )

        val isPastWatchSpan = lastReading != null && (
            lastEventId <= 0L || (lastEventEndMs > 0L && nowMs > lastEventEndMs)
            )

        val remainingWatchSpanMinutes = if (
            lastReading != null && lastEventId > 0L && lastEventEndMs > nowMs
        ) {
            ((lastEventEndMs - nowMs) + 59_999L) / 60_000L
        } else {
            0L
        }

        val missingDelta = lastReading != null && lastReading.deltaMmol == null
        val setupMissingCoreForSync = !permissions.calendarGranted ||
            (targetPackages.isNotBlank() && !permissions.notificationListenerGranted)

        val syncHealth = when {
            !bridgeEnabled -> SyncHealthState.BRIDGE_PAUSED
            !serviceRunning -> SyncHealthState.SERVICE_STOPPED
            setupMissingCoreForSync -> SyncHealthState.SETUP_INCOMPLETE
            isDisconnected -> SyncHealthState.DISCONNECTED
            lastReading == null -> SyncHealthState.WAITING_FOR_DATA
            isPastWatchSpan -> SyncHealthState.WATCH_CARD_HIDDEN
            else -> SyncHealthState.SYNCING_LIVE
        }

        return BridgeUiSnapshot(
            glucoseZone = glucoseZone,
            syncHealth = syncHealth,
            hasReading = lastReading != null,
            missingDelta = missingDelta,
            heartbeatTimeMs = heartbeatTimeMs,
            heartbeatAgeMinutes = heartbeatAgeMinutes,
            remainingWatchSpanMinutes = remainingWatchSpanMinutes,
            isPastWatchSpan = isPastWatchSpan,
            isDisconnected = isDisconnected,
            shouldShowRestartService = bridgeEnabled && !serviceRunning,
            shouldShowPortConflictBanner = nightscoutEnabled && nightscoutPortConflict,
            shouldWarnDisplayWindow = selectedPreset != CgmPreset.CUSTOM &&
                calendarDisplayMinutes <= selectedPreset.cadenceMinutes
        )
    }
}
