package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.InputSource
import com.dialplate.cgmbridge.core.ProcessedReading
import com.dialplate.cgmbridge.ui.BridgeUiStateCalculator
import com.dialplate.cgmbridge.ui.GlucoseZone
import com.dialplate.cgmbridge.ui.PermissionSnapshot
import com.dialplate.cgmbridge.ui.SyncHealthState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeUiStateTest {

    private val allReadyPermissions = PermissionSnapshot(
        notificationListenerGranted = true,
        calendarGranted = true,
        postNotificationGranted = true,
        batteryIgnored = true,
        keepAliveChannelHidden = true,
        disconnectChannelEnabled = true
    )

    private fun sampleReading(
        mmol: Double = 6.4,
        delta: Double? = 0.2,
        timestampMs: Long = 1_000_000L
    ) = ProcessedReading(
        mmol = mmol,
        deltaMmol = delta,
        trendArrow = "→",
        formattedTitle = "$mmol→",
        timestampMs = timestampMs,
        source = InputSource.NOTIFICATION,
        sourceTimeLabel = null
    )

    private fun computeWithDefaults(
        bridgeEnabled: Boolean = true,
        serviceRunning: Boolean = true,
        nightscoutEnabled: Boolean = true,
        nightscoutPortConflict: Boolean = false,
        selectedPreset: CgmPreset = CgmPreset.OTTAI_5M,
        targetPackages: String = "com.ottai.*",
        lowThreshold: Double = 3.9,
        highThreshold: Double = 10.0,
        calendarDisplayMinutes: Int = 6,
        disconnectAlertMinutes: Int = 15,
        disconnectAlertSent: Boolean = false,
        lastSeenAtMs: Long = 1_000_000L,
        lastEventId: Long = 42L,
        lastEventEndMs: Long = 1_360_000L,
        lastReading: ProcessedReading? = sampleReading(),
        permissions: PermissionSnapshot = allReadyPermissions,
        nowMs: Long = 1_120_000L
    ) = BridgeUiStateCalculator.compute(
        bridgeEnabled = bridgeEnabled,
        serviceRunning = serviceRunning,
        nightscoutEnabled = nightscoutEnabled,
        nightscoutPortConflict = nightscoutPortConflict,
        selectedPreset = selectedPreset,
        targetPackages = targetPackages,
        lowThreshold = lowThreshold,
        highThreshold = highThreshold,
        calendarDisplayMinutes = calendarDisplayMinutes,
        disconnectAlertMinutes = disconnectAlertMinutes,
        disconnectAlertSent = disconnectAlertSent,
        lastSeenAtMs = lastSeenAtMs,
        lastEventId = lastEventId,
        lastEventEndMs = lastEventEndMs,
        lastReading = lastReading,
        permissions = permissions,
        nowMs = nowMs
    )

    @Test
    fun classifiesGlucoseZonesIncludingThresholdBoundaries() {
        assertEquals(GlucoseZone.EMPTY, computeWithDefaults(lastReading = null).glucoseZone)
        assertEquals(GlucoseZone.LOW, computeWithDefaults(lastReading = sampleReading(mmol = 3.8)).glucoseZone)
        assertEquals(GlucoseZone.NORMAL, computeWithDefaults(lastReading = sampleReading(mmol = 3.9)).glucoseZone)
        assertEquals(GlucoseZone.NORMAL, computeWithDefaults(lastReading = sampleReading(mmol = 6.4)).glucoseZone)
        assertEquals(GlucoseZone.NORMAL, computeWithDefaults(lastReading = sampleReading(mmol = 10.0)).glucoseZone)
        assertEquals(GlucoseZone.NORMAL, computeWithDefaults(lastReading = sampleReading(mmol = 10.04)).glucoseZone)
        assertEquals(GlucoseZone.HIGH, computeWithDefaults(lastReading = sampleReading(mmol = 10.06)).glucoseZone)
        assertEquals(GlucoseZone.HIGH, computeWithDefaults(lastReading = sampleReading(mmol = 11.2)).glucoseZone)
    }

    @Test
    fun detectsMissingDeltaForFirstReadingOrGapOver30Min() {
        val noDelta = computeWithDefaults(lastReading = sampleReading(delta = null))
        assertTrue(noDelta.hasReading)
        assertTrue(noDelta.missingDelta)

        val withDelta = computeWithDefaults(lastReading = sampleReading(delta = 0.2))
        assertFalse(withDelta.missingDelta)
    }

    @Test
    fun transitionsFromSyncingLiveToWatchCardHiddenAndDisconnected() {
        val baseTime = 1_000_000L
        val live = computeWithDefaults(
            lastSeenAtMs = baseTime,
            lastEventEndMs = baseTime + 6 * 60_000L,
            nowMs = baseTime + 2 * 60_000L
        )
        assertEquals(SyncHealthState.SYNCING_LIVE, live.syncHealth)
        assertEquals(4L, live.remainingWatchSpanMinutes)
        assertFalse(live.isPastWatchSpan)
        assertFalse(live.isDisconnected)

        val hidden = computeWithDefaults(
            lastSeenAtMs = baseTime,
            lastEventEndMs = baseTime + 6 * 60_000L,
            nowMs = baseTime + 7 * 60_000L
        )
        assertEquals(SyncHealthState.WATCH_CARD_HIDDEN, hidden.syncHealth)
        assertEquals(0L, hidden.remainingWatchSpanMinutes)
        assertTrue(hidden.isPastWatchSpan)
        assertFalse(hidden.isDisconnected)

        val disconnectedByTime = computeWithDefaults(
            lastSeenAtMs = baseTime,
            lastEventEndMs = baseTime + 6 * 60_000L,
            nowMs = baseTime + 15 * 60_000L
        )
        assertEquals(SyncHealthState.DISCONNECTED, disconnectedByTime.syncHealth)
        assertTrue(disconnectedByTime.isDisconnected)
        assertEquals(15L, disconnectedByTime.heartbeatAgeMinutes)

        val disconnectedByFlag = computeWithDefaults(
            lastSeenAtMs = baseTime,
            disconnectAlertSent = true,
            nowMs = baseTime + 2 * 60_000L
        )
        assertEquals(SyncHealthState.DISCONNECTED, disconnectedByFlag.syncHealth)
        assertTrue(disconnectedByFlag.isDisconnected)
    }

    @Test
    fun handlesPausedServiceStoppedAndWaitingStates() {
        val paused = computeWithDefaults(bridgeEnabled = false, serviceRunning = false)
        assertEquals(SyncHealthState.BRIDGE_PAUSED, paused.syncHealth)
        assertFalse(paused.shouldShowRestartService)

        val stopped = computeWithDefaults(bridgeEnabled = true, serviceRunning = false)
        assertEquals(SyncHealthState.SERVICE_STOPPED, stopped.syncHealth)
        assertTrue(stopped.shouldShowRestartService)

        val waiting = computeWithDefaults(lastReading = null, lastSeenAtMs = 0L, lastEventId = -1L)
        assertEquals(SyncHealthState.WAITING_FOR_DATA, waiting.syncHealth)
        assertFalse(waiting.hasReading)
    }

    @Test
    fun handlesPartialPermissionsAndBroadcastOnlyMode() {
        val partialPerms = PermissionSnapshot(
            notificationListenerGranted = true,
            calendarGranted = false,
            postNotificationGranted = false,
            batteryIgnored = false,
            keepAliveChannelHidden = false,
            disconnectChannelEnabled = false
        )
        assertEquals(1, partialPerms.requiredCompletedCount)
        assertFalse(partialPerms.allRequiredReady)

        val incomplete = computeWithDefaults(permissions = partialPerms)
        assertEquals(SyncHealthState.SETUP_INCOMPLETE, incomplete.syncHealth)

        val broadcastOnlyPerms = allReadyPermissions.copy(notificationListenerGranted = false)
        assertEquals(3, broadcastOnlyPerms.requiredCompletedCount)
        assertFalse(broadcastOnlyPerms.allRequiredReady)

        val broadcastSync = computeWithDefaults(
            selectedPreset = CgmPreset.JUGGLUCO_1M,
            targetPackages = "",
            permissions = broadcastOnlyPerms
        )
        assertEquals(SyncHealthState.SYNCING_LIVE, broadcastSync.syncHealth)
    }

    @Test
    fun surfacesPortConflictAndDisplayWindowWarningsCorrectly() {
        val conflict = computeWithDefaults(nightscoutEnabled = true, nightscoutPortConflict = true)
        assertTrue(conflict.shouldShowPortConflictBanner)

        val conflictDisabledNs = computeWithDefaults(nightscoutEnabled = false, nightscoutPortConflict = true)
        assertFalse(conflictDisabledNs.shouldShowPortConflictBanner)

        assertTrue(
            computeWithDefaults(selectedPreset = CgmPreset.OTTAI_5M, calendarDisplayMinutes = 5)
                .shouldWarnDisplayWindow
        )
        assertFalse(
            computeWithDefaults(selectedPreset = CgmPreset.OTTAI_5M, calendarDisplayMinutes = 6)
                .shouldWarnDisplayWindow
        )
        assertFalse(
            computeWithDefaults(selectedPreset = CgmPreset.CUSTOM, calendarDisplayMinutes = 3)
                .shouldWarnDisplayWindow
        )
    }
}
