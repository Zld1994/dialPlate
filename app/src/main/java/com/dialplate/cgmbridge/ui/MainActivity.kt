package com.dialplate.cgmbridge.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.calendar.CalendarSyncManager
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CalendarOption
import com.dialplate.cgmbridge.core.CalendarUpdateStrategy
import com.dialplate.cgmbridge.core.CalendarWindowMode
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.databinding.ActivityMainBinding
import com.dialplate.cgmbridge.ingest.OttaiNotificationListenerService
import com.dialplate.cgmbridge.service.BridgeForegroundService
import com.dialplate.cgmbridge.service.BridgeNotifications
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: BridgePrefs

    private var calendarOptions: List<CalendarOption> = emptyList()
    private var suppressCalendarSelection = false

    private val calendarPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshCalendars()
        refreshAllUi()
    }

    private val postNotificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshAllUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = BridgePrefs(this)
        BridgeNotifications.ensureChannels(this)
        applySystemBarInsets()
        bindStaticInputsFromPrefs()
        setupListeners()
        observePipelineUpdates()

        if (prefs.bridgeEnabled && !BridgeForegroundService.isRunning) {
            BridgeForegroundService.start(this)
        }
    }

    override fun onResume() {
        super.onResume()
        OttaiNotificationListenerService.requestRebindIfEnabled(this)
        refreshCalendars()
        refreshAllUi()
    }

    private fun applySystemBarInsets() {
        val baseLeft = binding.rootScrollView.paddingLeft
        val baseTop = binding.rootScrollView.paddingTop
        val baseRight = binding.rootScrollView.paddingRight
        val baseBottom = binding.rootScrollView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootScrollView) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                baseLeft + bars.left,
                baseTop + bars.top,
                baseRight + bars.right,
                baseBottom + bars.bottom
            )
            insets
        }
    }

    private fun bindStaticInputsFromPrefs() {
        binding.switchBridgeEnabled.isChecked = prefs.bridgeEnabled
        binding.etLowThreshold.setText(prefs.lowThreshold.toString())
        binding.etHighThreshold.setText(prefs.highThreshold.toString())
        binding.etTtlMinutes.setText(prefs.ttlMinutes.toString())
        binding.switchStaleAlert.isChecked = prefs.staleAlertEnabled
        binding.etTargetPackages.setText(prefs.targetPackages)
        binding.etCustomRegex.setText(prefs.customRegex)
        binding.switchNightscout.isChecked = prefs.nightscoutEnabled
        binding.etNightscoutPort.setText(prefs.nightscoutPort.toString())
        binding.etNightscoutSecret.setText(prefs.nightscoutSecret)

        when (prefs.windowMode) {
            CalendarWindowMode.IN_PROGRESS -> binding.rbWindowInProgress.isChecked = true
            CalendarWindowMode.UPCOMING -> binding.rbWindowUpcoming.isChecked = true
        }
        when (prefs.updateStrategy) {
            CalendarUpdateStrategy.UPDATE_IN_PLACE -> binding.rbUpdateInPlace.isChecked = true
            CalendarUpdateStrategy.DELETE_AND_INSERT -> binding.rbDeleteInsert.isChecked = true
        }
    }

    private fun setupListeners() {
        binding.switchBridgeEnabled.setOnCheckedChangeListener { _, isChecked ->
            prefs.bridgeEnabled = isChecked
            if (isChecked) {
                BridgeForegroundService.start(this)
            } else {
                BridgeForegroundService.stop(this)
            }
            refreshAllUi()
        }

        binding.btnToggleService.setOnClickListener {
            prefs.bridgeEnabled = true
            binding.switchBridgeEnabled.isChecked = true
            BridgeForegroundService.start(this)
            showToast("已启动/刷新后台保活服务")
            refreshAllUi()
        }

        binding.btnGrantNotificationListener.setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }.onFailure {
                showToast("请到系统设置中开启通知使用权")
            }
        }

        binding.btnGrantCalendar.setOnClickListener {
            calendarPermissionLauncher.launch(
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            )
        }

        binding.btnGrantPostNotification.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                showToast("当前系统版本无需额外授权")
            }
        }

        binding.btnGrantBattery.setOnClickListener {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            runCatching { startActivity(intent) }.onFailure {
                runCatching {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        }

        binding.btnRefreshCalendars.setOnClickListener {
            refreshCalendars()
            showToast("已刷新系统日历列表")
        }

        binding.btnCreateSubCalendar.setOnClickListener {
            if (!CalendarSyncManager.hasCalendarPermission(this)) {
                calendarPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                )
                return@setOnClickListener
            }
            val id = CalendarSyncManager.ensureLocalCgmCalendar(this)
            if (id != null) {
                prefs.targetCalendarId = id
                refreshCalendars()
                showToast("已创建并切换到「血糖监测」本地子日历")
            } else {
                showToast("无法创建本地子日历，请使用系统默认日历")
            }
        }

        binding.spinnerCalendars.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressCalendarSelection) return
                val chosen = calendarOptions.getOrNull(position) ?: return
                prefs.targetCalendarId = chosen.id
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.rgWindowMode.setOnCheckedChangeListener { _, checkedId ->
            prefs.windowMode = if (checkedId == R.id.rbWindowUpcoming) {
                CalendarWindowMode.UPCOMING
            } else {
                CalendarWindowMode.IN_PROGRESS
            }
        }

        binding.rgUpdateStrategy.setOnCheckedChangeListener { _, checkedId ->
            prefs.updateStrategy = if (checkedId == R.id.rbDeleteInsert) {
                CalendarUpdateStrategy.DELETE_AND_INSERT
            } else {
                CalendarUpdateStrategy.UPDATE_IN_PLACE
            }
        }

        binding.btnTestWrite.setOnClickListener {
            if (!CalendarSyncManager.hasCalendarPermission(this)) {
                calendarPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                )
                showToast("请先授予系统日历读写权限")
                return@setOnClickListener
            }
            val result = GlucosePipeline.runManualTest(this)
            showToast(result.message)
            refreshAllUi()
        }

        binding.btnClearEvent.setOnClickListener {
            val msg = CalendarSyncManager.clearCurrentEvent(this, prefs)
            showToast(msg)
            refreshAllUi()
        }

        binding.btnCopyNsUrl.setOnClickListener {
            val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull() ?: prefs.nightscoutPort
            val url = "http://127.0.0.1:$port/api/v1/entries"
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Local Nightscout URL", url))
            showToast("已复制：$url")
        }

        binding.btnSaveConfig.setOnClickListener {
            saveConfigFromInputs()
        }

        binding.btnClearLogs.setOnClickListener {
            prefs.clearNotificationLogs()
            refreshNotificationLogs()
        }
    }

    private fun saveConfigFromInputs() {
        val low = binding.etLowThreshold.text?.toString()?.toFloatOrNull()
        val high = binding.etHighThreshold.text?.toString()?.toFloatOrNull()
        val ttl = binding.etTtlMinutes.text?.toString()?.toIntOrNull()
        val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull()

        if (low == null || high == null || low >= high) {
            showToast("请填写有效的高低血糖阈值（偏低需小于偏高）")
            return
        }
        if (ttl == null || ttl !in 5..60) {
            showToast("过期时间请设置在 5 ~ 60 分钟之间")
            return
        }
        if (port == null || port !in 1024..65535) {
            showToast("Nightscout 端口请设置在 1024 ~ 65535 之间")
            return
        }

        prefs.lowThreshold = low
        prefs.highThreshold = high
        prefs.ttlMinutes = ttl
        prefs.staleAlertEnabled = binding.switchStaleAlert.isChecked
        prefs.targetPackages = binding.etTargetPackages.text?.toString().orEmpty()
        prefs.customRegex = binding.etCustomRegex.text?.toString().orEmpty()
        prefs.nightscoutEnabled = binding.switchNightscout.isChecked
        prefs.nightscoutPort = port
        prefs.nightscoutSecret = binding.etNightscoutSecret.text?.toString().orEmpty()

        if (prefs.bridgeEnabled) {
            BridgeForegroundService.start(this)
        }
        showToast("配置已保存并应用")
        refreshAllUi()
    }

    private fun observePipelineUpdates() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                GlucosePipeline.events.collect {
                    refreshAllUi()
                }
            }
        }
    }

    private fun refreshCalendars() {
        if (!CalendarSyncManager.hasCalendarPermission(this)) {
            calendarOptions = emptyList()
            suppressCalendarSelection = true
            binding.spinnerCalendars.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("请先授予日历权限")
            )
            suppressCalendarSelection = false
            return
        }

        calendarOptions = CalendarSyncManager.listWritableCalendars(this)
        if (calendarOptions.isEmpty()) {
            suppressCalendarSelection = true
            binding.spinnerCalendars.adapter = ArrayAdapter(
                this,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("未检测到可写日历")
            )
            suppressCalendarSelection = false
            return
        }

        val labels = calendarOptions.map { option ->
            val tag = if (option.accountType == "LOCAL") "本地" else option.accountType
            "${option.displayName} ($tag · #${option.id})"
        }
        suppressCalendarSelection = true
        binding.spinnerCalendars.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        val savedId = prefs.targetCalendarId
        val selectedIndex = calendarOptions.indexOfFirst { it.id == savedId }.let { idx ->
            if (idx >= 0) idx else 0
        }
        binding.spinnerCalendars.setSelection(selectedIndex)
        if (savedId <= 0L) {
            prefs.targetCalendarId = calendarOptions[selectedIndex].id
        }
        suppressCalendarSelection = false
    }

    private fun refreshAllUi() {
        val last = prefs.getLastReading()
        binding.tvPreviewTitle.text = last?.formattedTitle ?: "--"

        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
        val serviceState = if (BridgeForegroundService.isRunning) "运行中" else "未运行"
        val nsState = when {
            !prefs.nightscoutEnabled -> "已关闭"
            BridgeForegroundService.nightscoutRunning -> "127.0.0.1:${BridgeForegroundService.activeNightscoutPort} 监听中"
            BridgeForegroundService.lastServerError != null -> "启动异常(${BridgeForegroundService.lastServerError})"
            else -> "待启动"
        }

        val readingInfo = if (last != null) {
            val alertInfo = if (prefs.disconnectAlertSent) "已触发断联提醒" else "正常"
            "来源：${last.source.displayName} · 更新时间：${timeFmt.format(Date(last.timestampMs))}\n" +
                "状态：$alertInfo · 后台服务：$serviceState · 本地NS：$nsState"
        } else {
            "等待接收欧态通知 / 本地广播 / 本地 Nightscout 数据\n" +
                "后台服务：$serviceState · 本地NS：$nsState"
        }
        binding.tvStatusMeta.text = readingInfo
        binding.tvCalendarSyncStatus.text = "日历状态：${prefs.lastCalendarSyncStatus}"

        refreshPermissionsUi()
        refreshNotificationLogs()
    }

    private fun refreshPermissionsUi() {
        val nlOk = OttaiNotificationListenerService.isEnabled(this)
        binding.tvPermNotificationListener.text = if (nlOk) "通知使用权：已开启" else "通知使用权：未开启（必开）"
        binding.tvPermNotificationListener.setTextColor(statusColor(nlOk))

        val calOk = CalendarSyncManager.hasCalendarPermission(this)
        binding.tvPermCalendar.text = if (calOk) "系统日历读写：已授权" else "系统日历读写：未授权（必开）"
        binding.tvPermCalendar.setTextColor(statusColor(calOk))

        val postOk = BridgeNotifications.hasPostNotificationPermission(this)
        binding.tvPermPostNotification.text = if (postOk) "通知发送权限：已授权" else "通知发送权限：未授权（断联提醒用）"
        binding.tvPermPostNotification.setTextColor(statusColor(postOk))

        val pm = getSystemService(PowerManager::class.java)
        val batteryOk = pm?.isIgnoringBatteryOptimizations(packageName) == true
        binding.tvPermBattery.text = if (batteryOk) "忽略电池优化：已开启" else "忽略电池优化：未关闭（防杀后台）"
        binding.tvPermBattery.setTextColor(statusColor(batteryOk))
    }

    private fun refreshNotificationLogs() {
        val logs = prefs.getNotificationLogs()
        if (logs.isEmpty()) {
            binding.tvNotificationLogs.text =
                "暂无捕获记录。授予「通知使用权」且欧态健康有常驻通知后，将在此显示原始文案与解析结果。"
            return
        }
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
        val text = logs.joinToString("\n\n") { item ->
            val timeStr = fmt.format(Date(item.capturedAtMs))
            "[$timeStr] ${item.packageName} (${item.channelId ?: "-"})\n" +
                "标题: ${item.title}\n" +
                "正文: ${item.text}\n" +
                "结果: ${item.outcome}"
        }
        binding.tvNotificationLogs.text = text
    }

    private fun statusColor(ok: Boolean): Int {
        val resId = if (ok) R.color.status_ok else R.color.status_warn
        return ContextCompat.getColor(this, resId)
    }

    private fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
