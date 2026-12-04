package com.dialplate.cgmbridge.core

enum class SupportTier {
    A,
    B,
    C,
    D
}

enum class CgmPreset(
    val id: String,
    val cadenceMinutes: Int,
    val defaultDisplayMinutes: Int,
    val defaultAlertMinutes: Int,
    val defaultMinWriteIntervalSec: Int,
    val defaultPackages: String,
    val tier: SupportTier
) {
    OTTAI_5M("OTTAI_5M", 5, 6, 15, 0, "com.ottai.*", SupportTier.A),
    JUGGLUCO_1M("JUGGLUCO_1M", 1, 3, 8, 90, "", SupportTier.A),
    XDRIP_5M("XDRIP_5M", 5, 6, 15, 0, "", SupportTier.A),
    SYAI_5M("SYAI_5M", 5, 6, 15, 0, "com.syai.*", SupportTier.B),
    AIDEX_X_1M("AIDEX_X_1M", 1, 3, 8, 90, "com.microtech.aidexx*", SupportTier.B),
    YUWELL_3M("YUWELL_3M", 3, 4, 11, 0, "com.yuwell.*", SupportTier.D),
    SINOCARE_3M("SINOCARE_3M", 3, 4, 11, 0, "com.sino.care, com.sinocare.*", SupportTier.D),
    MEDTRUM_2M("MEDTRUM_2M", 2, 3, 8, 0, "com.medtrum.*", SupportTier.D),
    CUSTOM("CUSTOM", 5, 6, 15, 0, "com.ottai.*", SupportTier.B);

    companion object {
        fun fromId(id: String?): CgmPreset =
            entries.firstOrNull { it.id == id } ?: OTTAI_5M
    }
}
