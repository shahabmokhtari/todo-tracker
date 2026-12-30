package dev.onething.app

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings

/** The name your other devices list this phone by when it syncs ("Pixel 8"). */
object DeviceName {
    /** The name set in the phone's settings, else its make and model. */
    fun of(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.trim()?.ifEmpty { null }
            ?: listOf(Build.MANUFACTURER, Build.MODEL).filterNotNull().joinToString(" ").trim().ifEmpty { if (isTv(context)) "Android TV" else "Android phone" }
}

/** Whether this is a TV (Android TV, Google TV): it has its own screens (dev.onething.app.tv). */
fun isTv(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
