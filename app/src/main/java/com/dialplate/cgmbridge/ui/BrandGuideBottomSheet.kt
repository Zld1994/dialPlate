package com.dialplate.cgmbridge.ui

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.databinding.BottomSheetBrandGuideBinding
import com.dialplate.cgmbridge.device.DeviceBrand
import com.dialplate.cgmbridge.device.DeviceSettingsLauncher
import com.dialplate.cgmbridge.service.BridgeNotifications
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/** Modal bottom sheet with OEM background setup steps and notification channel shortcuts. */
class BrandGuideBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetBrandGuideBinding? = null
    private val binding get() = _binding!!

    private val brandOptions: List<DeviceBrand> = DeviceBrand.selectableGuides()
    private var selectedGuideBrand: DeviceBrand = DeviceBrand.GOOGLE_AOSP

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetBrandGuideBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.brandGuideSheetRoot.applyEdgeToEdgeInsets(applyTop = false, applyBottom = false)
        binding.brandGuideScrollView.applyEdgeToEdgeInsets(
            applyLeft = false,
            applyTop = false,
            applyRight = false
        )

        val ctx = requireContext()
        val detected = DeviceSettingsLauncher.detectCurrentBrand()
        selectedGuideBrand = detected

        binding.tvDetectedDeviceBanner.text = getString(
            R.string.detected_device_label,
            Build.MANUFACTURER,
            Build.MODEL,
            DeviceSettingsLauncher.brandDisplayName(ctx, detected)
        )

        val labels = brandOptions.map { DeviceSettingsLauncher.brandDisplayName(ctx, it) }
        binding.actvDeviceBrand.setAdapter(
            ArrayAdapter(ctx, android.R.layout.simple_list_item_1, labels)
        )
        val defaultIdx = brandOptions.indexOf(detected).coerceAtLeast(0)
        binding.actvDeviceBrand.setText(labels[defaultIdx], false)
        binding.tvBrandGuide.text = DeviceSettingsLauncher.brandGuideText(ctx, selectedGuideBrand)

        binding.actvDeviceBrand.setOnItemClickListener { _, _, position, _ ->
            val chosen = brandOptions.getOrNull(position) ?: return@setOnItemClickListener
            selectedGuideBrand = chosen
            binding.tvBrandGuide.text = DeviceSettingsLauncher.brandGuideText(ctx, chosen)
        }

        binding.btnOpenBrandSettings.setOnClickListener {
            val targetBrand = if (selectedGuideBrand == DeviceBrand.CROSS_PLATFORM_NOTE) {
                DeviceSettingsLauncher.detectCurrentBrand()
            } else {
                selectedGuideBrand
            }
            val openedOem = DeviceSettingsLauncher.openAutoStartOrAppSettings(ctx, targetBrand)
            if (!openedOem) {
                ctx.showShortToast(getString(R.string.toast_brand_settings_fallback))
            }
        }

        binding.btnSheetHideKeepAlive.setOnClickListener {
            val openedChannel = DeviceSettingsLauncher.openKeepAliveChannelSettings(ctx)
            if (!openedChannel) {
                ctx.showShortToast(getString(R.string.toast_keepalive_settings_fallback))
            }
        }

        refreshChannelStatus()
    }

    override fun onStart() {
        super.onStart()
        expandSheetOnStart()
    }

    override fun onResume() {
        super.onResume()
        refreshChannelStatus()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun refreshChannelStatus() {
        val ctx = context ?: return
        val keepAliveHidden = BridgeNotifications.isKeepAliveChannelHidden(ctx)
        val disconnectEnabled = BridgeNotifications.isDisconnectChannelEnabled(ctx)
        binding.tvBrandChannelStatus.text = getString(
            R.string.perm_channel_status_format,
            getString(
                if (keepAliveHidden) R.string.channel_hidden_state else R.string.channel_visible_state
            ),
            getString(
                if (disconnectEnabled) R.string.channel_alert_on else R.string.channel_alert_off
            )
        )
    }

    companion object {
        const val TAG = "BrandGuideBottomSheet"
    }
}
