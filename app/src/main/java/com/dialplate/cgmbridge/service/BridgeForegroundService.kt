package com.dialplate.cgmbridge.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.StaleMonitorState
import com.dialplate.cgmbridge.ingest.LocalNightscoutServer
import com.dialplate.cgmbridge.ingest.OttaiNotificationListenerService
import com.dialplate.cgmbridge.ingest.XdripBroadcastReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BridgeForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null
    private var nightscoutServer: LocalNightscoutServer? = null
    private var xdripReceiver: XdripBroadcastReceiver? = null
    private var receiverRegistered = false

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        registerXdripReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = BridgePrefs(applicationContext)
        if (intent?.action == ACTION_STOP) {
            prefs.bridgeEnabled = false
            BridgeNotifications.cancelDisconnectAlert(applicationContext)
            BridgeNotifications.cancelKeepAlive(applicationContext)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            GlucosePipeline.notifyUiChanged()
            return START_NOT_STICKY
        }

        prefs.migrateToV2IfNeeded()
        val notification = BridgeNotifications.buildKeepAliveNotification(
            context = applicationContext,
            reading = prefs.getLastReading(),
            prefs = prefs
        )
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, BridgeNotifications.ID_KEEPALIVE, notification, fgsType)

        syncNightscoutState(prefs)
        OttaiNotificationListenerService.requestRebindIfEnabled(applicationContext)
        ensureMonitorLoop()
        GlucosePipeline.notifyUiChanged()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        activeNightscoutPort = -1
        nightscoutRunning = false
        nightscoutPortConflict = false
        monitorJob?.cancel()
        nightscoutServer?.stop()
        nightscoutServer = null
        unregisterXdripReceiver()
        serviceScope.cancel()
        GlucosePipeline.notifyUiChanged()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun syncNightscoutState(prefs: BridgePrefs) {
        if (!prefs.nightscoutEnabled) {
            nightscoutServer?.stop()
            nightscoutServer = null
            nightscoutRunning = false
            nightscoutPortConflict = false
            lastServerError = null
            activeNightscoutPort = -1
            return
        }

        val desiredPort = prefs.nightscoutPort
        val current = nightscoutServer
        if (current != null && current.port == desiredPort && current.isRunning()) {
            nightscoutRunning = true
            nightscoutPortConflict = false
            lastServerError = null
            activeNightscoutPort = desiredPort
            return
        }

        current?.stop()
        val server = LocalNightscoutServer(
            context = applicationContext,
            port = desiredPort,
            apiSecretProvider = { BridgePrefs(applicationContext).nightscoutSecret }
        )
        val started = server.start()
        nightscoutServer = server
        nightscoutRunning = started
        nightscoutPortConflict = server.portConflict
        activeNightscoutPort = if (started) desiredPort else -1
        lastServerError = server.lastError
    }

    private fun ensureMonitorLoop() {
        if (monitorJob?.isActive == true) return
        monitorJob = serviceScope.launch {
            while (isActive) {
                delay(30_000L)
                checkDisconnectState()
            }
        }
    }

    private fun checkDisconnectState() {
        val prefs = BridgePrefs(applicationContext)
        if (!prefs.bridgeEnabled) return
        val last = prefs.getLastReading() ?: return
        val lastActivityMs = if (prefs.lastSeenAtMs > 0L) prefs.lastSeenAtMs else last.timestampMs
        val now = System.currentTimeMillis()
        val alertMinutes = prefs.disconnectAlertMinutes
        val shouldFire = StaleMonitorState.shouldFireDisconnectAlert(
            lastReadingTimeMs = lastActivityMs,
            nowMs = now,
            staleMinutes = alertMinutes,
            alertAlreadySent = prefs.disconnectAlertSent,
            alertEnabled = prefs.staleAlertEnabled
        )
        if (shouldFire) {
            prefs.disconnectAlertSent = true
            BridgeNotifications.showDisconnectAlert(applicationContext, alertMinutes, last)
            GlucosePipeline.notifyUiChanged()
        }
    }

    private fun registerXdripReceiver() {
        if (receiverRegistered) return
        val receiver = XdripBroadcastReceiver()
        val filter = IntentFilter(XdripBroadcastReceiver.ACTION_BG_ESTIMATE)
        ContextCompat.registerReceiver(
            this,
            receiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        xdripReceiver = receiver
        receiverRegistered = true
    }

    private fun unregisterXdripReceiver() {
        if (!receiverRegistered) return
        runCatching {
            xdripReceiver?.let { unregisterReceiver(it) }
        }
        xdripReceiver = null
        receiverRegistered = false
    }

    companion object {
        const val ACTION_START = "com.dialplate.cgmbridge.action.START"
        const val ACTION_STOP = "com.dialplate.cgmbridge.action.STOP"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var nightscoutRunning: Boolean = false
            private set

        @Volatile
        var activeNightscoutPort: Int = -1
            private set

        @Volatile
        var nightscoutPortConflict: Boolean = false
            private set

        @Volatile
        var lastServerError: String? = null
            private set

        fun start(context: Context) {
            BridgePrefs(context.applicationContext).bridgeEnabled = true
            val intent = Intent(context, BridgeForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            BridgePrefs(app).bridgeEnabled = false
            BridgeNotifications.cancelDisconnectAlert(app)
            BridgeNotifications.cancelKeepAlive(app)
            val intent = Intent(app, BridgeForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { app.startService(intent) }
            GlucosePipeline.notifyUiChanged()
        }
    }
}
