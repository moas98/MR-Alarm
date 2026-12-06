package com.mr.alarmclock

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Notification channels + the Samsung-Clock-style notifications (upcoming, missed, timer). */
object Notifs {
    const val CH_RING = "mr_alarm_ring"
    const val CH_UPCOMING = "mr_upcoming"
    const val CH_MISSED = "mr_missed"
    const val CH_TIMER = "mr_timer"
    const val ACT_TIMER_PAUSE = "com.mr.alarmclock.TIMER_PAUSE"
    const val ACT_TIMER_RESUME = "com.mr.alarmclock.TIMER_RESUME"
    const val ACT_TIMER_CANCEL = "com.mr.alarmclock.TIMER_CANCEL"
    const val TIMER_NOTIF = 400_001
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    fun upcomingId(id: Int) = 200_000 + id
    fun missedId(id: Int) = 300_000 + id

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RING, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Ringing alarms"
                setSound(null, null); enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_UPCOMING, "Upcoming alarms", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown shortly before an alarm rings"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MISSED, "Missed alarms", NotificationManager.IMPORTANCE_DEFAULT)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_TIMER, "Timer", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Running timer"
            }
        )
    }

    private fun openApp(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), FLAGS
    )

    private fun notify(c: Context, id: Int, n: android.app.Notification) {
        runCatching { NotificationManagerCompat.from(c).notify(id, n) }   // no-op without POST_NOTIFICATIONS
    }

    /** "Upcoming alarm  ·  Mon 7:30 AM  [Dismiss]" - Dismiss skips only the next ring. */
    fun showUpcoming(c: Context, a: Alarm, next: ZonedDateTime) {
        ensureChannels(c)
        val use24 = Prefs.use24(c)
        val whenText = next.format(DateTimeFormatter.ofPattern(if (use24) "EEE HH:mm" else "EEE h:mm a"))
        val skip = PendingIntent.getBroadcast(
            c, AlarmScheduler.SKIP_BASE + a.id,
            Intent(c, UpcomingReceiver::class.java).setAction(AlarmScheduler.ACTION_SKIP).putExtra(AlarmScheduler.EXTRA_ID, a.id), FLAGS
        )
        val millisLeft = next.toInstant().toEpochMilli() - System.currentTimeMillis()
        val n = NotificationCompat.Builder(c, CH_UPCOMING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Upcoming alarm")
            .setContentText(if (a.label.isBlank()) whenText else "$whenText · ${a.label}")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(c))
            .addAction(0, "Dismiss", skip)
            .apply { if (millisLeft > 0) setTimeoutAfter(millisLeft) }
            .build()
        notify(c, upcomingId(a.id), n)
    }

    fun showMissed(c: Context, id: Int, label: String) {
        ensureChannels(c)
        val use24 = Prefs.use24(c)
        val t = ZonedDateTime.now().format(DateTimeFormatter.ofPattern(if (use24) "HH:mm" else "h:mm a"))
        val n = NotificationCompat.Builder(c, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Missed alarm")
            .setContentText("$label · $t")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openApp(c))
            .build()
        notify(c, missedId(id), n)
    }

    private fun timerAction(c: Context, action: String, code: Int) = PendingIntent.getBroadcast(
        c, code, Intent(c, TimerActionReceiver::class.java).setAction(action), FLAGS
    )

    /** Ongoing timer notification with a live countdown and Pause / Resume + Cancel actions. */
    fun showTimer(c: Context, endAt: Long, paused: Boolean, left: Long) {
        ensureChannels(c)
        val b = NotificationCompat.Builder(c, CH_TIMER)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Timer")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp(c))
        if (paused) {
            b.setContentText("Paused · ${fmtDuration(left)}").setShowWhen(false)
            b.addAction(0, "Resume", timerAction(c, ACT_TIMER_RESUME, 1))
        } else {
            b.setContentText("Running").setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(endAt).setShowWhen(true)
            b.addAction(0, "Pause", timerAction(c, ACT_TIMER_PAUSE, 2))
        }
        b.addAction(0, "Cancel", timerAction(c, ACT_TIMER_CANCEL, 3))
        notify(c, TIMER_NOTIF, b.build())
    }

    fun cancelTimer(c: Context) = NotificationManagerCompat.from(c).cancel(TIMER_NOTIF)
}
