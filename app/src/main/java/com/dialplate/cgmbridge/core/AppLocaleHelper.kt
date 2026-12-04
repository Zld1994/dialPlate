package com.dialplate.cgmbridge.core

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import com.dialplate.cgmbridge.R

object AppLocaleHelper {

    fun localizedContext(context: Context): Context {
        val locales = runCatching { AppCompatDelegate.getApplicationLocales() }.getOrNull()
        if (locales == null || locales.isEmpty) return context
        val targetLocale = locales[0] ?: return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(targetLocale)
        return context.createConfigurationContext(config)
    }

    fun sourceLabel(context: Context, source: InputSource): String {
        val resId = when (source) {
            InputSource.NOTIFICATION -> R.string.source_notification
            InputSource.LOCAL_BROADCAST -> R.string.source_local_broadcast
            InputSource.JUGGLUCO_BROADCAST -> R.string.source_juggluco_broadcast
            InputSource.LOCAL_NIGHTSCOUT -> R.string.source_local_nightscout
            InputSource.MANUAL_TEST -> R.string.source_manual_test
        }
        return context.getString(resId)
    }
}
