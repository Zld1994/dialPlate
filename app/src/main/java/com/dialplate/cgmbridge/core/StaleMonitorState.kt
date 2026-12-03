package com.dialplate.cgmbridge.core

object StaleMonitorState {

    fun shouldFireDisconnectAlert(
        lastReadingTimeMs: Long,
        nowMs: Long,
        staleMinutes: Int,
        alertAlreadySent: Boolean,
        alertEnabled: Boolean
    ): Boolean {
        if (!alertEnabled || alertAlreadySent) return false
        if (lastReadingTimeMs <= 0L || staleMinutes <= 0) return false
        val elapsedMs = nowMs - lastReadingTimeMs
        return elapsedMs >= staleMinutes * 60_000L
    }
}
