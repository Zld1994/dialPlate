package com.dialplate.cgmbridge.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dialplate.cgmbridge.core.GlucoseParser
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.InputSource
import com.dialplate.cgmbridge.core.RawGlucoseInput

class XdripBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != ACTION_BG_ESTIMATE) return

        val bgMgdl = intent.getDoubleExtra(EXTRA_BG_ESTIMATE, Double.NaN)
        if (bgMgdl.isNaN() || bgMgdl <= 0.0) return

        val mmol = if (bgMgdl <= 35.0) bgMgdl else GlucoseParser.mgdlToMmol(bgMgdl)
        if (mmol !in 1.0..35.0) return

        val slopeName = intent.getStringExtra(EXTRA_BG_SLOPE_NAME)
        val trendArrow = GlucoseParser.parseTrendArrow(slopeName)
        val timestampMs = intent.getLongExtra(EXTRA_TIME_STAMP, System.currentTimeMillis())
            .takeIf { it > 0L } ?: System.currentTimeMillis()

        val rawInput = RawGlucoseInput(
            mmol = mmol,
            trendArrow = trendArrow,
            timestampMs = timestampMs,
            source = InputSource.LOCAL_BROADCAST,
            rawSummary = "xDrip mg/dL=$bgMgdl dir=${slopeName.orEmpty()}"
        )
        GlucosePipeline.process(context.applicationContext, rawInput)
    }

    companion object {
        const val ACTION_BG_ESTIMATE = "com.eveningoutpost.dexdrip.BgEstimate"
        const val EXTRA_BG_ESTIMATE = "com.eveningoutpost.dexdrip.Extras.BgEstimate"
        const val EXTRA_BG_SLOPE_NAME = "com.eveningoutpost.dexdrip.Extras.BgSlopeName"
        const val EXTRA_TIME_STAMP = "com.eveningoutpost.dexdrip.Extras.Time"
    }
}
