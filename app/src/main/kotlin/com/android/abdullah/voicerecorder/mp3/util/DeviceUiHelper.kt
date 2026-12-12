package com.android.abdullah.voicerecorder.mp3.util

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

object DeviceUiHelper {
    @Volatile
    internal var isTelevisionOverrideForTest: Boolean? = null

    fun isTelevision(context: Context): Boolean {
        isTelevisionOverrideForTest?.let { return it }
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val uiTypeMask = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        if (uiTypeMask == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        return runCatching {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        }.getOrDefault(false)
    }

    fun removableStorageDisplayName(context: Context): String {
        return if (isTelevision(context)) "USB Drive" else "SD Card"
    }

    fun removableStorageLowerLabel(context: Context): String {
        return if (isTelevision(context)) "USB drive" else "SD card"
    }
}
