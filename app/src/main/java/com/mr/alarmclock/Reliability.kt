package com.mr.alarmclock

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * Everything the phone must allow so an alarm rings on time AND opens its full-screen
 * screen over the lock screen. Phones installed from a file (not from Google Play) usually
 * have "full-screen notifications" switched off by default on Android 14+, which is why the
 * alarm screen would not appear while the phone is locked.
 */
object Health {
    fun notifications(c: Context): Boolean = NotificationManagerCompat.from(c).areNotificationsEnabled()

    fun exactAlarms(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun fullScreen(c: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun overlay(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun isXiaomi(): Boolean = Build.MANUFACTURER.lowercase() in listOf("xiaomi", "redmi", "poco")

    private fun prefs(c: Context) = c.getSharedPreferences("mr_settings", Context.MODE_PRIVATE)
    fun xiaomiPending(c: Context): Boolean = isXiaomi() && !prefs(c).getBoolean("xiaomi_done", false)

    fun battery(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    private fun appDetails(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))

    private fun launchSettings(c: Context, i: Intent) {
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { c.startActivity(appDetails(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    fun openNotifications(c: Context) =
        launchSettings(c, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName))

    fun openFullScreen(c: Context) = launchSettings(
        c,
        if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}"))
        else appDetails(c)
    )

    fun openExact(c: Context) = launchSettings(
        c,
        if (Build.VERSION.SDK_INT >= 31)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))
        else appDetails(c)
    )

    fun openBattery(c: Context) = launchSettings(c, appDetails(c))

    fun openOverlay(c: Context) =
        launchSettings(c, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))

    /** Xiaomi / Redmi / POCO (MIUI, HyperOS): "Show on lock screen", "Display pop-up windows while running in the background", Autostart. */
    fun openXiaomi(c: Context) {
        prefs(c).edit().putBoolean("xiaomi_done", true).apply()
        launchSettings(
            c,
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", c.packageName)
        )
    }

    /** Message for the first problem that can stop an alarm from opening or ringing; null when all is fine. */
    fun problem(c: Context): String? = when {
        !notifications(c) -> "Notifications are off, so alarms can't show on your lock screen."
        !fullScreen(c) -> "Allow full-screen notifications so the alarm screen opens over your lock screen."
        !overlay(c) -> "Allow \"Display over other apps\" so the alarm screen opens when the phone is locked or off."
        !exactAlarms(c) -> "Allow exact alarms so your alarms ring on time."
        xiaomiPending(c) -> "Xiaomi: turn on \"Show on lock screen\" and \"Display pop-up windows while running in the background\"."
        else -> null
    }

    fun fixFirst(c: Context) {
        when {
            !notifications(c) -> openNotifications(c)
            !fullScreen(c) -> openFullScreen(c)
            !overlay(c) -> openOverlay(c)
            !exactAlarms(c) -> openExact(c)
            xiaomiPending(c) -> openXiaomi(c)
        }
    }
}
