package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucoseFormatter
import com.dialplate.cgmbridge.core.InputSource
import com.dialplate.cgmbridge.core.ProcessedReading
import com.dialplate.cgmbridge.core.SupportTier
import com.dialplate.cgmbridge.ingest.JugglucoReceiver
import com.dialplate.cgmbridge.ingest.XdripBroadcastReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CgmPresetAndBroadcastTest {

    @Test
    fun xdripAlwaysConvertsMgdlIncludingSevereHypoglycemiaBelow35() {
        // P0 regression: 30 mg/dL must convert to 1.7 mmol/L, never be misread as 30.0 mmol/L
        assertEquals(1.7, XdripBroadcastReceiver.convertBgMgdlToMmol(30.0)!!, 0.001)
        assertEquals(1.1, XdripBroadcastReceiver.convertBgMgdlToMmol(20.0)!!, 0.001)
        assertEquals(6.4, XdripBroadcastReceiver.convertBgMgdlToMmol(115.0)!!, 0.001)
        assertNull(XdripBroadcastReceiver.convertBgMgdlToMmol(5.0))
        assertNull(XdripBroadcastReceiver.convertBgMgdlToMmol(650.0))
        assertNull(XdripBroadcastReceiver.convertBgMgdlToMmol(Double.NaN))
    }

    @Test
    fun jugglucoRateToArrowMatchesOfficialThresholds() {
        assertEquals("↑↑", JugglucoReceiver.rateToArrow(3.5f))
        assertEquals("↑", JugglucoReceiver.rateToArrow(2.1f))
        assertEquals("↗", JugglucoReceiver.rateToArrow(1.2f))
        assertEquals("→", JugglucoReceiver.rateToArrow(0.2f))
        assertEquals("→", JugglucoReceiver.rateToArrow(-0.5f))
        assertEquals("↘", JugglucoReceiver.rateToArrow(-1.5f))
        assertEquals("↓", JugglucoReceiver.rateToArrow(-2.5f))
        assertEquals("↓↓", JugglucoReceiver.rateToArrow(-3.8f))
        assertEquals("", JugglucoReceiver.rateToArrow(Float.NaN))
    }

    @Test
    fun infersTrendArrowWhenNotificationOmitsArrow() {
        val prev = ProcessedReading(
            mmol = 6.0,
            deltaMmol = null,
            trendArrow = "",
            formattedTitle = "6.0",
            timestampMs = 1_000_000L,
            source = InputSource.NOTIFICATION,
            sourceTimeLabel = null
        )

        // +0.4 mmol/L in 5 min (~1.44 mg/dL/min) -> ↗
        assertEquals("↗", GlucoseFormatter.inferTrendArrow(prev, 6.4, 1_000_000L + 5 * 60_000L))
        // +0.1 mmol/L in 5 min (~0.36 mg/dL/min) -> →
        assertEquals("→", GlucoseFormatter.inferTrendArrow(prev, 6.1, 1_000_000L + 5 * 60_000L))
        // Too old (>15 min) or too close (<1 min) -> ""
        assertEquals("", GlucoseFormatter.inferTrendArrow(prev, 6.4, 1_000_000L + 16 * 60_000L))
        assertEquals("", GlucoseFormatter.inferTrendArrow(prev, 6.4, 1_000_000L + 30_000L))
    }

    @Test
    fun cgmPresetsProvideDecoupledCadenceSafeDefaults() {
        assertEquals(6, CgmPreset.OTTAI_5M.defaultDisplayMinutes)
        assertEquals(15, CgmPreset.OTTAI_5M.defaultAlertMinutes)
        assertEquals("com.ottai.*", CgmPreset.OTTAI_5M.defaultPackages)
        assertEquals(SupportTier.A, CgmPreset.OTTAI_5M.tier)

        assertEquals(3, CgmPreset.JUGGLUCO_1M.defaultDisplayMinutes)
        assertEquals(8, CgmPreset.JUGGLUCO_1M.defaultAlertMinutes)
        assertEquals(90, CgmPreset.JUGGLUCO_1M.defaultMinWriteIntervalSec)
        assertEquals("", CgmPreset.JUGGLUCO_1M.defaultPackages)

        assertEquals(CgmPreset.OTTAI_5M, CgmPreset.fromId("UNKNOWN"))
    }
}
