package com.dialplate.cgmbridge.ui

import android.Manifest
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.AttrRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.calendar.CalendarSyncManager
import com.dialplate.cgmbridge.core.AppLocaleHelper
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CalendarOption
import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.ProcessedReading
import com.dialplate.cgmbridge.databinding.ActivityMainBinding
import com.dialplate.cgmbridge.device.DeviceBrand
import com.dialplate.cgmbridge.device.DeviceSettingsLauncher
import com.dialplate.cgmbridge.ingest.OttaiNotificationListenerService
import com.dialplate.cgmbridge.service.BridgeForegroundService
import com.dialplate.cgmbridge.service.BridgeNotifications
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: BridgePrefs

    private var calendarOptions: List<CalendarOption> = emptyList()
    private var detectedBrand: DeviceBrand = DeviceBrand.GOOGLE_AOSP

    private var suppressLanguageSelection = false
    private var suppressPresetSelection = false
    private var checklistExpanded = true
    private var checklistUserToggled = false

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
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            checklistExpanded = savedInstanceState.getBoolean(KEY_CHECKLIST_EXPANDED, true)
            checklistUserToggled = savedInstanceState.getBoolean(KEY_CHECKLIST_USER_TOGGLED, false)
        }

        prefs = BridgePrefs(this)
        if (prefs.migrateToV2IfNeeded()) {
            showSnackbar(getString(R.string.toast_migrated_v2))
        }
        detectedBrand = DeviceSettingsLauncher.detectCurrentBrand()

        BridgeNotifications.ensureChannels(this)
        binding.rootScrollView.applyEdgeToEdgeInsets()

        registerFragmentResults()
        syncLanguageToggleFromAppCompat()
        syncBridgeSwitchFromPrefs()
        setupListeners()
        observePipelineAndTicker()

        if (prefs.bridgeEnabled && !BridgeForegroundService.isRunning) {
            BridgeForegroundService.start(this)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_CHECKLIST_EXPANDED, checklistExpanded)
        outState.putBoolean(KEY_CHECKLIST_USER_TOGGLED, checklistUserToggled)
    }

    override fun onResume() {
        super.onResume()
        BridgeNotifications.ensureChannels(this)
        BridgeNotifications.updateKeepAliveIfActive(this, prefs.getLastReading(), prefs)
        OttaiNotificationListenerService.requestRebindIfEnabled(this)
        syncLanguageToggleFromAppCompat()
        syncBridgeSwitchFromPrefs()
        refreshCalendars()
        refreshAllUi()
    }

    private fun registerFragmentResults() {
        supportFragmentManager.setFragmentResultListener(
            MorePresetsBottomSheet.REQUEST_KEY,
            this
        ) { _, bundle ->
            val presetId = bundle.getString(MorePresetsBottomSheet.RESULT_PRESET_ID)
            val openAdvanced = bundle.getBoolean(MorePresetsBottomSheet.RESULT_OPEN_ADVANCED, false)
            refreshAllUi()
            if (openAdvanced) {
                showSheetIfAbsent(AdvancedSettingsBottomSheet.TAG) {
                    AdvancedSettingsBottomSheet()
                }
            } else if (presetId != null) {
                val preset = CgmPreset.fromId(presetId)
                showSnackbar(
                    getString(
                        R.string.toast_preset_applied,
                        CgmPresetUiHelper.shortLabel(this, preset)
                    )
                )
            }
        }

        supportFragmentManager.setFragmentResultListener(
            MorePresetsBottomSheet.REQUEST_KEY_DISMISSED,
            this
        ) { _, _ ->
            refreshAllUi()
        }

        supportFragmentManager.setFragmentResultListener(
            AdvancedSettingsBottomSheet.REQUEST_KEY,
            this
        ) { _, bundle ->
            if (bundle.getBoolean(AdvancedSettingsBottomSheet.RESULT_SAVED, false)) {
                showSnackbar(getString(R.string.toast_config_saved))
                refreshAllUi()
            }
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

    private fun syncBridgeSwitchFromPrefs() {
        if (binding.switchBridgeEnabled.isChecked != prefs.bridgeEnabled) {
            binding.switchBridgeEnabled.isChecked = prefs.bridgeEnabled
        }
    }

    private fun setupListeners() {
        binding.btnHeaderLogs.setOnClickListener {
            showSheetIfAbsent(NotificationLogsBottomSheet.TAG) { NotificationLogsBottomSheet() }
        }
        binding.btnHeaderAdvanced.setOnClickListener {
            showSheetIfAbsent(AdvancedSettingsBottomSheet.TAG) { AdvancedSettingsBottomSheet() }
        }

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
            if (prefs.bridgeEnabled == isChecked) return@setOnCheckedChangeListener
            prefs.bridgeEnabled = isChecked
            if (isChecked) {
                BridgeForegroundService.start(this)
            } else {
                BridgeForegroundService.stop(this)
            }
            refreshAllUi()
        }

        binding.btnRestartService.setOnClickListener {
            prefs.bridgeEnabled = true
            syncBridgeSwitchFromPrefs()
            BridgeForegroundService.start(this)
            showSnackbar(getString(R.string.toast_service_restarted))
            refreshAllUi()
        }

        binding.btnUseAltPort.setOnClickListener {
            prefs.nightscoutPort = BridgePrefs.ALT_NIGHTSCOUT_PORT
            if (prefs.bridgeEnabled) {
                BridgeForegroundService.start(this)
            }
            showSnackbar(getString(R.string.toast_port_switched))
            refreshAllUi()
        }

        binding.layoutChecklistHeader.setOnClickListener {
            checklistUserToggled = true
            checklistExpanded = !checklistExpanded
            applyChecklistExpansion(animate = true)
        }

        binding.btnGrantNotificationListener.setOnClickListener {
            runCatching {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }.onFailure {
                showSnackbar(getString(R.string.toast_nl_settings_error))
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
                showSnackbar(getString(R.string.toast_no_post_perm_needed))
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
                showSnackbar(getString(R.string.toast_keepalive_settings_fallback))
            }
        }

        binding.btnChecklistOemSettings.setOnClickListener {
            val openedOem = DeviceSettingsLauncher.openAutoStartOrAppSettings(this, detectedBrand)
            if (!openedOem) {
                showSnackbar(getString(R.string.toast_brand_settings_fallback))
            }
        }

        binding.btnTestWrite.setOnClickListener {
            if (!CalendarSyncManager.hasCalendarPermission(this)) {
                calendarPermissionLauncher.launch(
                    arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                )
                showSnackbar(getString(R.string.toast_grant_calendar_first))
                return@setOnClickListener
            }
            val result = GlucosePipeline.runManualTest(this)
            showSnackbar(result.message)
            refreshAllUi()
        }

        binding.chipGroupCgmPreset.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressPresetSelection) return@setOnCheckedStateChangeListener
            val preset = when (checkedIds.firstOrNull()) {
                R.id.chipPresetOttai -> CgmPreset.OTTAI_5M
                R.id.chipPresetJuggluco -> CgmPreset.JUGGLUCO_1M
                R.id.chipPresetXdrip -> CgmPreset.XDRIP_5M
                else -> return@setOnCheckedStateChangeListener
            }
            CgmPresetUiHelper.applyPresetToPrefs(prefs, preset)
            if (prefs.bridgeEnabled) {
                BridgeForegroundService.start(this)
            }
            BridgeNotifications.updateKeepAliveIfActive(this, prefs.getLastReading(), prefs)
            showSnackbar(
                getString(R.string.toast_preset_applied, CgmPresetUiHelper.shortLabel(this, preset))
            )
            refreshAllUi()
        }

        binding.chipPresetMore.setOnClickListener {
            showSheetIfAbsent(MorePresetsBottomSheet.TAG) { MorePresetsBottomSheet() }
        }

        binding.actvCalendars.setOnItemClickListener { _, _, position, _ ->
            val chosen = calendarOptions.getOrNull(position) ?: return@setOnItemClickListener
            prefs.targetCalendarId = chosen.id
        }

        binding.btnRefreshCalendars.setOnClickListener {
            refreshCalendars()
            showSnackbar(getString(R.string.toast_calendars_refreshed))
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
                showSnackbar(getString(R.string.toast_sub_calendar_created))
            } else {
                showSnackbar(getString(R.string.toast_sub_calendar_failed))
            }
        }

        binding.btnClearEvent.setOnClickListener {
            confirmClearCalendarEvent()
        }

        binding.rowAdvancedSettings.setOnClickListener {
            showSheetIfAbsent(AdvancedSettingsBottomSheet.TAG) { AdvancedSettingsBottomSheet() }
        }
        binding.rowNotificationLogs.setOnClickListener {
            showSheetIfAbsent(NotificationLogsBottomSheet.TAG) { NotificationLogsBottomSheet() }
        }
        binding.rowBrandGuide.setOnClickListener {
            showSheetIfAbsent(BrandGuideBottomSheet.TAG) { BrandGuideBottomSheet() }
        }
    }

    private fun observePipelineAndTicker() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    GlucosePipeline.events.collect {
                        refreshAllUi()
                    }
                }
                launch {
                    while (isActive) {
                        delay(UI_TICK_INTERVAL_MS)
                        refreshAllUi()
                    }
                }
            }
        }
    }

    private fun refreshCalendars() {
        if (!CalendarSyncManager.hasCalendarPermission(this)) {
            calendarOptions = emptyList()
            val items = listOf(getString(R.string.calendar_perm_needed_item))
            binding.actvCalendars.setAdapter(
                ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
            )
            binding.actvCalendars.setText(items.first(), false)
            return
        }

        calendarOptions = CalendarSyncManager.listWritableCalendars(this)
        if (calendarOptions.isEmpty()) {
            val items = listOf(getString(R.string.calendar_none_found_item))
            binding.actvCalendars.setAdapter(
                ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
            )
            binding.actvCalendars.setText(items.first(), false)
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
        binding.actvCalendars.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        )
        val savedId = prefs.targetCalendarId
        val selectedIndex = calendarOptions.indexOfFirst { it.id == savedId }.let { idx ->
            if (idx >= 0) idx else 0
        }
        binding.actvCalendars.setText(labels[selectedIndex], false)
        if (savedId <= 0L) {
            prefs.targetCalendarId = calendarOptions[selectedIndex].id
        }
    }

    private fun refreshAllUi() {
        val nowMs = System.currentTimeMillis()
        val permissions = collectPermissionSnapshot()
        val selectedPreset = CgmPreset.fromId(prefs.cgmProfileId)
        val lastReading = prefs.getLastReading()

        val snapshot = BridgeUiStateCalculator.compute(
            bridgeEnabled = prefs.bridgeEnabled,
            serviceRunning = BridgeForegroundService.isRunning,
            nightscoutEnabled = prefs.nightscoutEnabled,
            nightscoutPortConflict = BridgeForegroundService.nightscoutPortConflict,
            selectedPreset = selectedPreset,
            targetPackages = prefs.targetPackages,
            lowThreshold = prefs.lowThreshold.toDouble(),
            highThreshold = prefs.highThreshold.toDouble(),
            calendarDisplayMinutes = prefs.calendarDisplayMinutes,
            disconnectAlertMinutes = prefs.disconnectAlertMinutes,
            disconnectAlertSent = prefs.disconnectAlertSent,
            lastSeenAtMs = prefs.lastSeenAtMs,
            lastEventId = prefs.lastEventId,
            lastEventEndMs = prefs.lastEventEndMs,
            lastReading = lastReading,
            permissions = permissions,
            nowMs = nowMs
        )

        renderHeroCard(snapshot, lastReading)
        renderPortConflictBanner(snapshot)
        renderChecklist(permissions)
        renderDailyControls(snapshot, selectedPreset)
        renderSecondarySummaries()
    }

    private fun collectPermissionSnapshot(): PermissionSnapshot {
        val pm = getSystemService(PowerManager::class.java)
        return PermissionSnapshot(
            notificationListenerGranted = OttaiNotificationListenerService.isEnabled(this),
            calendarGranted = CalendarSyncManager.hasCalendarPermission(this),
            postNotificationGranted = BridgeNotifications.hasPostNotificationPermission(this),
            batteryIgnored = pm?.isIgnoringBatteryOptimizations(packageName) == true,
            keepAliveChannelHidden = BridgeNotifications.isKeepAliveChannelHidden(this),
            disconnectChannelEnabled = BridgeNotifications.isDisconnectChannelEnabled(this)
        )
    }

    private fun renderHeroCard(snapshot: BridgeUiSnapshot, lastReading: ProcessedReading?) {
        when (snapshot.syncHealth) {
            SyncHealthState.SYNCING_LIVE -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusOkContainer,
                fgAttr = R.attr.dpColorOnStatusOkContainer,
                iconRes = R.drawable.ic_check_circle,
                text = getString(R.string.sync_health_live)
            )
            SyncHealthState.WATCH_CARD_HIDDEN -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusWarnContainer,
                fgAttr = R.attr.dpColorOnStatusWarnContainer,
                iconRes = R.drawable.ic_visibility_off,
                text = getString(R.string.sync_health_card_hidden)
            )
            SyncHealthState.DISCONNECTED -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusErrorContainer,
                fgAttr = R.attr.dpColorOnStatusErrorContainer,
                iconRes = R.drawable.ic_warning,
                text = getString(R.string.sync_health_disconnected, snapshot.heartbeatAgeMinutes)
            )
            SyncHealthState.SETUP_INCOMPLETE -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusWarnContainer,
                fgAttr = R.attr.dpColorOnStatusWarnContainer,
                iconRes = R.drawable.ic_warning,
                text = getString(R.string.sync_health_setup)
            )
            SyncHealthState.SERVICE_STOPPED -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusErrorContainer,
                fgAttr = R.attr.dpColorOnStatusErrorContainer,
                iconRes = R.drawable.ic_warning,
                text = getString(R.string.sync_health_stopped)
            )
            SyncHealthState.BRIDGE_PAUSED -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusNeutralContainer,
                fgAttr = R.attr.dpColorOnStatusNeutralContainer,
                iconRes = R.drawable.ic_pause_circle,
                text = getString(R.string.sync_health_paused)
            )
            SyncHealthState.WAITING_FOR_DATA -> applyPillStyle(
                card = binding.pillSyncStatus,
                icon = binding.ivSyncStatusIcon,
                label = binding.tvSyncStatusLabel,
                bgAttr = R.attr.dpColorStatusNeutralContainer,
                fgAttr = R.attr.dpColorOnStatusNeutralContainer,
                iconRes = R.drawable.ic_schedule,
                text = getString(R.string.sync_health_waiting)
            )
        }

        binding.tvPreviewTitle.text = lastReading?.formattedTitle ?: "--"
        val readingColorAttr = when (snapshot.glucoseZone) {
            GlucoseZone.HIGH -> R.attr.dpColorWatchReadingHigh
            GlucoseZone.LOW -> R.attr.dpColorWatchReadingLow
            GlucoseZone.NORMAL -> R.attr.dpColorWatchReadingNormal
            GlucoseZone.EMPTY -> R.attr.dpColorWatchReadingMuted
        }
        binding.tvPreviewTitle.setTextColor(binding.tvPreviewTitle.resolveThemeColor(readingColorAttr))

        binding.tvWatchSpanBadge.text = when {
            !prefs.bridgeEnabled -> getString(R.string.watch_span_paused)
            lastReading == null -> getString(R.string.watch_span_waiting)
            snapshot.isPastWatchSpan -> getString(R.string.watch_span_hidden)
            snapshot.remainingWatchSpanMinutes > 0L ->
                getString(R.string.watch_span_live, snapshot.remainingWatchSpanMinutes)
            else -> getString(R.string.watch_span_live_short)
        }

        when (snapshot.glucoseZone) {
            GlucoseZone.NORMAL -> applyPillStyle(
                card = binding.pillGlucoseZone,
                icon = binding.ivGlucoseZoneIcon,
                label = binding.tvGlucoseZoneLabel,
                bgAttr = R.attr.dpColorStatusOkContainer,
                fgAttr = R.attr.dpColorOnStatusOkContainer,
                iconRes = R.drawable.ic_check_circle,
                text = getString(R.string.zone_normal)
            )
            GlucoseZone.HIGH -> applyPillStyle(
                card = binding.pillGlucoseZone,
                icon = binding.ivGlucoseZoneIcon,
                label = binding.tvGlucoseZoneLabel,
                bgAttr = R.attr.dpColorStatusWarnContainer,
                fgAttr = R.attr.dpColorOnStatusWarnContainer,
                iconRes = R.drawable.ic_arrow_upward,
                text = getString(R.string.zone_high, formatThreshold(prefs.highThreshold))
            )
            GlucoseZone.LOW -> applyPillStyle(
                card = binding.pillGlucoseZone,
                icon = binding.ivGlucoseZoneIcon,
                label = binding.tvGlucoseZoneLabel,
                bgAttr = R.attr.dpColorStatusErrorContainer,
                fgAttr = R.attr.dpColorOnStatusErrorContainer,
                iconRes = R.drawable.ic_arrow_downward,
                text = getString(R.string.zone_low, formatThreshold(prefs.lowThreshold))
            )
            GlucoseZone.EMPTY -> applyPillStyle(
                card = binding.pillGlucoseZone,
                icon = binding.ivGlucoseZoneIcon,
                label = binding.tvGlucoseZoneLabel,
                bgAttr = R.attr.dpColorStatusNeutralContainer,
                fgAttr = R.attr.dpColorOnStatusNeutralContainer,
                iconRes = R.drawable.ic_schedule,
                text = getString(R.string.zone_empty)
            )
        }

        binding.tvDeltaHint.visibility = if (snapshot.missingDelta) View.VISIBLE else View.GONE

        val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
        val timeFmt = SimpleDateFormat("HH:mm:ss", uiLocale)
        binding.tvHeartbeatMeta.text = if (lastReading != null) {
            getString(
                R.string.heartbeat_line,
                AppLocaleHelper.sourceLabel(this, lastReading.source),
                timeFmt.format(Date(snapshot.heartbeatTimeMs)),
                formatRelativeAge(snapshot.heartbeatAgeMinutes)
            )
        } else {
            getString(R.string.heartbeat_waiting)
        }

        val syncStatusText = prefs.lastCalendarSyncStatus.ifBlank {
            getString(R.string.status_not_synced_yet)
        }
        binding.tvCalendarSyncStatus.text = getString(R.string.status_calendar_line, syncStatusText)

        val serviceState = getString(
            if (BridgeForegroundService.isRunning) R.string.state_running else R.string.state_stopped
        )
        val nsState = when {
            !prefs.nightscoutEnabled -> getString(R.string.state_ns_off)
            BridgeForegroundService.nightscoutRunning ->
                getString(R.string.state_ns_listening, BridgeForegroundService.activeNightscoutPort)
            BridgeForegroundService.lastServerError != null ->
                getString(R.string.state_ns_error, BridgeForegroundService.lastServerError.orEmpty())
            else -> getString(R.string.state_ns_pending)
        }
        binding.tvServiceStateBadge.text = getString(R.string.badge_service_format, serviceState)
        binding.tvNsStateBadge.text = getString(R.string.badge_ns_format, nsState)

        binding.btnRestartService.visibility =
            if (snapshot.shouldShowRestartService) View.VISIBLE else View.GONE
    }

    private fun renderPortConflictBanner(snapshot: BridgeUiSnapshot) {
        if (snapshot.shouldShowPortConflictBanner) {
            binding.tvPortConflictTitle.text =
                getString(R.string.port_conflict_title, prefs.nightscoutPort)
            binding.tvPortConflict.text =
                getString(R.string.port_conflict_message, prefs.nightscoutPort)
            binding.bannerPortConflict.visibility = View.VISIBLE
        } else {
            binding.bannerPortConflict.visibility = View.GONE
        }
    }

    private fun renderChecklist(permissions: PermissionSnapshot) {
        if (!checklistUserToggled) {
            checklistExpanded = !permissions.allRequiredReady
        }
        applyChecklistExpansion(animate = false)

        if (permissions.allRequiredReady) {
            binding.ivChecklistStatus.setImageResource(R.drawable.ic_check_circle)
            binding.ivChecklistStatus.imageTintList =
                ColorStateList.valueOf(binding.ivChecklistStatus.resolveThemeColor(R.attr.dpColorStatusOk))
            binding.tvChecklistTitle.text = getString(
                R.string.checklist_title_ready,
                permissions.requiredCompletedCount,
                permissions.requiredTotalCount
            )
            binding.tvChecklistSummary.text = getString(R.string.checklist_summary_ready)
        } else {
            binding.ivChecklistStatus.setImageResource(R.drawable.ic_warning)
            binding.ivChecklistStatus.imageTintList =
                ColorStateList.valueOf(binding.ivChecklistStatus.resolveThemeColor(R.attr.dpColorStatusWarn))
            binding.tvChecklistTitle.text = getString(
                R.string.checklist_title_incomplete,
                permissions.requiredCompletedCount,
                permissions.requiredTotalCount
            )
            binding.tvChecklistSummary.text = getString(R.string.checklist_summary_incomplete)
        }

        bindPermissionRow(
            iconView = binding.ivPermNlIcon,
            subtitleView = binding.tvPermNotificationListener,
            actionButton = binding.btnGrantNotificationListener,
            granted = permissions.notificationListenerGranted,
            okSubRes = R.string.perm_nl_sub_ok,
            missingSubRes = R.string.perm_nl_sub_missing,
            missingActionRes = R.string.btn_grant
        )
        bindPermissionRow(
            iconView = binding.ivPermCalIcon,
            subtitleView = binding.tvPermCalendar,
            actionButton = binding.btnGrantCalendar,
            granted = permissions.calendarGranted,
            okSubRes = R.string.perm_cal_sub_ok,
            missingSubRes = R.string.perm_cal_sub_missing,
            missingActionRes = R.string.btn_grant
        )
        bindPermissionRow(
            iconView = binding.ivPermPostIcon,
            subtitleView = binding.tvPermPostNotification,
            actionButton = binding.btnGrantPostNotification,
            granted = permissions.postNotificationGranted,
            okSubRes = R.string.perm_post_sub_ok,
            missingSubRes = R.string.perm_post_sub_missing,
            missingActionRes = R.string.btn_grant
        )
        bindPermissionRow(
            iconView = binding.ivPermBatteryIcon,
            subtitleView = binding.tvPermBattery,
            actionButton = binding.btnGrantBattery,
            granted = permissions.batteryIgnored,
            okSubRes = R.string.perm_battery_sub_ok,
            missingSubRes = R.string.perm_battery_sub_missing,
            missingActionRes = R.string.btn_settings
        )

        binding.tvKeepAliveChannelStatus.text = getString(
            R.string.perm_channel_status_format,
            getString(
                if (permissions.keepAliveChannelHidden) {
                    R.string.channel_hidden_state
                } else {
                    R.string.channel_visible_state
                }
            ),
            getString(
                if (permissions.disconnectChannelEnabled) {
                    R.string.channel_alert_on
                } else {
                    R.string.channel_alert_off
                }
            )
        )
        binding.btnHideKeepAliveNotification.setText(
            if (permissions.keepAliveChannelHidden) R.string.btn_manage_channel else R.string.btn_hide_keepalive
        )
        binding.tvChecklistOemHint.text = getString(
            R.string.checklist_oem_hint,
            Build.MANUFACTURER,
            Build.MODEL,
            DeviceSettingsLauncher.brandDisplayName(this, detectedBrand)
        )
    }

    private fun applyChecklistExpansion(animate: Boolean) {
        val targetVisibility = if (checklistExpanded) View.VISIBLE else View.GONE
        if (binding.layoutChecklistBody.visibility != targetVisibility) {
            binding.layoutChecklistBody.visibility = targetVisibility
        }
        val targetRotation = if (checklistExpanded) 180f else 0f
        if (animate) {
            binding.ivChecklistChevron.animate().rotation(targetRotation).setDuration(180L).start()
        } else {
            binding.ivChecklistChevron.rotation = targetRotation
        }
    }

    private fun bindPermissionRow(
        iconView: ImageView,
        subtitleView: TextView,
        actionButton: MaterialButton,
        granted: Boolean,
        @StringRes okSubRes: Int,
        @StringRes missingSubRes: Int,
        @StringRes missingActionRes: Int
    ) {
        val color = iconView.resolveThemeColor(
            if (granted) R.attr.dpColorStatusOk else R.attr.dpColorStatusWarn
        )
        iconView.setImageResource(if (granted) R.drawable.ic_check_circle else R.drawable.ic_warning)
        iconView.imageTintList = ColorStateList.valueOf(color)
        subtitleView.setText(if (granted) okSubRes else missingSubRes)
        subtitleView.setTextColor(color)
        actionButton.setText(if (granted) R.string.btn_done else missingActionRes)
    }

    private fun renderDailyControls(snapshot: BridgeUiSnapshot, preset: CgmPreset) {
        suppressPresetSelection = true
        val chipId = when (preset) {
            CgmPreset.OTTAI_5M -> R.id.chipPresetOttai
            CgmPreset.JUGGLUCO_1M -> R.id.chipPresetJuggluco
            CgmPreset.XDRIP_5M -> R.id.chipPresetXdrip
            else -> R.id.chipPresetMore
        }
        if (binding.chipGroupCgmPreset.checkedChipId != chipId) {
            binding.chipGroupCgmPreset.check(chipId)
        }
        binding.chipPresetMore.text = if (chipId == R.id.chipPresetMore) {
            getString(R.string.preset_chip_more_selected, CgmPresetUiHelper.shortLabel(this, preset))
        } else {
            getString(R.string.preset_chip_more_default)
        }
        suppressPresetSelection = false

        binding.tvActiveTierBadge.text = CgmPresetUiHelper.tierBadgeText(this, preset)
        binding.tvCgmPresetHint.text = CgmPresetUiHelper.detailHintText(this, preset)

        if (snapshot.shouldWarnDisplayWindow) {
            binding.tvMainDisplayWindowWarning.text = getString(
                R.string.warning_display_le_cadence,
                prefs.calendarDisplayMinutes,
                preset.cadenceMinutes
            )
            binding.tvMainDisplayWindowWarning.visibility = View.VISIBLE
        } else {
            binding.tvMainDisplayWindowWarning.visibility = View.GONE
        }
    }

    private fun renderSecondarySummaries() {
        val nsShort = if (prefs.nightscoutEnabled) {
            prefs.nightscoutPort.toString()
        } else {
            getString(R.string.state_ns_off)
        }
        binding.tvAdvancedSummary.text = getString(
            R.string.row_advanced_summary,
            formatThreshold(prefs.lowThreshold),
            formatThreshold(prefs.highThreshold),
            prefs.calendarDisplayMinutes,
            prefs.disconnectAlertMinutes,
            nsShort
        )

        val logs = prefs.getNotificationLogs()
        if (logs.isEmpty()) {
            binding.tvLogsSummary.text = getString(R.string.row_logs_summary_empty)
        } else {
            val uiLocale = resources.configuration.locales[0] ?: Locale.getDefault()
            val timeStr = SimpleDateFormat("HH:mm:ss", uiLocale).format(Date(logs.first().capturedAtMs))
            binding.tvLogsSummary.text = getString(
                R.string.row_logs_summary_count,
                logs.size,
                timeStr,
                logs.first().outcome
            )
        }

        binding.tvBrandGuideSummary.text = getString(
            R.string.row_brand_guide_summary,
            DeviceSettingsLauncher.brandDisplayName(this, detectedBrand)
        )
    }

    private fun applyPillStyle(
        card: MaterialCardView,
        icon: ImageView,
        label: TextView,
        @AttrRes bgAttr: Int,
        @AttrRes fgAttr: Int,
        @DrawableRes iconRes: Int,
        text: String
    ) {
        val bgColor = card.resolveThemeColor(bgAttr)
        val fgColor = card.resolveThemeColor(fgAttr)
        card.setCardBackgroundColor(bgColor)
        icon.setImageResource(iconRes)
        icon.imageTintList = ColorStateList.valueOf(fgColor)
        label.text = text
        label.setTextColor(fgColor)
    }

    private fun confirmClearCalendarEvent() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_clear_event_title)
            .setMessage(R.string.dialog_clear_event_message)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.dialog_clear_event_confirm) { _, _ ->
                val msg = CalendarSyncManager.clearCurrentEvent(this, prefs)
                showSnackbar(msg)
                refreshAllUi()
            }
            .show()
    }

    private fun showSheetIfAbsent(tag: String, factory: () -> BottomSheetDialogFragment) {
        if (supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(tag) != null) return
        factory().show(supportFragmentManager, tag)
    }

    private fun formatRelativeAge(ageMinutes: Long): String {
        return when {
            ageMinutes <= 0L -> getString(R.string.age_just_now)
            ageMinutes < 60L -> getString(R.string.age_minutes_ago, ageMinutes)
            else -> getString(
                R.string.age_hours_minutes_ago,
                ageMinutes / 60L,
                ageMinutes % 60L
            )
        }
    }

    private fun formatThreshold(value: Float): String =
        String.format(Locale.US, "%.1f", value)

    private fun showSnackbar(msg: String) {
        Snackbar.make(binding.root, msg, Snackbar.LENGTH_SHORT).show()
    }

    companion object {
        private const val UI_TICK_INTERVAL_MS = 15_000L
        private const val KEY_CHECKLIST_EXPANDED = "checklist_expanded"
        private const val KEY_CHECKLIST_USER_TOGGLED = "checklist_user_toggled"
    }
}
