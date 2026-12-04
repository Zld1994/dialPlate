package com.dialplate.cgmbridge.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dialplate.cgmbridge.core.GlucoseParser
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.InputSource
import com.dialplate.cgmbridge.core.RawGlucoseInput

class JugglucoReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != ACTION_MINUTE) return

        val mgdl = intent.getIntExtra(EXTRA_MGDL, -1)
        if (mgdl !in 10..600) return

        val timeMs = intent.getLongExtra(EXTRA_TIME, 0L)
            .takeIf { it > 0L } ?: System.currentTimeMillis()
        val rate = intent.getFloatExtra(EXTRA_RATE, Float.NaN)
        val mmol = GlucoseParser.mgdlToMmol(mgdl.toDouble())
        val arrow = rateToArrow(rate)

        val rawInput = RawGlucoseInput(
            mmol = mmol,
            trendArrow = arrow,
            timestampMs = timeMs,
            source = InputSource.JUGGLUCO_BROADCAST,
            rawSummary = "juggluco mgdl=$mgdl rate=$rate"
        )
        GlucosePipeline.process(context.applicationContext, rawInput)
    }

    companion object {
        const val ACTION_MINUTE = "glucodata.Minute"
        const val EXTRA_GLUCOSE = "glucodata.Minute.glucose"
        const val EXTRA_MGDL = "glucodata.Minute.mgdl"
        const val EXTRA_RATE = "glucodata.Minute.Rate"
        const val EXTRA_SERIAL = "glucodata.Minute.SerialNumber"
        const val EXTRA_TIME = "glucodata.Minute.Time"
        const val EXTRA_ALARM = "glucodata.Minute.Alarm"

        fun rateToArrow(rate: Float): String = when {
            rate.isNaN() -> ""
            rate >= 3.5f -> "↑↑"
            rate >= 2.0f -> "↑"
            rate >= 1.0f -> "↗"
            rate > -1.0f -> "→"
            rate > -2.0f -> "↘"
            rate > -3.5f -> "↓"
            else -> "↓↓"
        }
    }
}
