package com.dialplate.cgmbridge.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.dialplate.cgmbridge.core.BridgePrefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            if (BridgePrefs(context).bridgeEnabled) {
                BridgeForegroundService.start(context)
            }
        }
    }
}
