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
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.calendar.CalendarSyncManager
import com.dialplate.cgmbridge.core.AppLocaleHelper
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CalendarOption
import com.dialplate.cgmbridge.core.CalendarUpdateStrategy
import com.dialplate.cgmbridge.core.CalendarWindowMode
import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.SupportTier
import com.dialplate.cgmbridge.databinding.ActivityMainBinding
import com.dialplate.cgmbridge.device.DeviceBrand
import com.dialplate.cgmbridge.device.DeviceSettingsLauncher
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
    private val brandOptions: List<DeviceBrand> = DeviceBrand.selectableGuides()
    private val presetOptions: List<CgmPreset> = CgmPreset.entries.toList()
    private var selectedGuideBrand: DeviceBrand = DeviceBrand.GOOGLE_AOSP
    private var selectedPreset: CgmPreset = CgmPreset.OTTAI_5M

    private var suppressCalendarSelection = false
    private var suppressLanguageSelection = false
    private var suppressBrandSelection = false
    private var suppressPresetSelection = false
    private var suppressAutoCustomSwitch = false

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
        if (prefs.migrateToV2IfNeeded()) {
            showToast(getString(R.string.toast_migrated_v2))
        }
        BridgeNotifications.ensureChannels(this)
        applySystemBarInsets()
        syncLanguageToggleFromAppCompat()
        setupDeviceBrandSection()
        setupCgmPresetSection()
        bindStaticInputsFromPrefs()
        setupListeners()
        observePipelineUpdates()

        if (prefs.bridgeEnabled && !BridgeForegroundService.isRunning) {
            BridgeForegroundService.start(this)
        }
    }

    override fun onResume() {
        super.onResume()
        BridgeNotifications.ensureChannels(this)
        BridgeNotifications.updateKeepAliveIfActive(this, prefs.getLastReading(), prefs)
        OttaiNotificationListenerService.requestRebindIfEnabled(this)
        syncLanguageToggleFromAppCompat()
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

    private fun syncLanguageToggleFromAppCompat() {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val targetButtonId = when {
            tags.startsWith("zh", ignoreCase = true) -> R.id.btnLangZh
            tags.startsWith("en", ignoreCase = true) -> R.id.btnLangEn
            else -> R.id.btnLangSystem
        }
        suppressLanguageSelection = true
        if (binding.toggleLanguage.checkedButtonId != targetButtonId) {
            binding.toggleLanguage.check(targetButtonId)
        }
        suppressLanguageSelection = false
    }

    private fun setupDeviceBrandSection() {
        val detected = DeviceSettingsLauncher.detectCurrentBrand()
        selectedGuideBrand = detected

        binding.tvDetectedDevice.text = getString(
            R.string.detected_device_label,
            Build.MANUFACTURER,
            Build.MODEL,
            DeviceSettingsLauncher.brandDisplayName(this, detected)
        )

        val labels = brandOptions.map { DeviceSettingsLauncher.brandDisplayName(this, it) }
        suppressBrandSelection = true
        binding.spinnerDeviceBrand.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        val defaultIdx = brandOptions.indexOf(detected).coerceAtLeast(0)
        binding.spinnerDeviceBrand.setSelection(defaultIdx)
        suppressBrandSelection = false

        binding.tvBrandGuide.text = DeviceSettingsLauncher.brandGuideText(this, selectedGuideBrand)
    }

    private fun setupCgmPresetSection() {
        selectedPreset = CgmPreset.fromId(prefs.cgmProfileId)
        val labels = presetOptions.map { presetDisplayName(it) }

        suppressPresetSelection = true
        binding.spinnerCgmPreset.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            labels
        )
        val idx = presetOptions.indexOf(selectedPreset).coerceAtLeast(0)
        binding.spinnerCgmPreset.setSelection(idx)
        suppressPresetSelection = false

        binding.tvCgmPresetHint.text = presetHintText(selectedPreset)
    }

    private fun bindStaticInputsFromPrefs() {
        suppressAutoCustomSwitch = true
        binding.switchBridgeEnabled.isChecked = prefs.bridgeEnabled
        binding.etLowThreshold.setText(prefs.lowThreshold.toString())
        binding.etHighThreshold.setText(prefs.highThreshold.toString())
        binding.etCalendarDisplayMinutes.setText(prefs.calendarDisplayMinutes.toString())
        binding.etDisconnectAlertMinutes.setText(prefs.disconnectAlertMinutes.toString())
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
        suppressAutoCustomSwitch = false
        updateDisplayWindowWarning()
    }

    private fun setupListeners() {
        binding.toggleLanguage.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || suppressLanguageSelection) return@addOnButtonCheckedListener
            val targetTags = when (checkedId) {
                R.id.btnLangZh -> "zh-CN"
                R.id.btnLangEn -> "en"
                else -> ""
            }
            val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
            val alreadyMatches = when {
                targetTags.isEmpty() -> currentTags.isEmpty()
                targetTags.startsWith("zh") -> currentTags.startsWith("zh", ignoreCase = true)
                targetTags.startsWith("en") -> currentTags.startsWith("en", ignoreCase = true)
                else -> currentTags == targetTags
            }
            if (!alreadyMatches) {
                val newLocales = if (targetTags.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(targetTags)
                }
                AppCompatDelegate.setApplicationLocales(newLocales)
            }
        }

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
            showToast(getString(R.string.toast_service_started))
            refreshAllUi()
        }

        binding.btnGrantNotificationListener.setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }.onFailure {
                showToast(getString(R.string.toast_nl_settings_error))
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
                showToast(getString(R.string.toast_no_post_perm_needed))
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

        binding.btnHideKeepAliveNotification.setOnClickListener {
            val openedChannel = DeviceSettingsLauncher.openKeepAliveChannelSettings(this)
            if (!openedChannel) {
                showToast(getString(R.string.toast_keepalive_settings_fallback))
            }
        }

        binding.spinnerDeviceBrand.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressBrandSelection) return
                val chosen = brandOptions.getOrNull(position) ?: return
                selectedGuideBrand = chosen
                binding.tvBrandGuide.text = DeviceSettingsLauncher.brandGuideText(this@MainActivity, chosen)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        binding.btnOpenBrandSettings.setOnClickListener {
            val targetBrand = if (selectedGuideBrand == DeviceBrand.CROSS_PLATFORM_NOTE) {
                DeviceSettingsLauncher.detectCurrentBrand()
            } else {
                selectedGuideBrand
            }
            val openedOem = DeviceSettingsLauncher.openAutoStartOrAppSettings(this, targetBrand)
            if (!openedOem) {
                showToast(getString(R.string.toast_brand_settings_fallback))
            }
        }

        binding.spinnerCgmPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressPresetSelection) return
                val chosen = presetOptions.getOrNull(position) ?: return
                selectedPreset = chosen
                prefs.cgmProfileId = chosen.id
                binding.tvCgmPresetHint.text = presetHintText(chosen)

                if (chosen != CgmPreset.CUSTOM) {
                    suppressAutoCustomSwitch = true
                    binding.etCalendarDisplayMinutes.setText(chosen.defaultDisplayMinutes.toString())
                    binding.etDisconnectAlertMinutes.setText(chosen.defaultAlertMinutes.toString())
                    binding.etTargetPackages.setText(chosen.defaultPackages)
                    prefs.minWriteIntervalSec = chosen.defaultMinWriteIntervalSec
                    suppressAutoCustomSwitch = false
                }
                updateDisplayWindowWarning()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val timingWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (suppressAutoCustomSwitch) return
                val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
                val alertMin = binding.etDisconnectAlertMinutes.text?.toString()?.toIntOrNull()
                if (selectedPreset != CgmPreset.CUSTOM &&
                    (displayMin != selectedPreset.defaultDisplayMinutes ||
                        alertMin != selectedPreset.defaultAlertMinutes)
                ) {
                    selectedPreset = CgmPreset.CUSTOM
                    prefs.cgmProfileId = CgmPreset.CUSTOM.id
                    suppressPresetSelection = true
                    binding.spinnerCgmPreset.setSelection(presetOptions.indexOf(CgmPreset.CUSTOM).coerceAtLeast(0))
                    suppressPresetSelection = false
                    binding.tvCgmPresetHint.text = presetHintText(CgmPreset.CUSTOM)
                }
                updateDisplayWindowWarning()
            }
        }
        binding.etCalendarDisplayMinutes.addTextChangedListener(timingWatcher)
        binding.etDisconnectAlertMinutes.addTextChangedListener(timingWatcher)

        binding.btnRefreshCalendars.setOnClickListener {
            refreshCalendars()
            showToast(getString(R.string.toast_calendars_refreshed))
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
                showToast(getString(R.string.toast_sub_calendar_created))
            } else {
                showToast(getString(R.string.toast_sub_calendar_failed))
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
                showToast(getString(R.string.toast_grant_calendar_first))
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

        binding.btnUseAltPort.setOnClickListener {
            prefs.nightscoutPort = BridgePrefs.ALT_NIGHTSCOUT_PORT
            binding.etNightscoutPort.setText(BridgePrefs.ALT_NIGHTSCOUT_PORT.toString())
            if (prefs.bridgeEnabled) {
                BridgeForegroundService.start(this)
            }
            showToast(getString(R.string.toast_port_switched))
            refreshAllUi()
        }

        binding.btnCopyNsUrl.setOnClickListener {
            val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull() ?: prefs.nightscoutPort
            val url = "http://127.0.0.1:$port/api/v1/entries"
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Local Nightscout URL", url))
            showToast(getString(R.string.toast_copied_ns_url, url))
        }

        binding.btnSaveConfig.setOnClickListener {
            saveConfigFromInputs()
        }

        binding.btnShareLogs.setOnClickListener {
            shareCapturedLogs()
        }

        binding.btnClearLogs.setOnClickListener {
            prefs.clearNotificationLogs()
            refreshNotificationLogs()
        }
    }

    private fun saveConfigFromInputs() {
        val low = binding.etLowThreshold.text?.toString()?.toFloatOrNull()
        val high = binding.etHighThreshold.text?.toString()?.toFloatOrNull()
        val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
        val alertMin = binding.etDisconnectAlertMinutes.text?.toString()?.toIntOrNull()
        val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull()

        if (low == null || high == null || low >= high) {
            showToast(getString(R.string.toast_invalid_thresholds))
            return
        }
        if (displayMin == null || displayMin !in 2..60) {
            showToast(getString(R.string.toast_invalid_display_minutes))
            return
        }
        if (alertMin == null || alertMin !in 5..180) {
            showToast(getString(R.string.toast_invalid_alert_minutes))
            return
        }
        if (port == null || port !in 1024..65535) {
            showToast(getString(R.string.toast_invalid_port))
            return
        }

        prefs.cgmProfileId = selectedPreset.id
        prefs.lowThreshold = low
        prefs.highThreshold = high
        prefs.calendarDisplayMinutes = displayMin
        prefs.disconnectAlertMinutes = alertMin
        prefs.minWriteIntervalSec = if (selectedPreset != CgmPreset.CUSTOM) {
            selectedPreset.defaultMinWriteIntervalSec
        } else {
            if (displayMin <= 3) 90 else 0
        }
        prefs.staleAlertEnabled = binding.switchStaleAlert.isChecked
        prefs.targetPackages = binding.etTargetPackages.text?.toString().orEmpty()
        prefs.customRegex = binding.etCustomRegex.text?.toString().orEmpty()
        prefs.nightscoutEnabled = binding.switchNightscout.isChecked
        prefs.nightscoutPort = port
        prefs.nightscoutSecret = binding.etNightscoutSecret.text?.toString().orEmpty()

        if (prefs.bridgeEnabled) {
            BridgeForegroundService.start(this)
        }
        showToast(getString(R.string.toast_config_saved))
        refreshAllUi()
    }

    private fun updateDisplayWindowWarning() {
        val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
        if (displayMin != null && selectedPreset != CgmPreset.CUSTOM && displayMin <= selectedPreset.cadenceMinutes) {
            binding.tvDisplayWindowWarning.text = getString(
                R.string.warning_display_le_cadence,
                displayMin,
                selectedPreset.cadenceMinutes
            )
            binding.tvDisplayWindowWarning.visibility = View.VISIBLE
        } else {
            binding.tvDisplayWindowWarning.visibility = View.GONE
        }
    }

    private fun shareCapturedLogs() {
        val logs = prefs.getNotificationLogs()
        if (logs.isEmpty()) {
            showToast(getString(R.string.toast_no_logs_to_share))
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_logs_title))
            putExtra(Intent.EXTRA_TEXT, binding.tvNotificationLogs.text.toString())
        }
        startActivity(Intent.createChooser(intent, getString(R.string.share_logs_title)))
    }

    private fun presetDisplayName(preset: CgmPreset): String {
        val resId = when (preset) {
            CgmPreset.OTTAI_5M -> R.string.cgm_preset_ottai_5m
            CgmPreset.JUGGLUCO_1M -> R.string.cgm_preset_juggluco_1m
            CgmPreset.XDRIP_5M -> R.string.cgm_preset_xdrip_5m
            CgmPreset.SYAI_5M -> R.string.cgm_preset_syai_5m
            CgmPreset.AIDEX_X_1M -> R.string.cgm_preset_aidex_x_1m
            CgmPreset.YUWELL_3M -> R.string.cgm_preset_yuwell_3m
            CgmPreset.SINOCARE_3M -> R.string.cgm_preset_sinocare_3m
            CgmPreset.MEDTRUM_2M -> R.string.cgm_preset_medtrum_2m
            CgmPreset.CUSTOM -> R.string.cgm_preset_custom
        }
        return getString(resId)
    }

    private fun presetHintText(preset: CgmPreset): String {
        if (preset == CgmPreset.CUSTOM) {
            return getString(R.string.preset_hint_custom)
        }
        return buildString {
            append(
                getString(
                    R.string.preset_hint_format,
                    preset.tier.name,
                    preset.cadenceMinutes,
                    preset.defaultMinWriteIntervalSec
                )
            )
            if (preset.defaultPackages.isBlank()) {
                append(getString(R.string.preset_hint_broadcast_note))
            } else if (preset.tier == SupportTier.D) {
                append(getString(R.string.preset_hint_tier_d_note))
            }
        }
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
                listOf(getString(R.string.calendar_perm_needed_item))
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
                listOf(getString(R.string.calendar_none_found_item))
            )
            suppressCalendarSelection = false
            return
        }

        val labels = calendarOptions.map { option ->
            val tag = if (option.accountType == "LOCAL") {
                getString(R.string.calendar_tag_local)
            } else {
                option.accountType
            }
            getString(R.string.calendar_spinner_item, option.displayName, tag, option.id)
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

        val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
        val timeFmt = SimpleDateFormat("HH:mm:ss", uiLocale)
        val serviceState = if (BridgeForegroundService.isRunning) {
            getString(R.string.state_running)
        } else {
            getString(R.string.state_stopped)
        }
        val nsState = when {
            !prefs.nightscoutEnabled -> getString(R.string.state_ns_off)
            BridgeForegroundService.nightscoutRunning ->
                getString(R.string.state_ns_listening, BridgeForegroundService.activeNightscoutPort)
            BridgeForegroundService.lastServerError != null ->
                getString(R.string.state_ns_error, BridgeForegroundService.lastServerError.orEmpty())
            else -> getString(R.string.state_ns_pending)
        }

        val readingInfo = if (last != null) {
            val alertInfo = if (prefs.disconnectAlertSent) {
                getString(R.string.alert_state_sent)
            } else {
                getString(R.string.alert_state_normal)
            }
            getString(
                R.string.status_reading_meta,
                AppLocaleHelper.sourceLabel(this, last.source),
                timeFmt.format(Date(last.timestampMs)),
                alertInfo,
                serviceState,
                nsState
            )
        } else {
            getString(R.string.status_waiting_input, serviceState, nsState)
        }
        binding.tvStatusMeta.text = readingInfo

        val syncStatusText = prefs.lastCalendarSyncStatus.ifBlank {
            getString(R.string.status_not_synced_yet)
        }
        binding.tvCalendarSyncStatus.text = getString(R.string.status_calendar_line, syncStatusText)

        if (prefs.nightscoutEnabled && BridgeForegroundService.nightscoutPortConflict) {
            binding.tvPortConflict.text = getString(R.string.port_conflict_message, prefs.nightscoutPort)
            binding.layoutPortConflict.visibility = View.VISIBLE
        } else {
            binding.layoutPortConflict.visibility = View.GONE
        }

        refreshPermissionsUi()
        refreshNotificationLogs()
    }

    private fun refreshPermissionsUi() {
        val nlOk = OttaiNotificationListenerService.isEnabled(this)
        binding.tvPermNotificationListener.text =
            getString(if (nlOk) R.string.perm_nl_granted else R.string.perm_nl_missing)
        binding.tvPermNotificationListener.setTextColor(statusColor(nlOk))

        val calOk = CalendarSyncManager.hasCalendarPermission(this)
        binding.tvPermCalendar.text =
            getString(if (calOk) R.string.perm_calendar_granted else R.string.perm_calendar_missing)
        binding.tvPermCalendar.setTextColor(statusColor(calOk))

        val postOk = BridgeNotifications.hasPostNotificationPermission(this)
        binding.tvPermPostNotification.text =
            getString(if (postOk) R.string.perm_post_granted else R.string.perm_post_missing)
        binding.tvPermPostNotification.setTextColor(statusColor(postOk))

        val pm = getSystemService(PowerManager::class.java)
        val batteryOk = pm?.isIgnoringBatteryOptimizations(packageName) == true
        binding.tvPermBattery.text =
            getString(if (batteryOk) R.string.perm_battery_granted else R.string.perm_battery_missing)
        binding.tvPermBattery.setTextColor(statusColor(batteryOk))
    }

    private fun refreshNotificationLogs() {
        val logs = prefs.getNotificationLogs()
        if (logs.isEmpty()) {
            binding.tvNotificationLogs.text = getString(R.string.logs_empty)
            return
        }
        val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
        val fmt = SimpleDateFormat("HH:mm:ss", uiLocale)
        val text = logs.joinToString("\n\n") { item ->
            getString(
                R.string.log_entry_format,
                fmt.format(Date(item.capturedAtMs)),
                item.packageName,
                item.channelId ?: "-",
                item.title,
                item.text,
                item.outcome
            )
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
