package com.dialplate.cgmbridge.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CalendarUpdateStrategy
import com.dialplate.cgmbridge.core.CalendarWindowMode
import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.databinding.BottomSheetAdvancedSettingsBinding
import com.dialplate.cgmbridge.service.BridgeForegroundService
import com.dialplate.cgmbridge.service.BridgeNotifications
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/** Modal bottom sheet housing thresholds, timing windows, regex, and local Nightscout config. */
class AdvancedSettingsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAdvancedSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var prefs: BridgePrefs
    private var selectedPreset: CgmPreset = CgmPreset.OTTAI_5M
    private var suppressTimingAutoSwitch = false
    private var suppressPortChipSync = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAdvancedSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs = BridgePrefs(requireContext())
        binding.advancedSheetRoot.applyEdgeToEdgeInsets(applyTop = false, applyBottom = false)
        binding.layoutAdvancedBottomBar.applyEdgeToEdgeInsets(
            applyLeft = false,
            applyTop = false,
            applyRight = false,
            applyBottom = true,
            includeIme = true
        )
        bindFromPrefs()
        setupListeners()
    }

    override fun onStart() {
        super.onStart()
        expandSheetOnStart()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun bindFromPrefs() {
        suppressTimingAutoSwitch = true
        suppressPortChipSync = true

        selectedPreset = CgmPreset.fromId(prefs.cgmProfileId)
        updatePresetLabel()

        binding.etLowThreshold.setText(prefs.lowThreshold.toString())
        binding.etHighThreshold.setText(prefs.highThreshold.toString())
        binding.etCalendarDisplayMinutes.setText(prefs.calendarDisplayMinutes.toString())
        binding.etDisconnectAlertMinutes.setText(prefs.disconnectAlertMinutes.toString())
        binding.switchStaleAlert.isChecked = prefs.staleAlertEnabled

        val windowBtnId = if (prefs.windowMode == CalendarWindowMode.UPCOMING) {
            R.id.btnWindowUpcoming
        } else {
            R.id.btnWindowInProgress
        }
        binding.toggleWindowMode.check(windowBtnId)

        val strategyBtnId = if (prefs.updateStrategy == CalendarUpdateStrategy.DELETE_AND_INSERT) {
            R.id.btnStrategyDeleteInsert
        } else {
            R.id.btnStrategyInPlace
        }
        binding.toggleUpdateStrategy.check(strategyBtnId)

        binding.etTargetPackages.setText(prefs.targetPackages)
        binding.etCustomRegex.setText(prefs.customRegex)

        binding.switchNightscout.isChecked = prefs.nightscoutEnabled
        binding.etNightscoutPort.setText(prefs.nightscoutPort.toString())
        binding.etNightscoutSecret.setText(prefs.nightscoutSecret)

        syncPortChipsFromValue(prefs.nightscoutPort)
        updateNsUrlPreview(prefs.nightscoutPort)
        updateDisplayWindowWarning()
        refreshPortConflictBanner()

        suppressTimingAutoSwitch = false
        suppressPortChipSync = false
    }

    private fun setupListeners() {
        val thresholdClearWatcher = simpleAfterTextWatcher {
            binding.tilLowThreshold.error = null
            binding.tilHighThreshold.error = null
        }
        binding.etLowThreshold.addTextChangedListener(thresholdClearWatcher)
        binding.etHighThreshold.addTextChangedListener(thresholdClearWatcher)

        val timingWatcher = simpleAfterTextWatcher {
            if (suppressTimingAutoSwitch) return@simpleAfterTextWatcher
            binding.tilDisplayMinutes.error = null
            binding.tilAlertMinutes.error = null
            val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
            val alertMin = binding.etDisconnectAlertMinutes.text?.toString()?.toIntOrNull()
            if (selectedPreset != CgmPreset.CUSTOM &&
                (displayMin != selectedPreset.defaultDisplayMinutes ||
                    alertMin != selectedPreset.defaultAlertMinutes)
            ) {
                selectedPreset = CgmPreset.CUSTOM
                updatePresetLabel()
            }
            updateDisplayWindowWarning()
        }
        binding.etCalendarDisplayMinutes.addTextChangedListener(timingWatcher)
        binding.etDisconnectAlertMinutes.addTextChangedListener(timingWatcher)

        binding.etNightscoutPort.addTextChangedListener(simpleAfterTextWatcher {
            if (suppressPortChipSync) return@simpleAfterTextWatcher
            binding.tilNsPort.error = null
            val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull()
            suppressPortChipSync = true
            syncPortChipsFromValue(port)
            suppressPortChipSync = false
            updateNsUrlPreview(port ?: prefs.nightscoutPort)
        })

        binding.chipGroupNsPort.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressPortChipSync) return@setOnCheckedStateChangeListener
            val targetPort = when (checkedIds.firstOrNull()) {
                R.id.chipPort17580 -> BridgePrefs.DEFAULT_NIGHTSCOUT_PORT
                R.id.chipPort17590 -> BridgePrefs.ALT_NIGHTSCOUT_PORT
                else -> return@setOnCheckedStateChangeListener
            }
            suppressPortChipSync = true
            binding.etNightscoutPort.setText(targetPort.toString())
            binding.tilNsPort.error = null
            updateNsUrlPreview(targetPort)
            suppressPortChipSync = false
        }

        binding.btnSheetUseAltPort.setOnClickListener {
            val ctx = requireContext()
            suppressPortChipSync = true
            binding.etNightscoutPort.setText(BridgePrefs.ALT_NIGHTSCOUT_PORT.toString())
            syncPortChipsFromValue(BridgePrefs.ALT_NIGHTSCOUT_PORT)
            updateNsUrlPreview(BridgePrefs.ALT_NIGHTSCOUT_PORT)
            binding.tilNsPort.error = null
            suppressPortChipSync = false

            prefs.nightscoutPort = BridgePrefs.ALT_NIGHTSCOUT_PORT
            if (prefs.bridgeEnabled) {
                BridgeForegroundService.start(ctx)
            }
            binding.bannerSheetPortConflict.visibility = View.GONE
            GlucosePipeline.notifyUiChanged()
            ctx.showShortToast(getString(R.string.toast_port_switched))
        }

        binding.btnCopyNsUrl.setOnClickListener {
            val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull() ?: prefs.nightscoutPort
            val url = "http://127.0.0.1:$port/api/v1/entries"
            val clipboard = requireContext().getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Local Nightscout URL", url))
            requireContext().showShortToast(getString(R.string.toast_copied_ns_url, url))
        }

        binding.btnSaveConfig.setOnClickListener {
            saveAndApply()
        }
    }

    private fun saveAndApply() {
        val low = binding.etLowThreshold.text?.toString()?.toFloatOrNull()
        val high = binding.etHighThreshold.text?.toString()?.toFloatOrNull()
        val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
        val alertMin = binding.etDisconnectAlertMinutes.text?.toString()?.toIntOrNull()
        val port = binding.etNightscoutPort.text?.toString()?.toIntOrNull()

        if (low == null || high == null || low >= high) {
            val msg = getString(R.string.toast_invalid_thresholds)
            binding.tilLowThreshold.error = msg
            binding.tilHighThreshold.error = msg
            binding.etLowThreshold.requestFocus()
            return
        }
        if (displayMin == null || displayMin !in 2..60) {
            binding.tilDisplayMinutes.error = getString(R.string.toast_invalid_display_minutes)
            binding.etCalendarDisplayMinutes.requestFocus()
            return
        }
        if (alertMin == null || alertMin !in 5..180) {
            binding.tilAlertMinutes.error = getString(R.string.toast_invalid_alert_minutes)
            binding.etDisconnectAlertMinutes.requestFocus()
            return
        }
        if (port == null || port !in 1024..65535) {
            binding.tilNsPort.error = getString(R.string.toast_invalid_port)
            binding.etNightscoutPort.requestFocus()
            return
        }

        val ctx = requireContext()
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
        prefs.windowMode = if (binding.toggleWindowMode.checkedButtonId == R.id.btnWindowUpcoming) {
            CalendarWindowMode.UPCOMING
        } else {
            CalendarWindowMode.IN_PROGRESS
        }
        prefs.updateStrategy =
            if (binding.toggleUpdateStrategy.checkedButtonId == R.id.btnStrategyDeleteInsert) {
                CalendarUpdateStrategy.DELETE_AND_INSERT
            } else {
                CalendarUpdateStrategy.UPDATE_IN_PLACE
            }
        prefs.targetPackages = binding.etTargetPackages.text?.toString().orEmpty()
        prefs.customRegex = binding.etCustomRegex.text?.toString().orEmpty()
        prefs.nightscoutEnabled = binding.switchNightscout.isChecked
        prefs.nightscoutPort = port
        prefs.nightscoutSecret = binding.etNightscoutSecret.text?.toString().orEmpty()

        if (prefs.bridgeEnabled) {
            BridgeForegroundService.start(ctx)
        }
        BridgeNotifications.updateKeepAliveIfActive(ctx, prefs.getLastReading(), prefs)
        GlucosePipeline.notifyUiChanged()
        parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_SAVED to true))
        dismiss()
    }

    private fun updatePresetLabel() {
        binding.tvSheetPresetLabel.text = getString(
            R.string.label_cgm_preset
        ) + ": " + CgmPresetUiHelper.displayName(requireContext(), selectedPreset)
    }

    private fun updateDisplayWindowWarning() {
        val displayMin = binding.etCalendarDisplayMinutes.text?.toString()?.toIntOrNull()
        if (displayMin != null &&
            selectedPreset != CgmPreset.CUSTOM &&
            displayMin <= selectedPreset.cadenceMinutes
        ) {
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

    private fun refreshPortConflictBanner() {
        if (prefs.nightscoutEnabled && BridgeForegroundService.nightscoutPortConflict) {
            binding.tvSheetPortConflict.text =
                getString(R.string.port_conflict_message, prefs.nightscoutPort)
            binding.bannerSheetPortConflict.visibility = View.VISIBLE
        } else {
            binding.bannerSheetPortConflict.visibility = View.GONE
        }
    }

    private fun syncPortChipsFromValue(port: Int?) {
        when (port) {
            BridgePrefs.DEFAULT_NIGHTSCOUT_PORT -> binding.chipGroupNsPort.check(R.id.chipPort17580)
            BridgePrefs.ALT_NIGHTSCOUT_PORT -> binding.chipGroupNsPort.check(R.id.chipPort17590)
            else -> binding.chipGroupNsPort.clearCheck()
        }
    }

    private fun updateNsUrlPreview(port: Int) {
        binding.tvNsUrlPreview.text = getString(R.string.ns_url_preview_format, port)
    }

    private fun simpleAfterTextWatcher(onAfter: () -> Unit): TextWatcher = object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) = onAfter()
    }

    companion object {
        const val TAG = "AdvancedSettingsBottomSheet"
        const val REQUEST_KEY = "request_advanced_settings"
        const val RESULT_SAVED = "saved"
    }
}
