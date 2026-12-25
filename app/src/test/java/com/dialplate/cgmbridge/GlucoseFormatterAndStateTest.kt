package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.core.GlucoseFormatter
import com.dialplate.cgmbridge.core.InputSource
import com.dialplate.cgmbridge.core.ProcessedReading
import com.dialplate.cgmbridge.core.RawGlucoseInput
import com.dialplate.cgmbridge.core.ReadingTimePolicy
import com.dialplate.cgmbridge.core.StaleMonitorState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlucoseFormatterAndStateTest {

    @Test
    fun formatsTitlesAccordingToThresholdsAndDelta() {
        assertEquals("6.4→ +0.2", GlucoseFormatter.formatTitle(6.4, 0.2, "→"))
        assertEquals("6.4→ -0.3", GlucoseFormatter.formatTitle(6.4, -0.3, "→"))
        assertEquals("6.4→ 0.0", GlucoseFormatter.formatTitle(6.4, -0.01, "→"))
        assertEquals("6.4→ 0.0", GlucoseFormatter.formatTitle(6.4, 0.0, "→"))
        assertEquals("▲11.2↑ +0.5", GlucoseFormatter.formatTitle(11.2, 0.5, "↑"))
        assertEquals("▼3.6↓ -0.4", GlucoseFormatter.formatTitle(3.6, -0.4, "↓"))
        assertEquals("6.4→", GlucoseFormatter.formatTitle(6.4, null, "→"))
        // Boundary checks: 3.9 and 10.0 remain within normal range without prefix
        assertEquals("3.9→ +0.1", GlucoseFormatter.formatTitle(3.9, 0.1, "→"))
        assertEquals("10.0→ +0.1", GlucoseFormatter.formatTitle(10.0, 0.1, "→"))
    }

    @Test
    fun computesDeltaOnlyWithinGapLimit() {
        val prev = ProcessedReading(
            mmol = 6.2,
            deltaMmol = null,
            trendArrow = "→",
            formattedTitle = "6.2→",
            timestampMs = 1_000_000L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "22:00"
        )

        val deltaOk = GlucoseFormatter.computeDelta(prev, 6.4, 1_000_000L + 5 * 60_000L)
        assertEquals(0.2, deltaOk!!, 0.001)

        val deltaTooOld = GlucoseFormatter.computeDelta(prev, 6.4, 1_000_000L + 31 * 60_000L)
        assertNull(deltaTooOld)

        val deltaBackwards = GlucoseFormatter.computeDelta(prev, 6.4, 900_000L)
        assertNull(deltaBackwards)
    }

    @Test
    fun suppressesDuplicateNotificationsButAllowsNewTimestampLabel() {
        val prev = ProcessedReading(
            mmol = 4.9,
            deltaMmol = 0.0,
            trendArrow = "→",
            formattedTitle = "4.9→ 0.0",
            timestampMs = 1_796_310_676_153L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "下午11:11"
        )

        val repost = RawGlucoseInput(
            mmol = 4.9,
            trendArrow = "→",
            timestampMs = 1_796_310_736_153L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "下午11:11"
        )
        assertTrue(GlucoseFormatter.isDuplicateReading(prev, repost))

        val nextMinute = RawGlucoseInput(
            mmol = 4.9,
            trendArrow = "→",
            timestampMs = 1_796_310_976_153L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "下午11:16"
        )
        assertFalse(GlucoseFormatter.isDuplicateReading(prev, nextMinute))

        val manual = RawGlucoseInput(
            mmol = 4.9,
            trendArrow = "→",
            timestampMs = 1_796_310_676_153L,
            source = InputSource.MANUAL_TEST
        )
        assertFalse(GlucoseFormatter.isDuplicateReading(prev, manual))
    }

    @Test
    fun sameLabelAfterLongPauseIsNotTreatedAsDuplicate() {
        val prev = ProcessedReading(
            mmol = 4.9,
            deltaMmol = 0.0,
            trendArrow = "→",
            formattedTitle = "4.9→ 0.0",
            timestampMs = 1_796_310_676_153L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "下午11:11"
        )
        val nextDaySameLabel = RawGlucoseInput(
            mmol = 4.9,
            trendArrow = "→",
            timestampMs = 1_796_310_676_153L + 24 * 60 * 60_000L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = "下午11:11"
        )
        assertFalse(GlucoseFormatter.isDuplicateReading(prev, nextDaySameLabel))

        val repostBeyondWindow = nextDaySameLabel.copy(
            timestampMs = prev.timestampMs + ReadingTimePolicy.DUPLICATE_REPOST_WINDOW_MS + 1_000L
        )
        assertFalse(GlucoseFormatter.isDuplicateReading(prev, repostBeyondWindow))
    }

    @Test
    fun liveNotificationUsesReceiveTimeAndActiveScanSkipsStalePosts() {
        val now = 10_000_000_000L
        val oldPostTime = now - 2 * 60 * 60_000L

        assertEquals(
            now,
            ReadingTimePolicy.timestampForNotification(oldPostTime, now, isActiveScan = false)
        )
        assertEquals(
            oldPostTime,
            ReadingTimePolicy.timestampForNotification(oldPostTime, now, isActiveScan = true)
        )
        assertTrue(
            ReadingTimePolicy.isStaleActiveNotification(
                postTimeMs = oldPostTime,
                nowMs = now,
                disconnectAlertMinutes = 15
            )
        )
        assertFalse(
            ReadingTimePolicy.isStaleActiveNotification(
                postTimeMs = now - 4 * 60_000L,
                nowMs = now,
                disconnectAlertMinutes = 15
            )
        )
    }

    @Test
    fun disconnectAlertFiresOnceAfterStaleMinutes() {
        val lastMs = 1_000_000L
        val fifteenMin = 15 * 60_000L

        assertFalse(
            StaleMonitorState.shouldFireDisconnectAlert(
                lastReadingTimeMs = lastMs,
                nowMs = lastMs + fifteenMin - 1_000L,
                staleMinutes = 15,
                alertAlreadySent = false,
                alertEnabled = true
            )
        )

        assertTrue(
            StaleMonitorState.shouldFireDisconnectAlert(
                lastReadingTimeMs = lastMs,
                nowMs = lastMs + fifteenMin,
                staleMinutes = 15,
                alertAlreadySent = false,
                alertEnabled = true
            )
        )

        assertFalse(
            StaleMonitorState.shouldFireDisconnectAlert(
                lastReadingTimeMs = lastMs,
                nowMs = lastMs + fifteenMin + 60_000L,
                staleMinutes = 15,
                alertAlreadySent = true,
                alertEnabled = true
            )
        )

        assertFalse(
            StaleMonitorState.shouldFireDisconnectAlert(
                lastReadingTimeMs = lastMs,
                nowMs = lastMs + fifteenMin + 60_000L,
                staleMinutes = 15,
                alertAlreadySent = false,
                alertEnabled = false
            )
        )
    }
}
