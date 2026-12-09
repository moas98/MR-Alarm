package com.mr.alarmclock

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything the phone must allow so an alarm rings on time AND opens its full-screen
 * screen over the lock screen. Phones installed from a file (not from Google Play) usually
 * have "full-screen notifications" switched off by default on Android 14+, and Xiaomi /
 * Redmi / POCO (MIUI, HyperOS) additionally block "Show on lock screen" and
 * "Display pop-up windows while running in the background" until the user allows them.
 */
object Health {
    fun notifications(c: Context): Boolean = NotificationManagerCompat.from(c).areNotificationsEnabled()

    fun exactAlarms(c: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun fullScreen(c: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun overlay(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun battery(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    // ---- Xiaomi / Redmi / POCO ------------------------------------------------------------
    fun isXiaomi(): Boolean = Build.MANUFACTURER.lowercase() in listOf("xiaomi", "redmi", "poco")

    private fun prefs(c: Context) = c.getSharedPreferences("mr_settings", Context.MODE_PRIVATE)

    /** MIUI / HyperOS app-op. true = allowed, false = blocked, null = this phone does not tell us. */
    private fun xiaomiOp(c: Context, op: Int): Boolean? = runCatching {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val m = ops.javaClass.getMethod("checkOpNoThrow", Integer.TYPE, Integer.TYPE, String::class.java)
        (m.invoke(ops, op, android.os.Process.myUid(), c.packageName) as Int) == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    /** "Show on lock screen" */
    fun xiaomiLockScreen(c: Context): Boolean? = if (isXiaomi()) xiaomiOp(c, 10020) else null

    /** "Display pop-up windows while running in the background" */
    fun xiaomiBackgroundPopup(c: Context): Boolean? = if (isXiaomi()) xiaomiOp(c, 10021) else null

    private fun xiaomiProblem(c: Context): String? {
        if (!isXiaomi()) return null
        val lock = xiaomiLockScreen(c)
        val pop = xiaomiBackgroundPopup(c)
        return when {
            lock == false -> "Xiaomi: turn on \"Show on lock screen\" for this app."
            pop == false -> "Xiaomi: turn on \"Display pop-up windows while running in the background\" for this app."
            lock == null && pop == null && !prefs(c).getBoolean("xiaomi_done", false) ->
                "Xiaomi: turn on \"Show on lock screen\" and \"Display pop-up windows while running in the background\"."
            else -> null
        }
    }

    // ---- open the right Android settings screen -------------------------------------------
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
        else -> xiaomiProblem(c) ?: if (!exactAlarms(c)) "Allow exact alarms so your alarms ring on time." else null
    }

    fun fixFirst(c: Context) {
        when {
            !notifications(c) -> openNotifications(c)
            !fullScreen(c) -> openFullScreen(c)
            !overlay(c) -> openOverlay(c)
            xiaomiProblem(c) != null -> openXiaomi(c)
            !exactAlarms(c) -> openExact(c)
        }
    }
}

/**
 * Records what happened at the last alarm so we can see exactly why an alarm screen did (not) open.
 * Shown in Settings > Alarm reliability > Last alarm report.
 */
object RingLog {
    private fun p(c: Context) = c.getSharedPreferences("mr_ringlog", Context.MODE_PRIVATE)
    private val fmt get() = SimpleDateFormat("EEE d MMM HH:mm:ss", Locale.getDefault())

    /** Called by the ringing service the moment an alarm fires. */
    fun fired(c: Context, id: Int, directStart: String) {
        val pm = c.getSystemService(PowerManager::class.java)
        val km = c.getSystemService(KeyguardManager::class.java)
        val detail = buildString {
            append(if (pm.isInteractive) "screen on" else "screen off").append(", ")
            append(if (km.isKeyguardLocked) "locked" else "unlocked").append("\n")
            append("notifications: ").append(if (Health.notifications(c)) "on" else "OFF").append("\n")
            append("full-screen notification: ").append(if (Health.fullScreen(c)) "allowed" else "BLOCKED").append("\n")
            append("display over other apps: ").append(if (Health.overlay(c)) "allowed" else "OFF").append("\n")
            if (Health.isXiaomi()) {
                append("xiaomi lock-screen permission: ").append(Health.xiaomiLockScreen(c)?.let { if (it) "allowed" else "OFF" } ?: "unknown").append("\n")
                append("xiaomi background pop-up permission: ").append(Health.xiaomiBackgroundPopup(c)?.let { if (it) "allowed" else "OFF" } ?: "unknown").append("\n")
            }
            append("direct start: ").append(directStart)
        }
        p(c).edit().putLong("at", System.currentTimeMillis()).putInt("id", id).putBoolean("shown", false)
            .putLong("shownAt", 0L).putString("detail", detail).apply()
    }

    /** Called by the alarm screen when it really opens. */
    fun shown(c: Context) {
        if (!p(c).getBoolean("shown", false)) p(c).edit().putBoolean("shown", true).putLong("shownAt", System.currentTimeMillis()).apply()
    }

    fun shownSinceFire(c: Context): Boolean = p(c).getBoolean("shown", false)

    fun report(c: Context): String? {
        val at = p(c).getLong("at", 0L)
        if (at == 0L) return null
        val shown = p(c).getBoolean("shown", false)
        val sec = (p(c).getLong("shownAt", 0L) - at) / 1000.0
        return buildString {
            append("Alarm fired: ").append(fmt.format(Date(at))).append("\n")
            append(p(c).getString("detail", "")).append("\n")
            append(if (shown) "RESULT: alarm screen opened (after ${"%.1f".format(sec)} s)" else "RESULT: alarm screen did NOT open (blocked by the phone)")
        }
    }
}
