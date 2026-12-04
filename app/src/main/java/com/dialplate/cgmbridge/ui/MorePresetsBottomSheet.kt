package com.dialplate.cgmbridge.ui

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.databinding.BottomSheetMorePresetsBinding
import com.dialplate.cgmbridge.databinding.ItemCgmPresetBinding
import com.dialplate.cgmbridge.service.BridgeForegroundService
import com.dialplate.cgmbridge.service.BridgeNotifications
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.divider.MaterialDivider

/** Modal bottom sheet displaying all supported CGM presets and custom mode. */
class MorePresetsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetMorePresetsBinding? = null
    private val binding get() = _binding!!

    private var selectionMade = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetMorePresetsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.presetSheetRoot.applyEdgeToEdgeInsets(applyTop = false)
        renderPresets(LayoutInflater.from(requireContext()))
    }

    override fun onStart() {
        super.onStart()
        expandSheetOnStart()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (!selectionMade && isAdded) {
            parentFragmentManager.setFragmentResult(REQUEST_KEY_DISMISSED, Bundle.EMPTY)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun renderPresets(inflater: LayoutInflater) {
        val ctx = requireContext()
        val prefs = BridgePrefs(ctx)
        val activePreset = CgmPreset.fromId(prefs.cgmProfileId)
        val container = binding.presetListContainer
        container.removeAllViews()

        val presets = CgmPreset.entries
        presets.forEachIndexed { index, preset ->
            val itemBinding = ItemCgmPresetBinding.inflate(inflater, container, false)
            itemBinding.tvPresetTitle.text = CgmPresetUiHelper.displayName(ctx, preset)
            itemBinding.tvPresetTier.text = CgmPresetUiHelper.tierBadgeText(ctx, preset)
            itemBinding.tvPresetSubtitle.text = CgmPresetUiHelper.sheetItemSubtitle(ctx, preset)
            itemBinding.ivPresetSelected.visibility =
                if (preset == activePreset) View.VISIBLE else View.INVISIBLE

            itemBinding.root.setOnClickListener {
                selectionMade = true
                CgmPresetUiHelper.applyPresetToPrefs(prefs, preset)
                if (prefs.bridgeEnabled) {
                    BridgeForegroundService.start(ctx)
                }
                BridgeNotifications.updateKeepAliveIfActive(ctx, prefs.getLastReading(), prefs)
                GlucosePipeline.notifyUiChanged()
                parentFragmentManager.setFragmentResult(
                    REQUEST_KEY,
                    bundleOf(
                        RESULT_PRESET_ID to preset.id,
                        RESULT_OPEN_ADVANCED to (preset == CgmPreset.CUSTOM)
                    )
                )
                dismiss()
            }

            container.addView(itemBinding.root)
            if (index < presets.lastIndex) {
                container.addView(
                    MaterialDivider(ctx).apply {
                        dividerInsetStart = (20 * resources.displayMetrics.density).toInt()
                    }
                )
            }
        }
    }

    companion object {
        const val TAG = "MorePresetsBottomSheet"
        const val REQUEST_KEY = "request_more_presets"
        const val REQUEST_KEY_DISMISSED = "request_more_presets_dismissed"
        const val RESULT_PRESET_ID = "preset_id"
        const val RESULT_OPEN_ADVANCED = "open_advanced"
    }
}
