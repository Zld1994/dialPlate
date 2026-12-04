package com.dialplate.cgmbridge.ui

import android.content.Context
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.CgmPreset
import com.dialplate.cgmbridge.core.SupportTier

/** Shared presentation and preference persistence helpers for [CgmPreset]. */
object CgmPresetUiHelper {

    fun displayName(context: Context, preset: CgmPreset): String {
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
        return context.getString(resId)
    }

    fun shortLabel(context: Context, preset: CgmPreset): String {
        val resId = when (preset) {
            CgmPreset.OTTAI_5M -> R.string.preset_short_ottai
            CgmPreset.JUGGLUCO_1M -> R.string.preset_short_juggluco
            CgmPreset.XDRIP_5M -> R.string.preset_short_xdrip
            CgmPreset.SYAI_5M -> R.string.preset_short_syai
            CgmPreset.AIDEX_X_1M -> R.string.preset_short_aidex_x
            CgmPreset.YUWELL_3M -> R.string.preset_short_yuwell
            CgmPreset.SINOCARE_3M -> R.string.preset_short_sinocare
            CgmPreset.MEDTRUM_2M -> R.string.preset_short_medtrum
            CgmPreset.CUSTOM -> R.string.preset_short_custom
        }
        return context.getString(resId)
    }

    fun tierBadgeText(context: Context, preset: CgmPreset): String {
        if (preset == CgmPreset.CUSTOM) {
            return context.getString(R.string.tier_custom)
        }
        return context.getString(R.string.tier_badge_format, preset.tier.name)
    }

    fun detailHintText(context: Context, preset: CgmPreset): String {
        if (preset == CgmPreset.CUSTOM) {
            return context.getString(R.string.preset_hint_custom)
        }
        return buildString {
            append(
                context.getString(
                    R.string.preset_hint_format,
                    preset.tier.name,
                    preset.cadenceMinutes,
                    preset.defaultMinWriteIntervalSec
                )
            )
            if (preset.defaultPackages.isBlank()) {
                append(context.getString(R.string.preset_hint_broadcast_note))
            } else if (preset.tier == SupportTier.D) {
                append(context.getString(R.string.preset_hint_tier_d_note))
            }
        }
    }

    fun sheetItemSubtitle(context: Context, preset: CgmPreset): String {
        if (preset == CgmPreset.CUSTOM) {
            return context.getString(R.string.preset_sheet_custom_subtitle)
        }
        return context.getString(
            R.string.preset_sheet_item_subtitle,
            preset.cadenceMinutes,
            preset.defaultDisplayMinutes,
            preset.defaultAlertMinutes
        )
    }

    fun applyPresetToPrefs(prefs: BridgePrefs, preset: CgmPreset) {
        prefs.cgmProfileId = preset.id
        if (preset != CgmPreset.CUSTOM) {
            prefs.calendarDisplayMinutes = preset.defaultDisplayMinutes
            prefs.disconnectAlertMinutes = preset.defaultAlertMinutes
            prefs.targetPackages = preset.defaultPackages
            prefs.minWriteIntervalSec = preset.defaultMinWriteIntervalSec
        }
    }
}
