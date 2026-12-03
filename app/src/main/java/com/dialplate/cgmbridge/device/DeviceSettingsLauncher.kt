package com.dialplate.cgmbridge.device

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.dialplate.cgmbridge.R
import com.dialplate.cgmbridge.service.BridgeNotifications

object DeviceSettingsLauncher {

    fun isHarmonyOs(): Boolean {
        return runCatching {
            val clazz = Class.forName("com.huawei.system.BuildEx")
            val method = clazz.getMethod("getOsBrand")
            val result = method.invoke(null) as? String
            result.equals("harmony", ignoreCase = true)
        }.getOrDefault(false)
    }

    fun detectCurrentBrand(): DeviceBrand = DeviceBrand.detect(
        manufacturer = Build.MANUFACTURER,
        brand = Build.BRAND,
        display = Build.DISPLAY,
        isHarmonyOs = isHarmonyOs()
    )

    fun brandDisplayName(context: Context, brand: DeviceBrand): String {
        val resId = when (brand) {
            DeviceBrand.XIAOMI -> R.string.brand_name_xiaomi
            DeviceBrand.HUAWEI -> R.string.brand_name_huawei
            DeviceBrand.HONOR -> R.string.brand_name_honor
            DeviceBrand.OPPO -> R.string.brand_name_oppo
            DeviceBrand.VIVO -> R.string.brand_name_vivo
            DeviceBrand.SAMSUNG -> R.string.brand_name_samsung
            DeviceBrand.MEIZU -> R.string.brand_name_meizu
            DeviceBrand.GOOGLE_AOSP -> R.string.brand_name_google_aosp
            DeviceBrand.CROSS_PLATFORM_NOTE -> R.string.brand_name_cross_platform
        }
        return context.getString(resId)
    }

    fun brandGuideText(context: Context, brand: DeviceBrand): String {
        val resId = when (brand) {
            DeviceBrand.XIAOMI -> R.string.brand_guide_xiaomi
            DeviceBrand.HUAWEI -> R.string.brand_guide_huawei
            DeviceBrand.HONOR -> R.string.brand_guide_honor
            DeviceBrand.OPPO -> R.string.brand_guide_oppo
            DeviceBrand.VIVO -> R.string.brand_guide_vivo
            DeviceBrand.SAMSUNG -> R.string.brand_guide_samsung
            DeviceBrand.MEIZU -> R.string.brand_guide_meizu
            DeviceBrand.GOOGLE_AOSP -> R.string.brand_guide_google_aosp
            DeviceBrand.CROSS_PLATFORM_NOTE -> R.string.brand_guide_cross_platform
        }
        return context.getString(resId)
    }

    fun openKeepAliveChannelSettings(context: Context): Boolean {
        BridgeNotifications.ensureChannels(context)
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, BridgeNotifications.CHANNEL_KEEPALIVE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStart(context, channelIntent)) {
            return true
        }

        val appNotifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!tryStart(context, appNotifIntent)) {
            openAppDetails(context)
        }
        return false
    }

    fun openAutoStartOrAppSettings(context: Context, brand: DeviceBrand): Boolean {
        val candidates = oemCandidates(brand)
        for (component in candidates) {
            val intent = Intent().apply {
                this.component = component
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStart(context, intent)) {
                return true
            }
        }
        openAppDetails(context)
        return false
    }

    private fun openAppDetails(context: Context) {
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        tryStart(context, detailsIntent)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun oemCandidates(brand: DeviceBrand): List<ComponentName> = when (brand) {
        DeviceBrand.XIAOMI -> listOf(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ),
            ComponentName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
            )
        )
        DeviceBrand.HUAWEI -> listOf(
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            ),
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.optimize.process.ProtectActivity"
            )
        )
        DeviceBrand.HONOR -> listOf(
            ComponentName(
                "com.hihonor.systemmanager",
                "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            ),
            ComponentName(
                "com.huawei.systemmanager",
                "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
            )
        )
        DeviceBrand.OPPO -> listOf(
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity"
            ),
            ComponentName(
                "com.oplus.battery",
                "com.oplus.powermanager.fuelgaue.PowerControlActivity"
            ),
            ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.startupapp.StartupAppListActivity"
            )
        )
        DeviceBrand.VIVO -> listOf(
            ComponentName(
                "com.iqoo.secure",
                "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
            ),
            ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            )
        )
        DeviceBrand.SAMSUNG -> listOf(
            ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.battery.ui.BatteryActivity"
            ),
            ComponentName(
                "com.samsung.android.sm_cn",
                "com.samsung.android.sm.battery.ui.BatteryActivity"
            )
        )
        DeviceBrand.MEIZU -> listOf(
            ComponentName(
                "com.meizu.safe",
                "com.meizu.safe.security.HomeActivity"
            )
        )
        DeviceBrand.GOOGLE_AOSP, DeviceBrand.CROSS_PLATFORM_NOTE -> emptyList()
    }
}
