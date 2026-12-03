package com.dialplate.cgmbridge.device

import java.util.Locale

enum class DeviceBrand {
    XIAOMI,
    HUAWEI,
    HONOR,
    OPPO,
    VIVO,
    SAMSUNG,
    MEIZU,
    GOOGLE_AOSP,
    CROSS_PLATFORM_NOTE;

    companion object {
        fun selectableGuides(): List<DeviceBrand> = entries.toList()

        fun detect(
            manufacturer: String?,
            brand: String?,
            display: String? = null,
            isHarmonyOs: Boolean = false
        ): DeviceBrand {
            val mfg = manufacturer.orEmpty().lowercase(Locale.US)
            val brd = brand.orEmpty().lowercase(Locale.US)
            val disp = display.orEmpty().lowercase(Locale.US)
            val combined = "$mfg $brd $disp"

            return when {
                combined.contains("honor") -> HONOR
                combined.contains("xiaomi") ||
                    combined.contains("redmi") ||
                    combined.contains("poco") ||
                    combined.contains("blackshark") -> XIAOMI
                isHarmonyOs || combined.contains("huawei") -> HUAWEI
                combined.contains("oppo") ||
                    combined.contains("oneplus") ||
                    combined.contains("realme") -> OPPO
                combined.contains("vivo") || combined.contains("iqoo") -> VIVO
                combined.contains("samsung") -> SAMSUNG
                combined.contains("meizu") -> MEIZU
                else -> GOOGLE_AOSP
            }
        }
    }
}
