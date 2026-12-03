package com.dialplate.cgmbridge

import com.dialplate.cgmbridge.device.DeviceBrand
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceBrandTest {

    @Test
    fun detectsAllMajorAndroidBrandsAndHarmonyOs() {
        assertEquals(DeviceBrand.XIAOMI, DeviceBrand.detect("Xiaomi", "Xiaomi", "24031PN0DC"))
        assertEquals(DeviceBrand.XIAOMI, DeviceBrand.detect("Xiaomi", "Redmi"))
        assertEquals(DeviceBrand.XIAOMI, DeviceBrand.detect("Xiaomi", "POCO"))

        assertEquals(DeviceBrand.HUAWEI, DeviceBrand.detect("HUAWEI", "HUAWEI"))
        assertEquals(DeviceBrand.HUAWEI, DeviceBrand.detect("Unknown", "Unknown", isHarmonyOs = true))

        // Legacy Honor devices report HUAWEI as manufacturer and HONOR as brand
        assertEquals(DeviceBrand.HONOR, DeviceBrand.detect("HUAWEI", "HONOR"))
        assertEquals(DeviceBrand.HONOR, DeviceBrand.detect("HONOR", "HONOR"))

        assertEquals(DeviceBrand.OPPO, DeviceBrand.detect("OPPO", "OPPO"))
        assertEquals(DeviceBrand.OPPO, DeviceBrand.detect("OnePlus", "OnePlus"))
        assertEquals(DeviceBrand.OPPO, DeviceBrand.detect("realme", "realme"))

        assertEquals(DeviceBrand.VIVO, DeviceBrand.detect("vivo", "vivo"))
        assertEquals(DeviceBrand.VIVO, DeviceBrand.detect("vivo", "iQOO"))

        assertEquals(DeviceBrand.SAMSUNG, DeviceBrand.detect("samsung", "samsung"))
        assertEquals(DeviceBrand.MEIZU, DeviceBrand.detect("meizu", "meizu"))

        assertEquals(DeviceBrand.GOOGLE_AOSP, DeviceBrand.detect("Google", "google"))
        assertEquals(DeviceBrand.GOOGLE_AOSP, DeviceBrand.detect(null, null))
    }
}
